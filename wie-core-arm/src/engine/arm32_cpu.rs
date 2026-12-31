use alloc::{boxed::Box, format, string::String, vec::Vec};
use core::{
    cell::Cell,
    sync::atomic::{AtomicBool, Ordering},
};

use arm32_cpu::{Cpu, Memory, Mode, ThumbMemory, reg};
use hashbrown::HashMap;

// fork: `NULL_READ_LIMIT` is ours (the interpreter and the native executor share the one constant).
use wie_core_arm_aot::{
    CodeImage, CompiledArtifact, CompiledExecutor, CompiledExit, CompiledHandle, ExecutionAccess, MemoryPage, NULL_READ_LIMIT, PreparationFuture,
    PreparationState, RegionKey, RunFrame,
};
use wie_util::{Result, WieError};

// The ARM interpreter must be the vendored `patches/arm32_cpu` (Thumb decode table), not the registry
// crate. A `[patch.crates-io]` entry whose version no longer satisfies our `arm32_cpu` requirement is
// dropped — with no warning while that directory is a workspace member — and the build stays green on
// the registry crate. Only the patched crate exports this marker, so that fallback is a compile error
// here. What to do: patches/arm32_cpu/README.md.
const _: () = arm32_cpu::WIE_PATCH;

use crate::{
    aot::Aot,
    engine::{ArmEngine, ArmRegister, EngineRunResult, EngineStopReason, MemoryPermission},
};

pub struct Arm32CpuEngine {
    cpu: Cpu,
    mem: EmulatedMemory,
    aot: Option<Aot>,
}

enum InstructionCacheInvalidation {
    All,
    Address(u32),
}

impl Arm32CpuEngine {
    pub fn new() -> Self {
        Self {
            cpu: Cpu::new(),
            mem: EmulatedMemory::new(),
            aot: None,
        }
    }

    pub fn with_backend(executor: Option<Box<dyn CompiledExecutor>>) -> Self {
        Self {
            aot: executor.map(Aot::new),
            ..Self::new()
        }
    }

    #[cfg(test)]
    pub(crate) fn backed_pages(&self) -> usize {
        self.mem.backed_pages()
    }

    fn is_svc_exception(&self) -> bool {
        self.cpu.reg_get(Mode::User, reg::PC) == 0x08 && (self.cpu.reg_get(Mode::User, reg::CPSR) & 0x1f) == 0x13
    }

    fn read_svc_result(&mut self) -> Result<EngineStopReason> {
        let lr = self.cpu.reg_get(Mode::Supervisor, reg::LR);
        let spsr = self.cpu.reg_get(Mode::Supervisor, reg::SPSR);

        let svc_address = lr.checked_sub(2).ok_or(WieError::InvalidMemoryAccess(lr))?;
        let mut svc_bytes = [0u8; 2];
        self.mem.read_range(svc_address, 2, &mut svc_bytes)?;
        let instruction = u16::from_le_bytes(svc_bytes);
        if instruction & 0xff00 != 0xdf00 {
            return Err(WieError::FatalError(format!(
                "Invalid Thumb SVC instruction {instruction:#06x} at {svc_address:#x}"
            )));
        }

        let category = instruction as u32 & 0xff;

        Ok(EngineStopReason::Svc { category, lr, spsr })
    }

    fn undefined_instruction_message(&self, pc: u32, cpsr: u32, lr: u32) -> String {
        let thumb = cpsr & (1 << 5) != 0;
        let mut bytes = [0u8; 4];
        let insn = match self.mem.read_range(pc, if thumb { 2 } else { 4 }, &mut bytes) {
            Ok(_) if thumb => format!("{:#06x}", u16::from_le_bytes([bytes[0], bytes[1]])),
            Ok(_) => format!("{:#010x}", u32::from_le_bytes(bytes)),
            Err(_) => "unreadable".into(),
        };

        format!(
            "Undefined instruction at pc={pc:#x} ({}) insn={insn} lr={lr:#x}",
            if thumb { "thumb" } else { "arm" }
        )
    }

    fn instruction_cache_invalidation(&self, pc: u32, cpsr: u32) -> Option<InstructionCacheInvalidation> {
        if cpsr & 0x20 != 0 {
            return None;
        }
        let page = self.mem.pages[pc as usize / PAGE_SIZE].bytes.as_ref()?;
        let offset = (pc & PAGE_MASK & !3) as usize;
        let instruction = u32::from_le_bytes(core::array::from_fn(|index| page[offset + index])).rotate_right((pc & 3) * 8);
        // ARM926EJ-S CP15 c7: I-cache all/MVA/set-way and combined I/D invalidation.
        if instruction & 0x0fff_0f10 != 0x0e07_0f10 {
            return None;
        }
        // Matching cache-maintenance opcodes invalidate regardless of NZCV.
        match (instruction & 15, (instruction >> 5) & 7) {
            (5, 0 | 2) | (7, 0) => Some(InstructionCacheInvalidation::All),
            (5, 1) => Some(InstructionCacheInvalidation::Address(
                self.cpu.reg_get(self.cpu.mode(), ((instruction >> 12) & 15) as u8),
            )),
            _ => None,
        }
    }
}

impl Arm32CpuEngine {
    // fork: the instruction loop of an engine with no AOT backend (featurephone and `wie_validate`
    // today). `run`'s loop below is upstream's, and it asks whether a backend is attached three
    // times per guest instruction, reloading the answer after every `step`. This one reads nothing
    // per instruction but pc. A second loop rather than a flag hoisted out of the first: the flag
    // measured no gain, this one −10.7% of the loop's time per frame — the mean of three runs, the
    // least of them −7.3% (docs/report/0603 §3).
    // The two loops must stop at the same place with the same result —
    // `the_loop_without_a_backend_stops_where_the_loop_with_one_does`.
    fn run_interpreter(&mut self, end: u32, count: u32) -> Result<EngineRunResult> {
        let mut budget_consumed = 0;
        let stop_reason = loop {
            let pc = self.cpu.reg_get(Mode::User, reg::PC);

            // The comments on these two paths are in `run`.
            if pc < 0x1000 {
                if self.is_svc_exception() {
                    break self.read_svc_result()?;
                }
                let lr = self.cpu.reg_get(Mode::User, reg::LR);
                tracing::error!("guest branched to {pc:#x}, lr={lr:#x}");
                return Err(WieError::InvalidMemoryAccess(pc));
            }

            if pc == end {
                break EngineStopReason::End;
            }

            if budget_consumed == count {
                break EngineStopReason::Yield;
            }

            // fork: as many Thumb instructions as run before a stop above is due — each as `step`
            // runs it (`patches/arm32_cpu/src/fast.rs`). None ran: this one is `step`'s (ARM state, an
            // svc, an undefined word, pc as an operand), as every instruction was before.
            let mut arm32cpu_memory = self.mem.as_arm32cpu_memory();
            let mut ran = self.cpu.run_thumb(&mut arm32cpu_memory, end, count - budget_consumed);
            if ran == 0 {
                if !(self.cpu.step(&mut arm32cpu_memory)) {
                    let cpsr = self.cpu.reg_get(Mode::Undefined, reg::SPSR);
                    let lr = self.cpu.reg_get(Mode::User, reg::LR);
                    return Err(WieError::FatalError(self.undefined_instruction_message(pc, cpsr, lr)));
                }
                ran = 1;
            }
            if let Some(x) = arm32cpu_memory.memory_error.get() {
                if x >= NULL_READ_LIMIT {
                    return Err(WieError::InvalidMemoryAccess(x));
                }
                self.warn_null_write(x);
            }
            budget_consumed += ran;
        };

        Ok(EngineRunResult {
            stop_reason,
            budget_consumed,
        })
    }
}

impl Arm32CpuEngine {
    /// The instruction a run stopped after: the one before pc. A store does not branch.
    fn stopped_after(&self) -> u32 {
        let thumb = self.cpu.reg_get(Mode::User, reg::CPSR) & 0x20 != 0;
        self.cpu.reg_get(Mode::User, reg::PC).wrapping_sub(if thumb { 2 } else { 4 })
    }

    /// The process's first dropped null write, which `get_page` stopped the run after so that it is
    /// named here — an emulator fault that makes one looks the same as a title's own (docs/report/0767).
    #[cold]
    fn warn_null_write(&self, addr: u32) {
        let pc = self.stopped_after();
        tracing::warn!("guest write through a null pointer ({addr:#x}) at pc={pc:#x} — dropped; logged once per process");
    }
}

impl ArmEngine for Arm32CpuEngine {
    fn run(&mut self, end: u32, count: u32) -> Result<EngineRunResult> {
        // fork: see `run_interpreter`. A backend never appears during a run; one dropped during a
        // run (a failed execution, below) finishes that run in this loop.
        if self.aot.is_none() {
            return self.run_interpreter(end, count);
        }
        if let Some(aot) = &mut self.aot {
            aot.poll_recompilations();
        }
        let mut budget_consumed = 0;
        let mut interpret_one = false;
        let mut lookup_entry = true;
        let stop_reason = loop {
            let pc = self.cpu.reg_get(Mode::User, reg::PC);

            // fork: `run_interpreter` is this loop's twin. A stop added here (a break, a return, a `?`)
            // goes there too — the test named there counts the stops of both and reddens on one alone.
            // This loop runs once per guest instruction, so nothing is read here that only a rare
            // path needs. An SVC leaves pc on its vector (0x08), inside the null page.
            if pc < 0x1000 {
                if self.is_svc_exception() {
                    break self.read_svc_result()?;
                }
                // Same reason as the undefined-instruction message below: the register dump the
                // caller prints is taken after the context is restored, so lr here is the only
                // record of which call site branched to null.
                let lr = self.cpu.reg_get(Mode::User, reg::LR);
                tracing::error!("guest branched to {pc:#x}, lr={lr:#x}");
                return Err(WieError::InvalidMemoryAccess(pc));
            }

            if pc == end {
                break EngineStopReason::End;
            }

            if budget_consumed == count {
                break EngineStopReason::Yield;
            }

            // fork: once the backend is gone this loop reads nothing but pc per instruction — the cpsr
            // read, the cache-maintenance decode and the post-step reads below serve AOT entry lookup
            // only (docs/report/0559 §4 priced two reads here at 23% of the interpreter loop).
            let cpsr = if self.aot.is_some() {
                self.cpu.reg_get(Mode::User, reg::CPSR)
            } else {
                0
            };
            if lookup_entry
                && !interpret_one
                && cpsr & 0x0100_0000 == 0
                && let Some(aot) = &mut self.aot
            {
                let key = RegionKey {
                    pc,
                    thumb: cpsr & 0x20 != 0,
                    cpu_mode: (cpsr & 0x1f) as u8,
                };
                if let Some(handle) = aot.entries.get(&key).copied() {
                    let mut frame = RunFrame {
                        regs: core::array::from_fn(|index| self.cpu.reg_get(Mode::User, index as u8)),
                        cpsr,
                        end,
                        // fork: compiled code counts against the same budget as the loop around it. Upstream
                        // hands none over and adds nothing back, so a run in compiled code never yields.
                        budget: count - budget_consumed,
                        ..RunFrame::default()
                    };
                    let result = {
                        let mut access = MemoryAccess {
                            memory: &mut self.mem,
                            resolve: &aot.entries,
                        };
                        aot.executor.execute(handle, &mut frame, &mut access)
                    };
                    let exit = match result {
                        Ok(exit) => exit,
                        Err(error) => {
                            tracing::warn!(%error, "ARM AOT execution failed; using interpreter");
                            self.aot = None;
                            CompiledExit::Dispatch
                        }
                    };
                    // fork: what the call ran. An executor that does not count hands the field back as it was.
                    budget_consumed = count - frame.budget.min(count - budget_consumed);
                    for (index, value) in frame.regs.into_iter().enumerate() {
                        self.cpu.reg_set(Mode::User, index as u8, value);
                    }
                    self.cpu.reg_set(Mode::User, reg::CPSR, frame.cpsr);
                    if exit == CompiledExit::GuestFault {
                        // fork: the interpreter reads 0 through a null pointer and drops a write through one
                        // (`Arm32CpuMemory::read_page`, `get_page`).
                        // The native executor hands such an access back as `InterpretOne` and never gets
                        // here with one (`compiled_code_reads_through_null_like_the_interpreter`). What is
                        // left is an executor whose fault is terminal as the trait allows — flags and
                        // partial effects not reconstructed — where the instruction cannot be retried.
                        if frame.fault_address < NULL_READ_LIMIT && self.mem.pages[0].bytes.is_none() {
                            tracing::warn!(
                                "guest touched the null page ({:#x}) in AOT-compiled code at pc={:#x}; the interpreter reads 0 there and drops a write",
                                frame.fault_address,
                                frame.regs[15]
                            );
                        }
                        return Err(WieError::InvalidMemoryAccess(frame.fault_address));
                    }
                    interpret_one = exit == CompiledExit::InterpretOne;
                    lookup_entry = true;
                    continue;
                }
                aot.recompile(&key, &self.mem);
            }
            let recheck_after_step = interpret_one;
            interpret_one = false;
            lookup_entry = false;

            let cache_invalidation = if self.aot.is_some() {
                self.instruction_cache_invalidation(pc, cpsr)
            } else {
                None
            };
            let mut arm32cpu_memory = self.mem.as_arm32cpu_memory();
            if !(self.cpu.step(&mut arm32cpu_memory)) {
                // The caller's register dump is taken after every `run_function` on the way out has
                // restored its caller's context, so it shows the thread's initial registers (PC 0),
                // not these. This message is the only record of where the fault was.
                // Read back rather than saved before every step: an instruction `step` rejects has
                // written nothing but pc, and the undefined exception it raised kept the cpsr in its
                // own spsr and banked its own lr (`undefined_instruction_names_the_faulting_pc_and_lr`).
                let cpsr = self.cpu.reg_get(Mode::Undefined, reg::SPSR);
                let lr = self.cpu.reg_get(Mode::User, reg::LR);
                return Err(WieError::FatalError(self.undefined_instruction_message(pc, cpsr, lr)));
            }
            if let Some(x) = arm32cpu_memory.memory_error.get() {
                if x >= NULL_READ_LIMIT {
                    return Err(WieError::InvalidMemoryAccess(x));
                }
                self.warn_null_write(x);
            }
            budget_consumed += 1;
            if self.aot.is_none() {
                continue;
            }
            let next_pc = self.cpu.reg_get(Mode::User, reg::PC);
            let next_cpsr = self.cpu.reg_get(Mode::User, reg::CPSR);
            if next_pc != pc.wrapping_add(if cpsr & 0x20 != 0 { 2 } else { 4 }) || (next_cpsr ^ cpsr) & 0x0100_003f != 0 {
                lookup_entry = true;
            }
            if let Some(invalidation) = cache_invalidation
                && let Some(aot) = &mut self.aot
            {
                let range = match invalidation {
                    InstructionCacheInvalidation::All => 0..TOTAL_MEMORY,
                    InstructionCacheInvalidation::Address(address) => {
                        // ARM926EJ-S cache lines contain 32 bytes.
                        let start = u64::from(address & !31);
                        start..start + 32
                    }
                };
                aot.invalidate(range);
                lookup_entry = true;
            }
            lookup_entry |= recheck_after_step;
        };

        Ok(EngineRunResult {
            stop_reason,
            budget_consumed,
        })
    }

    fn reg_write(&mut self, reg: ArmRegister, value: u32) {
        if reg == ArmRegister::PC && value % 2 == 1 {
            self.cpu.reg_set(Mode::User, reg.into_armv4t(), value - 1);

            let cpsr = self.cpu.reg_get(Mode::User, reg::CPSR);
            self.cpu.reg_set(Mode::User, reg::CPSR, cpsr | (1 << 5)); // T bit

            return;
        }
        self.cpu.reg_set(Mode::User, reg.into_armv4t(), value);
    }

    fn reg_read(&self, reg: ArmRegister) -> u32 {
        self.cpu.reg_get(Mode::User, reg.into_armv4t())
    }

    fn mem_map(&mut self, address: u32, size: usize, _permission: MemoryPermission) {
        self.mem.map(address, size);
    }

    fn mem_reserve(&mut self, address: u32, size: usize) {
        // ponytail: compiled code reads the page table itself and its fault on an unbacked page is
        // terminal (`CompiledExit::GuestFault`), so an engine with an executor backs the range now.
        // Lazy there needs that fault handed back to the interpreter, as the null read already is.
        if self.aot.is_some() {
            self.mem.map(address, size);
        } else {
            self.mem.reserve(address, size);
        }
    }

    fn mem_write(&mut self, address: u32, data: &[u8]) -> Result<()> {
        self.mem.write_range(address, data)
    }

    fn mem_read(&mut self, address: u32, size: usize, result: &mut [u8]) -> Result<usize> {
        self.mem.read_range(address, size, result)
    }

    fn is_mapped(&self, address: u32, size: usize) -> bool {
        self.mem.is_mapped(address, size)
    }

    fn record_image(&mut self, address: u32, size: usize) {
        if let Some(aot) = &mut self.aot {
            aot.record_image(address, size);
        }
    }

    fn begin_preparation(&mut self) -> Result<Option<PreparationFuture>> {
        if let Some(aot) = &mut self.aot {
            return aot.begin(&self.mem);
        }
        Ok(None)
    }

    fn is_preparing(&self) -> bool {
        self.aot.as_ref().is_some_and(|aot| aot.state != PreparationState::Ready)
    }

    fn finish_preparation(&mut self, result: Result<CompiledArtifact>) {
        if let Some(aot) = &mut self.aot
            && !aot.finish(result)
        {
            self.aot = None;
        }
    }

    // Before preparation the snapshot is yet to be taken, from memory. After it, the regions over
    // these bytes are dropped and recompiled from memory on their next entry (the CP15 path). During
    // it the snapshot in flight is already stale and cannot be recalled, so the backend goes.
    fn code_written(&mut self, address: u32, size: usize) {
        let Some(aot) = &mut self.aot else { return };
        match aot.state {
            PreparationState::Loading => {}
            PreparationState::Ready => aot.invalidate(u64::from(address)..u64::from(address) + size as u64),
            PreparationState::Preparing => {
                tracing::warn!("guest code at {address:#x} was rewritten while ARM AOT was preparing; using interpreter");
                self.aot = None;
            }
        }
    }
}

struct MemoryAccess<'a> {
    memory: &'a mut EmulatedMemory,
    resolve: &'a HashMap<RegionKey, CompiledHandle>,
}

impl ExecutionAccess for MemoryAccess<'_> {
    fn pages(&mut self) -> &mut [MemoryPage; 0x10000] {
        &mut self.memory.pages
    }

    fn resolve(&self, pc: u32, cpsr: u32) -> Option<CompiledHandle> {
        if cpsr & 0x0100_0000 != 0 {
            return None;
        }
        self.resolve
            .get(&RegionKey {
                pc,
                thumb: cpsr & 0x20 != 0,
                cpu_mode: (cpsr & 0x1f) as u8,
            })
            .copied()
    }

    fn word_range(&mut self, address: u32, words: u32) -> Option<(&mut [u8], &mut [u8])> {
        if !address.is_multiple_of(4) {
            return None;
        }
        MemoryPage::transfer_range(&mut self.memory.pages, address, words).ok()
    }
}

impl ArmRegister {
    fn into_armv4t(self) -> u8 {
        match self {
            ArmRegister::R0 => 0,
            ArmRegister::R1 => 1,
            ArmRegister::R2 => 2,
            ArmRegister::R3 => 3,
            ArmRegister::R4 => 4,
            ArmRegister::R5 => 5,
            ArmRegister::R6 => 6,
            ArmRegister::R7 => 7,
            ArmRegister::R8 => 8,
            ArmRegister::SB => 9,
            ArmRegister::SL => 10,
            ArmRegister::FP => 11,
            ArmRegister::IP => 12,
            ArmRegister::SP => reg::SP,
            ArmRegister::LR => reg::LR,
            ArmRegister::PC => reg::PC,
            ArmRegister::Cpsr => reg::CPSR,
        }
    }
}

const TOTAL_MEMORY: u64 = 0x100000000;
const PAGE_SIZE: usize = 0x10000;
const PAGE_MASK: u32 = (PAGE_SIZE - 1) as _;
static ZERO_PAGE: [u8; PAGE_SIZE] = [0; PAGE_SIZE];
// ponytail: one flag per process, not per engine — per-engine needs a field on EmulatedMemory.
static NULL_READ_SEEN: AtomicBool = AtomicBool::new(false);
static NULL_WRITE_SEEN: AtomicBool = AtomicBool::new(false);

pub(crate) struct EmulatedMemory {
    pages: Box<[MemoryPage; 0x10000]>,
    /// Page indices that are mapped without being backed (`reserve`): a page here with no `bytes`
    /// reads as zeroes and gets its bytes at the first write. To the guest and to the host's
    /// reads and writes it is a mapped page of zeroes; only the host's memory differs.
    // ponytail: one range, the guest heap. A second reservation needs a list (or a bit per page).
    reserved: core::ops::Range<usize>,
}

impl EmulatedMemory {
    fn new() -> Self {
        Self {
            pages: (0..TOTAL_MEMORY / PAGE_SIZE as u64)
                .map(|_| MemoryPage::default())
                .collect::<Vec<_>>()
                .into_boxed_slice()
                .try_into()
                .ok()
                .unwrap(),
            reserved: 0..0,
        }
    }

    /// Map `size` bytes at `address` without backing them — see `reserved`.
    fn reserve(&mut self, address: u32, size: usize) {
        debug_assert!(self.reserved.is_empty(), "one reserved range");
        self.reserved = address as usize / PAGE_SIZE..(address as usize + size).div_ceil(PAGE_SIZE);
    }

    /// The bytes of the page at `index` for a write: a reserved page gets them here.
    // fork: inlined with `read_page` and `get_page` — a guest load or store was a call to each
    // (3.12 → 3.06 ns per instruction on the ruler below, docs/report/0755 §2).
    #[inline(always)]
    fn page_mut(&mut self, index: usize) -> Option<&mut [u8; PAGE_SIZE]> {
        let page = &mut self.pages[index];
        if page.bytes.is_none() && self.reserved.contains(&index) {
            page.bytes = Some(Box::new([0; PAGE_SIZE]));
        }
        page.bytes.as_deref_mut()
    }

    #[cfg(test)]
    fn backed_pages(&self) -> usize {
        self.pages.iter().filter(|page| page.bytes.is_some()).count()
    }

    fn as_arm32cpu_memory(&mut self) -> Arm32CpuMemory<'_> {
        Arm32CpuMemory::new(self)
    }

    fn map(&mut self, address: u32, size: usize) {
        let page_start = address & !PAGE_MASK;
        let page_end = (address + size as u32 + PAGE_MASK) & !PAGE_MASK;

        for page in (page_start..page_end).step_by(PAGE_SIZE) {
            let index = page as usize / PAGE_SIZE;
            let page_data = &mut self.pages[index];
            // A reserved page is mapped already, and stays unbacked until it is written.
            if page_data.bytes.is_none() && !self.reserved.contains(&index) {
                page_data.bytes = Some(Box::new([0; PAGE_SIZE]));
            }
        }
    }

    fn read_range(&self, address: u32, size: usize, result: &mut [u8]) -> Result<usize> {
        let mut remaining_size = size;
        let mut current_address = address;

        while remaining_size > 0 {
            let page_address = current_address & !PAGE_MASK;
            let index = page_address as usize / PAGE_SIZE;
            let page_data = match self.pages[index].bytes.as_deref() {
                Some(bytes) => bytes,
                None if self.reserved.contains(&index) => &ZERO_PAGE,
                None => return Err(WieError::InvalidMemoryAccess(current_address)),
            };
            let offset = (current_address - page_address) as usize;
            let available_bytes = (PAGE_SIZE - offset).min(remaining_size);

            result[size - remaining_size..size - remaining_size + available_bytes].copy_from_slice(&page_data[offset..offset + available_bytes]);
            remaining_size -= available_bytes;
            current_address = current_address.wrapping_add(available_bytes as u32);
        }

        Ok(size)
    }

    fn write_range(&mut self, address: u32, data: &[u8]) -> Result<()> {
        let mut current_address = address;
        let mut data_index = 0;

        while data_index < data.len() {
            let page_address = current_address & !PAGE_MASK;
            let bytes = self
                .page_mut(page_address as usize / PAGE_SIZE)
                .ok_or(WieError::InvalidMemoryAccess(current_address))?;
            let offset = (current_address - page_address) as usize;
            let available_bytes = (PAGE_SIZE - offset).min(data.len() - data_index);

            bytes[offset..offset + available_bytes].copy_from_slice(&data[data_index..data_index + available_bytes]);
            data_index += available_bytes;
            current_address += available_bytes as u32;
        }

        Ok(())
    }

    pub(crate) fn code_image(&self, address: u32, size: usize) -> Result<CodeImage> {
        let mut bytes = alloc::vec![0; size];
        self.read_range(address, size, &mut bytes)?;
        Ok(CodeImage { address, bytes })
    }

    fn is_mapped(&self, address: u32, size: usize) -> bool {
        let page_start = address & !PAGE_MASK;
        let page_end = (address + size as u32 + PAGE_MASK) & !PAGE_MASK;

        let mapped = |index: usize| self.pages[index].bytes.is_some() || self.reserved.contains(&index);
        // The first page is asked on its own: a zero `size` still names the page at `address`.
        mapped(page_start as usize / PAGE_SIZE) && (page_start..page_end).step_by(PAGE_SIZE).all(|page| mapped(page as usize / PAGE_SIZE))
    }
}

struct Arm32CpuMemory<'a> {
    emulated_memory: &'a mut EmulatedMemory,
    /// The address of the last access that failed — or, below [`NULL_READ_LIMIT`], of the process's first
    /// dropped null write (`get_page`). A `Cell`: a load takes this object shared (`ThumbMemory`).
    memory_error: Cell<Option<u32>>,
}

impl<'a> Arm32CpuMemory<'a> {
    fn new(emulated_memory: &'a mut EmulatedMemory) -> Self {
        Self {
            emulated_memory,
            memory_error: Cell::new(None),
        }
    }

    /// A guest READ below [`NULL_READ_LIMIT`] of unmapped memory yields 0 instead of faulting, and a
    /// guest WRITE there is dropped (`get_page`); jumps there (`run`'s `pc < 0x1000`) and host-side
    /// reads and writes still fault.
    ///
    /// Shipped titles read through null and go on: `2b1ed0c8d061` asks for a sound file whose name
    /// it misspells, keeps the empty sound, and later builds `*(null) + 8` as the data pointer it
    /// hands over with size 0. That typo is in the shipped binary, so the handset read address 0
    /// and survived; faulting here stopped the title at its first serve (`docs/report/0391`).
    ///
    /// A reserved page nobody wrote reads 0 as well, and a read does not back it.
    #[inline(always)]
    fn read_page(&self, addr: u32) -> Option<&[u8; PAGE_SIZE]> {
        let index = addr as usize / PAGE_SIZE;
        let page = self.emulated_memory.pages[index].bytes.as_deref();
        // `addr < NULL_READ_LIMIT` is in page 0, so one test of the page covers both cases below.
        if page.is_none() {
            if addr < NULL_READ_LIMIT {
                if !NULL_READ_SEEN.swap(true, Ordering::Relaxed) {
                    tracing::warn!("guest read through a null pointer ({addr:#x}) — reads as 0; logged once per process");
                }
                return Some(&ZERO_PAGE);
            }
            if self.emulated_memory.reserved.contains(&index) {
                return Some(&ZERO_PAGE);
            }
            self.memory_error.set(Some(addr));
        }
        page
    }

    /// A guest WRITE below [`NULL_READ_LIMIT`] of unmapped memory is dropped instead of faulting: the
    /// page stays unmapped and goes on reading 0.
    ///
    /// Shipped titles write through null and go on, as they read through it (`read_page`):
    /// `c36cbe78011f` frees its field's tile arrays for the milking scene and zeroes their handles,
    /// then marks the tiles under a sprite there — `*(null) + 8 + n` is where the byte goes. The scene
    /// opens every game month and the store comes 16 to 20 s into it whatever is pressed, so the
    /// handset did not stop on it; faulting here ended the title there (`docs/report/0767`).
    #[inline(always)]
    fn get_page(&mut self, addr: u32) -> Option<&mut [u8; PAGE_SIZE]> {
        let page_data = self.emulated_memory.page_mut(addr as usize / PAGE_SIZE);
        if page_data.is_none() {
            if addr < NULL_READ_LIMIT {
                // The process's first is left in `memory_error`: that ends the run after this instruction
                // (`faulted`), where the loop knows pc and logs it (`warn_null_write`). Not a fault — `fault`.
                if self.memory_error.get().is_none() && !NULL_WRITE_SEEN.swap(true, Ordering::Relaxed) {
                    self.memory_error.set(Some(addr));
                }
                return None;
            }
            self.memory_error.set(Some(addr));
        }
        page_data
    }

    /// The address of the access that failed. One below [`NULL_READ_LIMIT`] is `get_page`'s note of a
    /// dropped write, which a failed access after it overwrites.
    #[cfg(test)]
    fn fault(&self) -> Option<u32> {
        self.memory_error.get().filter(|&addr| addr >= NULL_READ_LIMIT)
    }
}

impl ThumbMemory for Arm32CpuMemory<'_> {
    /// The page `pc` is in, when it is backed: an unbacked one (null, reserved, unmapped) is `r16`'s to answer.
    #[inline(always)]
    fn code(&self, pc: u32) -> Option<(u32, &[u8])> {
        let page = self.emulated_memory.pages[pc as usize / PAGE_SIZE].bytes.as_deref()?;
        Some((pc & !PAGE_MASK, page))
    }

    // fork: the three loads carry no `#[inline(always)]` — the compiler places them. Forced into the
    // run loop they read 8 % slower per instruction as the browser's wasm, and forced out of it 3 %
    // (0.78 · 0.74 against 0.72 of main — docs/report/0764 §3).
    fn load8(&self, addr: u32) -> u8 {
        self.read_page(addr).map_or(0, |page| page[(addr & PAGE_MASK) as usize])
    }

    fn load16(&self, addr: u32) -> u16 {
        let offset = (addr & PAGE_MASK) as usize;
        self.read_page(addr)
            .map_or(0, |page| u16::from_le_bytes(page[offset..offset + 2].try_into().unwrap()))
    }

    fn load32(&self, addr: u32) -> u32 {
        let offset = (addr & PAGE_MASK) as usize;
        self.read_page(addr)
            .map_or(0, |page| u32::from_le_bytes(page[offset..offset + 4].try_into().unwrap()))
    }

    #[inline(always)]
    fn faulted(&self) -> bool {
        self.memory_error.get().is_some()
    }
}

impl Memory for Arm32CpuMemory<'_> {
    fn r8(&mut self, addr: u32) -> u8 {
        self.load8(addr)
    }

    fn r16(&mut self, addr: u32) -> u16 {
        self.load16(addr)
    }

    fn r32(&mut self, addr: u32) -> u32 {
        self.load32(addr)
    }

    fn w8(&mut self, addr: u32, val: u8) {
        let offset = addr & PAGE_MASK;

        let page = self.get_page(addr);
        if page.is_none() {
            return;
        }

        let data = page.unwrap();

        data[offset as usize] = val;
    }

    fn w16(&mut self, addr: u32, val: u16) {
        let offset = addr & PAGE_MASK;

        let page = self.get_page(addr);
        if page.is_none() {
            return;
        }

        let data = page.unwrap();

        data[offset as usize..offset as usize + 2].copy_from_slice(&val.to_le_bytes());
    }

    fn w32(&mut self, addr: u32, val: u32) {
        let offset = addr & PAGE_MASK;

        let page = self.get_page(addr);
        if page.is_none() {
            return;
        }

        let data = page.unwrap();

        data[offset as usize..offset as usize + 4].copy_from_slice(&val.to_le_bytes());
    }
}

#[cfg(test)]
mod tests {
    extern crate std;

    use alloc::{boxed::Box, sync::Arc, vec};
    use core::{
        sync::atomic::{AtomicBool, Ordering},
        task::Poll,
    };
    use std::{
        thread,
        time::{Duration, Instant},
    };

    use arm32_cpu::Memory;
    use spin::Mutex;
    use test_utils::TestNativeExecutor;
    use wie_core_arm_aot::{CompileRequest, CompiledArtifact, CompiledExecutor, CompiledHandle, CompiledRegion, ManifestRegion};

    use crate::{
        Allocator,
        engine::{ArmEngine, ArmRegister, EngineStopReason, MemoryPermission},
    };

    use super::*;

    #[test]
    fn memory_reads_wrap_at_the_last_guest_page() {
        let mut engine = Arm32CpuEngine::new();
        engine.mem.pages[0xffff] = MemoryPage {
            bytes: Some(Box::new([b'x'; PAGE_SIZE])),
        };
        engine.mem_map(0, PAGE_SIZE, MemoryPermission::ReadWrite);
        engine.mem_write(0, b"y").unwrap();
        let mut bytes = [0; 2];
        assert_eq!(engine.mem_read(u32::MAX, 2, &mut bytes).unwrap(), 2);
        assert_eq!(&bytes, b"xy");
    }

    // The guest heap: a mapped range of zeroes to the guest and to the host's reads and writes, and
    // host memory only for the 64 KB pages something wrote.
    #[test]
    fn reserved_memory_reads_zero_and_is_backed_by_its_first_write() {
        let mut engine = Arm32CpuEngine::new();
        engine.mem_reserve(0x4000_0000, 0x1000_0000);
        engine.mem_map(0x4000_0000, 0x10_0000, MemoryPermission::ReadWrite); // what an allocator's `map` does
        assert!(engine.is_mapped(0x4fff_fffc, 4));
        assert!(!engine.is_mapped(0x4fff_fffc, 8));

        let mut memory = engine.mem.as_arm32cpu_memory();
        assert_eq!((memory.r8(0x4123_4567), memory.r32(0x4fff_fffc), memory.memory_error.get()), (0, 0, None));
        let mut bytes = [1; 8];
        engine.mem_read(0x4000_fffc, 8, &mut bytes).unwrap();
        assert_eq!(bytes, [0; 8]);
        assert_eq!(engine.mem.backed_pages(), 0, "a read backs nothing");

        let mut memory = engine.mem.as_arm32cpu_memory();
        memory.w32(0x4123_4564, 0x1234_5678);
        assert_eq!((memory.r32(0x4123_4564), memory.memory_error.get()), (0x1234_5678, None));
        engine.mem_write(0x4000_fffe, b"wxyz").unwrap();
        engine.mem_read(0x4000_fffe, 4, &mut bytes[..4]).unwrap();
        assert_eq!(&bytes[..4], b"wxyz");
        assert_eq!(engine.mem.backed_pages(), 3);

        // Outside the range an unmapped page is still a fault.
        let mut memory = engine.mem.as_arm32cpu_memory();
        memory.w8(0x5000_0000, 1);
        assert_eq!(memory.memory_error.get(), Some(0x5000_0000));
        assert!(engine.mem_write(0x3fff_ffff, b"ab").is_err());
        assert!(engine.mem_read(0x4fff_ffff, 2, &mut bytes).is_err());
    }

    // Compiled code reads the page table itself: under an executor the range is backed up front.
    #[test]
    fn an_engine_with_an_executor_backs_reserved_memory_at_once() {
        let mut engine = Arm32CpuEngine::with_backend(Some(Box::new(DeferredExecutor(Default::default()))));
        engine.mem_reserve(0x4000_0000, 2 * PAGE_SIZE);
        assert_eq!(engine.mem.backed_pages(), 2);
    }

    #[derive(Default)]
    struct Responses {
        requests: Vec<Vec<wie_core_arm_aot::CompileRegion>>,
        ready: Option<futures::channel::oneshot::Sender<Result<CompiledArtifact>>>,
        released: Vec<CompiledHandle>,
        executed: Vec<u32>,
    }

    struct DeferredExecutor(Arc<Mutex<Responses>>);

    impl CompiledExecutor for DeferredExecutor {
        fn prepare(&mut self, request: CompileRequest) -> PreparationFuture {
            let (sender, receiver) = futures::channel::oneshot::channel();
            let mut state = self.0.lock();
            state.requests.push(request.regions.flatten().collect());
            state.ready = Some(sender);
            Box::pin(async move {
                receiver
                    .await
                    .unwrap_or_else(|_| Err(WieError::FatalError("preparation cancelled".into())))
            })
        }

        fn release(&mut self, handle: CompiledHandle) {
            self.0.lock().released.push(handle);
        }

        fn execute(&mut self, handle: CompiledHandle, _: &mut RunFrame, _: &mut dyn ExecutionAccess) -> Result<CompiledExit> {
            self.0.lock().executed.push(handle.module);
            Ok(CompiledExit::InterpretOne)
        }
    }

    fn artifact(request: &[wie_core_arm_aot::CompileRegion], module: u32) -> CompiledArtifact {
        CompiledArtifact {
            regions: request
                .iter()
                .filter(|region| region.ir.entry.thumb)
                .enumerate()
                .map(|(slot, region)| CompiledRegion {
                    manifest: ManifestRegion {
                        entry: RegionKey { ..region.ir.entry },
                        instruction_pcs: region
                            .ir
                            .blocks
                            .iter()
                            .flat_map(|block| &block.instructions)
                            .take(2)
                            .map(|instruction| instruction.pc.get())
                            .collect(),
                        code_ranges: region
                            .ir
                            .blocks
                            .iter()
                            .map(|block| {
                                let last = block.instructions.last().unwrap();
                                u64::from(block.instructions[0].pc.get())..u64::from(last.pc.get()) + u64::from(last.size)
                            })
                            .collect(),
                    },
                    handle: CompiledHandle { module, slot: slot as u32 },
                })
                .collect(),
        }
    }

    #[test]
    fn preparation_snapshots_final_file_bytes_without_bss_or_duplicate_ranges() {
        let responses = Arc::new(Mutex::new(Responses::default()));
        let mut aot = Aot::new(Box::new(DeferredExecutor(responses.clone())));
        let mut memory = EmulatedMemory::new();
        memory.map(0x1000, 0x10000);
        memory.write_range(0x3ffe, &[1, 0x20, 2, 0x21, 0x70, 0x47]).unwrap();
        aot.record_image(0x3ffe, 6);
        aot.record_image(0x4000, 2);
        memory.write_range(0x4000, &[7, 0x21]).unwrap();
        let _preparation = aot.begin(&memory).unwrap().unwrap();

        let state = responses.lock();
        assert_eq!(state.requests.len(), 1);
        let request = &state.requests[0];
        let instructions: Vec<_> = request
            .iter()
            .filter(|region| region.ir.entry.thumb)
            .flat_map(|region| &region.ir.blocks)
            .flat_map(|block| &block.instructions)
            .collect();
        assert_eq!(
            instructions.iter().map(|instruction| instruction.pc.get()).collect::<Vec<_>>(),
            [0x3ffe, 0x4000, 0x4002]
        );
        for (instruction, immediate) in instructions.iter().zip([1, 7]) {
            assert!(
                matches!(instruction.operation, wie_core_arm_aot::ir::Operation::Alu { right: wie_core_arm_aot::ir::Operand { value: wie_core_arm_aot::ir::Value::Immediate(value), .. }, .. } if value == immediate)
            );
        }
        assert!(aot.state == PreparationState::Preparing);
        drop(state);
        assert!(aot.begin(&memory).unwrap().is_none());
        assert_eq!(responses.lock().requests.len(), 1);
        assert!(aot.state == PreparationState::Preparing);
    }

    #[test]
    fn invalidated_regions_recompile_on_entry_without_blocking_other_code() {
        let responses = Arc::new(Mutex::new(Responses::default()));
        let mut engine = Arm32CpuEngine::with_backend(Some(Box::new(DeferredExecutor(responses.clone()))));
        engine.mem_map(0x1000, 0x1000, MemoryPermission::ReadWriteExecute);
        for pc in [0x1000, 0x1040] {
            engine.mem_write(pc, &[1, 0x30, 0x70, 0x47]).unwrap();
            engine.record_image(pc, 4);
        }
        let preparation = engine.begin_preparation().unwrap().unwrap();
        let compiled = artifact(&responses.lock().requests[0], 0);
        assert!(responses.lock().ready.take().unwrap().send(Ok(compiled)).is_ok());
        engine.finish_preparation(futures::executor::block_on(preparation));
        let key = RegionKey {
            pc: 0x1000,
            thumb: true,
            cpu_mode: 0x1f,
        };
        for wrong in [
            RegionKey { pc: 0x1001, ..key },
            RegionKey { pc: 0x1004, ..key },
            RegionKey { thumb: false, ..key },
            RegionKey { cpu_mode: 0x13, ..key },
        ] {
            assert!(!engine.aot.as_ref().unwrap().entries.contains_key(&wrong));
        }
        engine.mem_write(0x1000, &[2, 0x30]).unwrap();
        engine.mem.as_arm32cpu_memory().w16(0x1000, 0x3003);
        engine.aot.as_mut().unwrap().invalidate(0x1020..0x1040);
        assert!(engine.aot.as_ref().unwrap().entries.contains_key(&key));

        // MVA addresses any byte in the cache line, not only the region's entry PC.
        engine.mem_write(0x1080, &0xee070f35u32.to_le_bytes()).unwrap();
        engine.reg_write(ArmRegister::Cpsr, 0x1f);
        engine.reg_write(ArmRegister::PC, 0x1080);
        engine.reg_write(ArmRegister::R0, 0x101f);
        engine.run(0x1084, 1).unwrap();
        let aot = engine.aot.as_ref().unwrap();
        assert!(!aot.entries.contains_key(&key));
        assert!(!aot.entries.contains_key(&RegionKey { pc: 0x1002, ..key }));
        assert!(aot.entries.contains_key(&RegionKey { pc: 0x1040, ..key }));
        assert_eq!(responses.lock().requests.len(), 1);

        engine.reg_write(ArmRegister::Cpsr, 0x3f);
        engine.reg_write(ArmRegister::PC, 0x1001);
        engine.reg_write(ArmRegister::LR, 0x2000);
        engine.reg_write(ArmRegister::R0, 0);
        engine.run(0x2000, 10).unwrap();
        assert_eq!(engine.reg_read(ArmRegister::R0), 3);
        assert!(responses.lock().executed.is_empty());
        assert_eq!(responses.lock().requests.len(), 2);
        assert!(responses.lock().requests[1].iter().all(|region| region.ir.entry.thumb));
        engine.reg_write(ArmRegister::PC, 0x1041);
        engine.run(0x2000, 10).unwrap();
        assert_eq!(responses.lock().executed.as_slice(), &[0, 0]);

        // A second explicit flush supersedes a pending snapshot; no page versions are needed.
        engine.mem.as_arm32cpu_memory().w16(0x1000, 0x3004);
        engine.aot.as_mut().unwrap().invalidate(0x1000..0x1020);
        let stale = artifact(&responses.lock().requests[1], 1);
        assert!(responses.lock().ready.take().unwrap().send(Ok(stale)).is_ok());
        engine.reg_write(ArmRegister::PC, 0x1001);
        engine.reg_write(ArmRegister::R0, 0);
        engine.run(0x2000, 10).unwrap();
        assert_eq!(engine.reg_read(ArmRegister::R0), 4);
        assert_eq!(responses.lock().requests.len(), 3);
        assert!(!engine.aot.as_ref().unwrap().entries.contains_key(&key));
        assert_eq!(responses.lock().released.iter().map(|handle| handle.module).collect::<Vec<_>>(), [0, 1]);

        let fresh = artifact(&responses.lock().requests[2], 2);
        assert!(responses.lock().ready.take().unwrap().send(Ok(fresh)).is_ok());
        engine.reg_write(ArmRegister::PC, 0x1001);
        engine.run(0x2000, 10).unwrap();
        assert_eq!(engine.aot.as_ref().unwrap().entries.get(&key).unwrap().module, 2);
        assert_eq!(responses.lock().executed.as_slice(), &[0, 0, 2, 2]);

        engine.aot.as_mut().unwrap().invalidate(0..TOTAL_MEMORY);
        assert!(engine.aot.as_ref().unwrap().entries.is_empty());
        engine.reg_write(ArmRegister::PC, 0x1001);
        engine.run(0x2000, 10).unwrap();
        assert!(
            responses
                .lock()
                .ready
                .take()
                .unwrap()
                .send(Err(WieError::FatalError("compile failed".into())))
                .is_ok()
        );
        engine.reg_write(ArmRegister::PC, 0x1001);
        engine.run(0x2000, 10).unwrap();
        assert!(!engine.aot.as_ref().unwrap().entries.contains_key(&key));
        assert_eq!(responses.lock().requests.len(), 4);
    }

    // fork: `invalidated_span` covers every dropped region, not the last one dropped. With the span
    // overwritten instead of widened, a region dropped earlier lies outside it, is never recompiled and
    // stays interpreted for good — correct, slower, and seen by no other test.
    #[test]
    fn regions_dropped_apart_both_recompile_on_entry() {
        for order in [[0x1000, 0x8000], [0x8000, 0x1000]] {
            let responses = Arc::new(Mutex::new(Responses::default()));
            let mut aot = Aot::new(Box::new(DeferredExecutor(responses.clone())));
            let mut memory = EmulatedMemory::new();
            memory.map(0x1000, 0x10000);
            for pc in order {
                memory.write_range(pc, &[1, 0x30, 0x70, 0x47]).unwrap(); // adds r0, #1; bx lr
                aot.record_image(pc, 4);
            }
            let preparation = aot.begin(&memory).unwrap().unwrap();
            let compiled = artifact(&responses.lock().requests[0], 0);
            assert!(responses.lock().ready.take().unwrap().send(Ok(compiled)).is_ok());
            assert!(aot.finish(futures::executor::block_on(preparation)));
            for pc in order {
                aot.invalidate(u64::from(pc)..u64::from(pc) + 4);
            }
            assert!(aot.entries.is_empty());
            for (recompiled, pc) in order.into_iter().enumerate() {
                let key = RegionKey {
                    pc,
                    thumb: true,
                    cpu_mode: 0x1f,
                };
                aot.recompile(&key, &memory);
                assert_eq!(responses.lock().requests.len(), 2 + recompiled, "{pc:#x} of {order:x?}");
            }
        }
    }

    // fork: binary patches and hooks rewrite guest code from the host (`ArmCore::write_code`), and no
    // plain store invalidates compiled code. Whatever state the backend is in, compiled code must
    // not go on running the bytes from before the write.
    #[test]
    fn host_code_writes_reach_the_aot_backend_in_every_preparation_state() {
        let key = RegionKey {
            pc: 0x1000,
            thumb: true,
            cpu_mode: 0x1f,
        };
        for finish in [true, false] {
            let responses = Arc::new(Mutex::new(Responses::default()));
            let mut core = crate::ArmCore::new(wie_backend::Options {
                enable_gdbserver: false,
                aot: Some(Box::new(DeferredExecutor(responses.clone()))),
                profile: None,
            })
            .unwrap();
            core.load(&[1, 0x30, 0x70, 0x47], 0x1000, 0x1000).unwrap(); // adds r0, #1; bx lr
            let aot = |core: &crate::ArmCore, check: &dyn Fn(Option<&Aot>)| {
                check(core.inner.lock().engine.as_any().downcast_ref::<Arm32CpuEngine>().unwrap().aot.as_ref())
            };

            // Before preparation: the snapshot is taken afterwards, from memory, so the write is in it.
            core.write_code(0x1000, &[2, 0x30]).unwrap();
            let preparation = core.inner.lock().engine.begin_preparation().unwrap().unwrap();
            {
                let state = responses.lock();
                let region = state.requests[0].iter().find(|region| region.ir.entry == key).unwrap();
                assert!(matches!(
                    region.ir.blocks[0].instructions[0].operation,
                    wie_core_arm_aot::ir::Operation::Alu {
                        right: wie_core_arm_aot::ir::Operand {
                            value: wie_core_arm_aot::ir::Value::Immediate(2),
                            ..
                        },
                        ..
                    }
                ));
            }

            if finish {
                // After it: the regions over the written bytes go, to be recompiled from memory.
                let compiled = artifact(&responses.lock().requests[0], 0);
                assert!(responses.lock().ready.take().unwrap().send(Ok(compiled)).is_ok());
                core.inner.lock().engine.finish_preparation(futures::executor::block_on(preparation));
                aot(&core, &|aot| assert!(aot.unwrap().entries.contains_key(&key)));
                core.write_code(0x1000, &[3, 0x30]).unwrap();
                aot(&core, &|aot| assert!(!aot.unwrap().entries.contains_key(&key)));
                assert_eq!(responses.lock().released.len(), 1);
            } else {
                // During it: the snapshot in flight is stale, so the backend goes and the interpreter runs.
                core.write_code(0x1000, &[3, 0x30]).unwrap();
                aot(&core, &|aot| assert!(aot.is_none()));
                assert!(!core.is_preparing());
            }
        }
    }

    #[test]
    fn failed_preparation_does_not_install_late_results() {
        let responses = Arc::new(Mutex::new(Responses::default()));
        let mut aot = Aot::new(Box::new(DeferredExecutor(responses.clone())));
        let mut memory = EmulatedMemory::new();
        memory.map(0x1000, 0x1000);
        aot.record_image(0x1000, 4);
        let preparation = aot.begin(&memory).unwrap().unwrap();
        assert!(
            responses
                .lock()
                .ready
                .take()
                .unwrap()
                .send(Err(WieError::FatalError("compile failed".into())))
                .is_ok()
        );
        assert!(!aot.finish(futures::executor::block_on(preparation)));
        assert!(aot.state == PreparationState::Ready);
        let late = artifact(&responses.lock().requests[0], 0);
        assert!(!aot.finish(Ok(late)));
        assert!(aot.entries.is_empty());
        assert_eq!(responses.lock().requests.len(), 1);
    }

    struct TestExecutor {
        calls: Arc<Mutex<(u32, bool)>>,
        completed: Option<u32>,
    }

    impl CompiledExecutor for TestExecutor {
        fn prepare(&mut self, request: CompileRequest) -> PreparationFuture {
            let compiled = artifact(&request.regions.flatten().collect::<Vec<_>>(), 0);
            Box::pin(async move { Ok(compiled) })
        }

        fn release(&mut self, _: CompiledHandle) {}

        fn execute(&mut self, handle: CompiledHandle, frame: &mut RunFrame, access: &mut dyn ExecutionAccess) -> Result<CompiledExit> {
            self.calls.lock().0 += 1;
            assert_eq!(access.resolve(frame.regs[15], frame.cpsr).map(|handle| handle.slot), Some(handle.slot));
            assert!(access.resolve(frame.regs[15], frame.cpsr | 0x0100_0000).is_none());
            if let Some(completed) = self.completed {
                if completed != 0 {
                    access.pages()[2].bytes.as_mut().unwrap()[..4].copy_from_slice(&42u32.to_le_bytes());
                    frame.regs[0] = 43;
                    frame.regs[15] += completed * 2;
                }
                return Err(WieError::FatalError("injected backend failure at an instruction boundary".into()));
            }
            Ok(CompiledExit::InterpretOne)
        }
    }

    impl Drop for TestExecutor {
        fn drop(&mut self) {
            self.calls.lock().1 = true;
        }
    }

    #[test]
    fn interpreter_handoff_and_backend_failure_preserve_progress_and_budget() {
        for (completed, budget) in [(None, 10), (None, 1), (Some(0), 10), (Some(2), 10), (Some(2), 2)] {
            let calls = Arc::new(Mutex::new((0, false)));
            let mut engine = Arm32CpuEngine::with_backend(Some(Box::new(TestExecutor {
                calls: calls.clone(),
                completed,
            })));
            engine.mem_map(0x1000, 6, MemoryPermission::ReadWriteExecute);
            engine.mem_map(0x20000, 4, MemoryPermission::ReadWrite);
            engine.mem_write(0x1000, &[0x08, 0x60, 0x01, 0x30, 0x70, 0x47]).unwrap(); // str r0, [r1]; add r0, #1; bx lr
            engine.reg_write(ArmRegister::R0, 42);
            engine.reg_write(ArmRegister::R1, 0x20000);
            engine.reg_write(ArmRegister::Cpsr, 0x3f);
            engine.reg_write(ArmRegister::PC, 0x1001);
            engine.reg_write(ArmRegister::LR, 0x2000);
            engine.record_image(0x1000, 6);
            let preparation = engine.begin_preparation().unwrap().unwrap();
            engine.finish_preparation(futures::executor::block_on(preparation));
            let mut result = engine.run(0x2000, budget).unwrap();
            let mut consumed = result.budget_consumed;
            if budget == 1 {
                assert!(matches!(result.stop_reason, EngineStopReason::Yield));
                assert_eq!(consumed, 1);
                assert_eq!(engine.reg_read(ArmRegister::PC), 0x1002);
                result = engine.run(0x2000, 2).unwrap();
                consumed += result.budget_consumed;
            }
            assert_eq!(consumed, 3 - completed.unwrap_or(0));
            assert_eq!(engine.reg_read(ArmRegister::Cpsr), 0x1f);
            assert_eq!(engine.aot.is_some(), completed.is_none());
            assert_eq!(calls.lock().0, if completed.is_some() { 1 } else { 2 });
            assert_eq!(engine.reg_read(ArmRegister::R0), 43);
            let mut value = [0; 4];
            engine.mem_read(0x20000, 4, &mut value).unwrap();
            assert_eq!(u32::from_le_bytes(value), 42);
            assert_eq!(calls.lock().1, completed.is_some());
            assert!(matches!(result.stop_reason, EngineStopReason::End));
        }
    }

    #[test]
    fn preparation_waits_without_running_image_code() {
        let responses = Arc::new(Mutex::new(Responses::default()));
        let mut core = crate::ArmCore::new(wie_backend::Options {
            enable_gdbserver: false,
            aot: Some(Box::new(DeferredExecutor(responses.clone()))),
            profile: None,
        })
        .unwrap();
        Allocator::init(&mut core).unwrap();
        let _thread = core.run_in_thread(|| async { Ok(()) }).unwrap();
        let _thread_context = core.enter_thread_context(1);
        core.load(&[0x01, 0x30, 0x70, 0x47], 0x1000, 0x1000).unwrap();
        let controller = core.clone();
        let mut execution: core::pin::Pin<Box<dyn Future<Output = Result<u32>> + Send>> = Box::pin(async move {
            core.prepare_execution().await?;
            core.run_function(0x1001, &[]).await
        });
        let waker = futures::task::noop_waker();
        let mut context = core::task::Context::from_waker(&waker);
        assert!(execution.as_mut().poll(&mut context).is_pending());
        assert!(controller.is_preparing());
        assert_eq!(controller.inner.try_lock().unwrap().engine.reg_read(ArmRegister::R0), 0);
        assert!(
            responses
                .lock()
                .ready
                .take()
                .unwrap()
                .send(Ok(CompiledArtifact { regions: Vec::new() }))
                .is_ok()
        );
        assert!(controller.is_preparing());
        assert!(matches!(execution.as_mut().poll(&mut context), Poll::Ready(Ok(1))));
        assert!(!controller.is_preparing());
    }

    #[test]
    fn different_cpu_modes_and_jazelle_do_not_enter_system_translations() {
        for cpsr in [0x3f, 0x30, 0x33, 0x0100_003f] {
            let calls = Arc::new(Mutex::new((0, false)));
            let mut engine = Arm32CpuEngine::new();
            engine.mem_map(0x1000, 4, MemoryPermission::ReadWriteExecute);
            engine.mem_write(0x1000, &[0x01, 0x30, 0xc0, 0x46]).unwrap();
            let mut aot = Aot::new(Box::new(TestExecutor {
                calls: calls.clone(),
                completed: None,
            }));
            aot.record_image(0x1000, 4);
            let preparation = aot.begin(&engine.mem).unwrap().unwrap();
            aot.finish(futures::executor::block_on(preparation));
            engine.aot = Some(aot);
            engine.reg_write(ArmRegister::Cpsr, cpsr);
            engine.reg_write(ArmRegister::PC, 0x1001);
            assert_eq!(engine.run(0x1002, 1).unwrap().budget_consumed, 1);
            assert_eq!(engine.reg_read(ArmRegister::R0), 1);
            assert_eq!(calls.lock().0, u32::from(cpsr == 0x3f));
        }
    }

    #[test]
    fn word_range_admission_checks_mapping_without_reading() {
        let mut memory = EmulatedMemory::new();
        memory.map(0x10000, PAGE_SIZE);
        memory.pages[0xffff] = MemoryPage {
            bytes: Some(Box::new([0; PAGE_SIZE])),
        };
        memory.write_range(0x10000, &42u32.to_le_bytes()).unwrap();
        let mut access = MemoryAccess {
            memory: &mut memory,
            resolve: &HashMap::new(),
        };
        for (address, words, admitted) in [
            (0x10000, 16, true),
            (0x1ffc0, 16, true),
            (0x1fffc, 1, true),
            (0x1fffc, 2, false),
            (0x20000, 1, false),
            (0x10001, 1, false),
            (0x10002, 1, false),
            (0x10003, 1, false),
            (0xffff_fffc, 1, true),
            (0xffff_fffc, 2, false),
        ] {
            assert_eq!(access.word_range(address, words).is_some(), admitted, "{address:#x}, words={words}");
        }
        assert_eq!(access.memory.as_arm32cpu_memory().r32(0x10000), 42);
        access.memory.map(0x20000, PAGE_SIZE);
        access.memory.map(0, PAGE_SIZE);
        assert!(access.word_range(0xffff_fffd, 1).is_none());
        for (address, words, first_len, second_len) in [
            (0x10000, 1, 4, 0),
            (0x1ffc0, 16, 64, 0),
            (0x1fffc, 2, 4, 4),
            (0x1fffc, 16, 4, 60),
            (0xffff_ffc0, 16, 64, 0),
            (0xffff_fffc, 2, 4, 4),
            (0xffff_fffc, 16, 4, 60),
        ] {
            let (first, second) = access.word_range(address, words).unwrap();
            assert_eq!((first.len(), second.len()), (first_len, second_len));
            first.fill(0x11);
            second.fill(0x22);
            for offset in (0..words * 4).step_by(4) {
                let expected = if offset < first_len as u32 { 0x1111_1111 } else { 0x2222_2222 };
                assert_eq!(access.memory.as_arm32cpu_memory().r32(address.wrapping_add(offset)), expected);
            }
        }
    }

    #[test]
    fn coprocessor_cache_maintenance_targets_regions_in_the_active_register_bank() {
        for (opcode, mode, cpsr, register, operand, invalidated) in [
            (0xee070f15u32, Mode::System, 0x1f, 0, 0, true),
            (0x0e070f15, Mode::System, 0x1f, 0, 0, true),
            (0xee070f17, Mode::System, 0x1f, 0, 0, true),
            (0xee070f55, Mode::System, 0x1f, 0, 0, true),
            (0xee070f35, Mode::System, 0x1f, 0, 0x20020, true),
            (0xee070f35, Mode::System, 0x1f, 0, 0x20040, false),
            (0xee070f35, Mode::Supervisor, 0x13, 13, 0x20020, true),
            (0xee070f35, Mode::Fiq, 0x11, 8, 0x20020, true),
            (0xee070e15, Mode::System, 0x1f, 0, 0, false),
            (0xee270f15, Mode::System, 0x1f, 0, 0, false),
            (0xee170f15, Mode::System, 0x1f, 0, 0, false),
            (0xee070f16, Mode::System, 0x1f, 0, 0, false),
            (0xee070f95, Mode::System, 0x1f, 0, 0, false),
        ] {
            let responses = Arc::new(Mutex::new(Responses::default()));
            let mut engine = Arm32CpuEngine::with_backend(Some(Box::new(DeferredExecutor(responses.clone()))));
            engine.mem_map(0x1000, 4, MemoryPermission::ReadWriteExecute);
            engine.mem_map(0x20000, 0x10000, MemoryPermission::ReadWriteExecute);
            engine.mem_write(0x1000, &(opcode | u32::from(register) << 12).to_le_bytes()).unwrap();
            // A four-byte Thumb BL crosses the invalidated line at 0x20020.
            engine.mem_write(0x2001e, &[0, 0xf0, 0, 0xf8, 0x70, 0x47]).unwrap();
            engine.record_image(0x2001e, 6);
            let preparation = engine.begin_preparation().unwrap().unwrap();
            let compiled = artifact(&responses.lock().requests[0], 0);
            assert!(responses.lock().ready.take().unwrap().send(Ok(compiled)).is_ok());
            engine.finish_preparation(futures::executor::block_on(preparation));
            engine.reg_write(ArmRegister::Cpsr, cpsr);
            engine.reg_write(ArmRegister::PC, 0x1000);
            engine.cpu.reg_set(Mode::User, register, 0x30000);
            engine.cpu.reg_set(mode, register, operand);
            let result = engine.run(0x1004, 1).unwrap();
            assert_eq!(result.budget_consumed, 1);
            assert!(matches!(result.stop_reason, EngineStopReason::End));
            assert_eq!(
                engine.aot.as_ref().unwrap().entries.is_empty(),
                invalidated,
                "opcode={opcode:#x}, mode={mode:?}"
            );
            assert_eq!(engine.reg_read(ArmRegister::Cpsr), cpsr);
        }
    }

    #[test]
    fn run_reports_consumed_budget_at_yield_and_return_boundaries() {
        let mut engine = Arm32CpuEngine::new();
        engine.mem_map(0x1000, 0x1000, MemoryPermission::ReadWriteExecute);
        engine.mem_write(0x1000, &[0xc0, 0x46, 0xc0, 0x46, 0x70, 0x47]).unwrap(); // nop; nop; bx lr
        engine.reg_write(ArmRegister::Cpsr, 0x3f);
        engine.reg_write(ArmRegister::PC, 0x1001);
        engine.reg_write(ArmRegister::LR, 0x2000);

        for (budget, expected_count, at_end) in [(0, 0, false), (2, 2, false), (10, 1, true), (10, 0, true)] {
            let result = engine.run(0x2000, budget).unwrap();
            assert_eq!(result.budget_consumed, expected_count);
            assert!(matches!(
                (result.stop_reason, at_end),
                (EngineStopReason::End, true) | (EngineStopReason::Yield, false)
            ));
        }
    }

    // A Thumb routine shaped like the titles' inner loops: shifts, immediates, flags, a taken and an
    // untaken branch, 0.23 data accesses an instruction, a call every 3.5k instructions. It never ends.
    fn inner_loop_routine() -> Arm32CpuEngine {
        #[rustfmt::skip]
        const CODE: [u16; 30] = [
            0x480c, 0x490d, 0x22c8, 0xf000, 0xf801, 0xe7f9, // ldr r0,=src; ldr r1,=dst; mov r2,#200; bl f; b .-10
            0xb5f0,                                         // f: push {r4-r7,lr}
            0x8804, 0x00e5, 0x0966, 0x19ad, 0x26ff, 0x4035, //    ldrh r4,[r0]; lsl r5,r4,#3; lsr r6,r4,#5; add r5,r5,r6; mov r6,#255; and r5,r6
            0x2d80, 0xd300, 0x195b,                         //    cmp r5,#128; bcc +0; add r3,r3,r5
            0x9e00, 0x4073, 0x600b, 0x7847, 0x19db,         //    ldr r6,[sp]; eor r3,r6; str r3,[r1]; ldrb r7,[r0,#1]; add r3,r3,r7
            0x3002, 0x3104, 0x3a01, 0xd1ed, 0xbdf0,         //    add r0,#2; add r1,#4; sub r2,#1; bne f+2; pop {r4-r7,pc}
            0x0000, 0x0002, 0x0000, 0x0003,                 // src = 0x20000, dst = 0x30000
        ];
        let mut engine = Arm32CpuEngine::new();
        for address in [0x1000, 0x20000, 0x30000, 0x40000] {
            engine.mem_map(address, 0x1000, MemoryPermission::ReadWriteExecute);
        }
        engine
            .mem_write(0x1000, &CODE.iter().flat_map(|word| word.to_le_bytes()).collect::<vec::Vec<u8>>())
            .unwrap();
        engine
            .mem_write(0x20000, &(0..400u32).map(|i| (i * 37) as u8).collect::<vec::Vec<u8>>())
            .unwrap();
        engine.reg_write(ArmRegister::Cpsr, 0x3f);
        engine.reg_write(ArmRegister::PC, 0x1001);
        engine.reg_write(ArmRegister::SP, 0x41000);
        engine
    }

    // What the routine holds after 100,000 instructions — the values the interpreter gave before
    // `step` was folded into the loop and the bank-free registers left the bank table
    // (docs/report/0634). Neither change may move a register or a stored word.
    #[test]
    fn the_inner_loop_routine_computes_what_it_did_before() {
        use ArmRegister::*;
        let mut engine = inner_loop_routine();
        for _ in 0..10 {
            assert_eq!(engine.run(0, 10_000).unwrap().budget_consumed, 10_000);
        }
        let registers = [R0, R1, R2, R3, R4, R5, R6, R7, SP, LR, PC, Cpsr].map(|register| engine.reg_read(register));
        let mut stored = [0; 800];
        engine.mem_read(0x30000, 800, &mut stored).unwrap();
        let stored = stored
            .chunks(4)
            .fold(0u32, |sum, word| sum.rotate_left(5) ^ u32::from_le_bytes(word.try_into().unwrap()));
        assert_eq!(
            registers,
            [0x200ce, 0x30198, 0x62, 0x13356d, 0xa17c, 0xeb, 0, 0xa1, 0x40fec, 0x100b, 0x102c, 0x3f]
        );
        assert_eq!(stored, 0x78cd_ae17, "the 200 words it stored, folded");
    }

    // A ruler, not a check: what one guest instruction costs the loop with no backend, on the routine
    // above. The best of 100 rounds of 17 ms: on a busy host only a round nothing interrupted reads true.
    //   cargo test --release -p wie-core-arm --lib interpreter_cost_per_instruction -- --ignored --nocapture
    #[test]
    #[ignore = "prints ns per guest instruction; asserts nothing about it"]
    fn interpreter_cost_per_instruction() {
        const SLICE: u32 = 10_000; // `INSTRUCTIONS_PER_YIELD`
        let mut engine = inner_loop_routine();
        let best = (0..100)
            .map(|_| {
                let start = Instant::now();
                for _ in 0..200 {
                    assert_eq!(engine.run(0, SLICE).unwrap().budget_consumed, SLICE);
                }
                start.elapsed().as_secs_f64() * 1e9 / (200.0 * SLICE as f64)
            })
            .fold(f64::MAX, f64::min);
        std::println!("interpreter: {best:.2} ns per guest instruction");
    }

    // `run` has two instruction loops: `run_interpreter` when no backend is attached, and upstream's
    // loop when one is. A backend that has compiled nothing interprets every instruction through the
    // second, so the two must agree on every way a run stops.
    #[test]
    fn the_loop_without_a_backend_stops_where_the_loop_with_one_does() {
        const REGISTERS: [ArmRegister; 17] = {
            use ArmRegister::*;
            [R0, R1, R2, R3, R4, R5, R6, R7, R8, SB, SL, FP, IP, SP, LR, PC, Cpsr]
        };
        // (thumb code at 0x1000, r0, end, budgets of the successive runs) -> the way the last run stops
        let cases: [(&[u8], u32, u32, &[u32], &str); 18] = [
            (&[0xc0, 0x46, 0xc0, 0x46, 0x70, 0x47], 0, 0x2000, &[0, 2], "yield after 2"), // nop; nop; bx lr
            (&[0xc0, 0x46, 0xc0, 0x46, 0x70, 0x47], 0, 0x2000, &[2, 10], "end after 1"),
            (&[0xc0, 0x46, 0xc0, 0x46, 0x70, 0x47], 0, 0x2000, &[3], "end after 3"), // at the end with the budget spent: the end wins
            (&[0xc0, 0x46, 0x2a, 0xdf], 0, 0x2000, &[10], "svc 42 lr=0x1004 spsr=0x3f after 2"), // nop; svc 42
            (&[0xc0, 0x46, 0x2a, 0xdf], 0, 0x08, &[10], "svc 42 lr=0x1004 spsr=0x3f after 2"), // the end on the svc vector, in the null page: the svc wins
            (
                &[0xc0, 0x46, 0x00, 0xe8],
                0,
                0x2000,
                &[10],
                "Fatal error: Undefined instruction at pc=0x1002 (thumb) insn=0xe800 lr=0x2000",
            ),
            (&[0xc0, 0x46, 0x00, 0x47], 0, 0x2000, &[10], "Invalid memory access; address: 0"), // nop; bx r0 → pc 0
            (
                &[0xc0, 0x46, 0x00, 0x68],
                0x5000_0000,
                0x2000,
                &[10],
                "Invalid memory access; address: 1342177280",
            ), // nop; ldr r0, [r0]
            // The first loop runs Thumb in runs (`Cpu::run_thumb`); these stop inside one, or leave it.
            (&[0xc0, 0x46, 0xc0, 0x46, 0x70, 0x47], 0, 0x2000, &[1, 1, 1], "end after 1"), // a run of one, three times
            (&[0xc0, 0x46, 0xc0, 0x46, 0x70, 0x47], 0, 0x1004, &[10], "end after 2"),      // the end in the middle of a run
            (
                &[0xc0, 0x46, 0x00, 0x60, 0xc0, 0x46],
                0x5000_0000,
                0x2000,
                &[10],
                "Invalid memory access; address: 1342177280",
            ), // nop; str r0, [r0]; nop — the store fails and the nop behind it does not run
            (
                &[0xc0, 0x46, 0x00, 0x47],
                0x5000_0001,
                0x2000,
                &[10],
                "Invalid memory access; address: 1342177280",
            ), // nop; bx r0 → Thumb code on a page that is not there
            (
                &[0xc0, 0x46, 0x00, 0x47, 0xc0, 0x46, 0xc0, 0x46, 0x1e, 0xff, 0x2f, 0xe1],
                0x1008,
                0x2000,
                &[10],
                "end after 3",
            ), // nop; bx r0 → ARM state at 0x1008: bx lr
            (&[0xf8, 0x46, 0xc0, 0x46, 0xc0, 0x46, 0x70, 0x47], 0, 0x2000, &[2], "yield after 2"), // mov r8, pc (step); nop; nop; bx lr
            // A run keeps the flags out of cpsr until it ends (`Cpu::run_thumb`): `cmp r0, r0` sets Z and C,
            // and each way out behind it leaves them where the other loop does — cpsr below, or the svc's spsr.
            (&[0x80, 0x42, 0x2a, 0xdf], 0, 0x2000, &[10], "svc 42 lr=0x1004 spsr=0x6000003f after 2"),
            (&[0x80, 0x42, 0xc0, 0x46, 0x70, 0x47], 0, 0x2000, &[1], "yield after 1"),
            (
                &[0x80, 0x42, 0x00, 0x60],
                0x5000_0000,
                0x2000,
                &[10],
                "Invalid memory access; address: 1342177280",
            ), // cmp r0, r0; str r0, [r0]
            (
                &[0x80, 0x42, 0x00, 0x47, 0xc0, 0x46, 0xc0, 0x46, 0x1e, 0xff, 0x2f, 0xe1],
                0x1008,
                0x2000,
                &[10],
                "end after 3",
            ), // cmp r0, r0; bx r0 → ARM state at 0x1008: bx lr
        ];
        for (code, r0, end, budgets, expected) in cases {
            let outcomes = [None, Some(Box::new(DeferredExecutor(Default::default())) as Box<dyn CompiledExecutor>)].map(|backend| {
                let with_backend = backend.is_some();
                let mut engine = Arm32CpuEngine::with_backend(backend);
                assert_eq!(engine.aot.is_some(), with_backend);
                engine.mem_map(0x1000, 0x1000, MemoryPermission::ReadWriteExecute);
                engine.mem_write(0x1000, code).unwrap();
                engine.reg_write(ArmRegister::Cpsr, 0x3f);
                engine.reg_write(ArmRegister::PC, 0x1001);
                engine.reg_write(ArmRegister::LR, 0x2000);
                engine.reg_write(ArmRegister::R0, r0);
                let mut stop = String::new();
                for &budget in budgets {
                    stop = match engine.run(end, budget) {
                        Ok(EngineRunResult {
                            stop_reason,
                            budget_consumed,
                        }) => match stop_reason {
                            EngineStopReason::End => alloc::format!("end after {budget_consumed}"),
                            EngineStopReason::Yield => alloc::format!("yield after {budget_consumed}"),
                            EngineStopReason::Svc { category, lr, spsr } => {
                                alloc::format!("svc {category} lr={lr:#x} spsr={spsr:#x} after {budget_consumed}")
                            }
                        },
                        Err(error) => alloc::format!("{error}"),
                    };
                }
                assert_eq!(
                    engine.aot.is_some(),
                    with_backend,
                    "the backend stayed attached: the second loop is the one that ran"
                );
                (stop, REGISTERS.map(|register| engine.reg_read(register)))
            });
            assert_eq!(outcomes[0].0, expected);
            assert_eq!(outcomes[0], outcomes[1], "{expected}");
        }

        // The cases walk the stops the loops have today; a stop added to one loop walks none of them.
        // So the stops of each loop are counted in the source: the lines that leave it.
        let stops = |function: &str| {
            include_str!("arm32_cpu.rs")
                .lines()
                .skip_while(|line| !line.contains(function))
                .skip_while(|line| !line.contains("let stop_reason = loop {"))
                .take_while(|line| *line != "        };")
                .filter(|line| !line.trim_start().starts_with("//") && ["break ", "return ", "?"].iter().any(|exit| line.contains(exit)))
                .count()
        };
        assert_eq!(
            (stops("fn run_interpreter("), stops("fn run(&mut self, end: u32, count: u32)")),
            (6, 7),
            "a loop gained or lost a stop. Upstream's has one the other cannot reach (a fault in compiled code); \
             any other goes into both loops and into the cases above, and then into these two numbers"
        );
    }

    // The run loop reads its code from the page it borrowed (`ThumbMemory::code`) and keeps no copy
    // of it: an instruction that a store rewrote — the next one, in the page being run — runs as
    // stored. The borrow ends at every store, which the compiler holds; this holds what follows.
    #[test]
    fn a_store_into_the_page_being_run_is_the_code_that_runs() {
        let mut engine = Arm32CpuEngine::new();
        engine.mem_map(0x1000, 0x1000, MemoryPermission::ReadWriteExecute);
        // strh r0, [r1]; mov r2, #3; bx lr — r1 points at the second instruction, r0 is `mov r2, #7`
        engine.mem_write(0x1000, &[0x08, 0x80, 0x03, 0x22, 0x70, 0x47]).unwrap();
        engine.reg_write(ArmRegister::Cpsr, 0x3f);
        engine.reg_write(ArmRegister::PC, 0x1001);
        engine.reg_write(ArmRegister::LR, 0x2001);
        engine.reg_write(ArmRegister::R0, 0x2207);
        engine.reg_write(ArmRegister::R1, 0x1002);
        let result = engine.run(0x2000, 10).unwrap();
        assert!(matches!(result.stop_reason, EngineStopReason::End) && result.budget_consumed == 3);
        assert_eq!(engine.reg_read(ArmRegister::R2), 7);
    }

    #[test]
    fn undefined_instruction_names_the_faulting_pc_and_lr() {
        let mut engine = Arm32CpuEngine::new();
        engine.mem_map(0x1000, 0x1000, MemoryPermission::ReadWriteExecute);
        engine.mem_write(0x1000, &[0xc0, 0x46, 0x00, 0xe8]).unwrap(); // nop; lone BLX suffix (undefined on ARMv4T)
        engine.reg_write(ArmRegister::Cpsr, 0x10);
        engine.reg_write(ArmRegister::PC, 0x1001);
        engine.reg_write(ArmRegister::LR, 0x2345);

        let error = engine.run(0x2000, 10).err().unwrap();
        assert_eq!(
            alloc::format!("{error}"),
            "Fatal error: Undefined instruction at pc=0x1002 (thumb) insn=0xe800 lr=0x2345"
        );
    }

    // The first dropped null write ends the run behind it (`get_page`), and the warning names the store
    // from there — in both loops (`the_loop_without_a_backend_stops_where_the_loop_with_one_does`).
    // This test alone clears the flag, so each store below is the process's first unless another test's
    // write slips in between; what it holds is true either way: the store is named, and the run goes
    // on as if nothing was noted.
    #[test]
    fn a_run_that_stops_behind_a_null_store_names_it_and_goes_on() {
        for backend in [None, Some(Box::new(DeferredExecutor(Default::default())) as Box<dyn CompiledExecutor>)] {
            let mut engine = Arm32CpuEngine::with_backend(backend);
            engine.mem_map(0x30000, 0x1000, MemoryPermission::ReadWriteExecute);
            // thumb: nop; str r0, [r0]; nop; nop / arm, at 0x30008: str r0, [r0]; mov r3, r3
            let code = [
                0xc0, 0x46, 0x00, 0x60, 0xc0, 0x46, 0xc0, 0x46, 0x00, 0x00, 0x80, 0xe5, 0x03, 0x30, 0xa0, 0xe1,
            ];
            engine.mem_write(0x30000, &code).unwrap();
            for (pc, budget, store) in [(0x30001, 2, 0x30002), (0x30008, 1, 0x30008)] {
                NULL_WRITE_SEEN.store(false, Ordering::Relaxed);
                engine.reg_write(ArmRegister::Cpsr, 0x10);
                engine.reg_write(ArmRegister::PC, pc);
                engine.reg_write(ArmRegister::R0, 0);
                assert_eq!(engine.run(0x8000, budget).unwrap().budget_consumed, budget);
                assert_eq!(engine.stopped_after(), store);
                assert_eq!(engine.run(0x8000, 1).unwrap().budget_consumed, 1, "the instruction behind the store runs");
            }
            assert!(engine.mem.pages[0].bytes.is_none());
        }

        // Once per process: whichever write was the first, it is behind the first one here, and no
        // other test clears the flag.
        let mut memory = EmulatedMemory::new();
        let mut access = memory.as_arm32cpu_memory();
        access.w8(0x3c, 1);
        access.memory_error.set(None);
        access.w8(0x3c, 1);
        assert_eq!(access.memory_error.get(), None, "a null write after the process's first ends no run");
    }

    #[test]
    fn page_table_is_heap_allocated() {
        // upstream's page directory is a `Box<[MemoryPage; 0x10000]>`: one pointer, not 512KB inline.
        // Beside it, the reserved range (two page indices).
        assert_eq!(size_of::<EmulatedMemory>(), 3 * size_of::<usize>());
    }

    #[test]
    fn test_memory_basic() {
        let mut memory = EmulatedMemory::new();

        memory.map(0x10000, 0x1000);
        memory.map(0x11000, 0x1000);
        memory.map(0x20000, 0x10000);

        memory.write_range(0x10000, &[123; 0x1000]).unwrap();

        let mut buf = [0; 0x1000];
        memory.read_range(0x10000, 0x1000, &mut buf).unwrap();
        assert_eq!(buf, [123; 0x1000]);

        memory.write_range(0x10900, &[100; 0x1000]).unwrap();

        memory.read_range(0x10900, 0x1000, &mut buf).unwrap();
        assert_eq!(buf, [100; 0x1000]);

        let mut arm32cpu_memory = memory.as_arm32cpu_memory();

        let r8 = arm32cpu_memory.r8(0x10000);
        assert_eq!(r8, 123);

        let r16 = arm32cpu_memory.r16(0x10000);
        assert_eq!(r16, 123 | (123 << 8));

        let r32 = arm32cpu_memory.r32(0x10000);
        assert_eq!(r32, 123 | (123 << 8) | (123 << 16) | (123 << 24));

        arm32cpu_memory.w8(0x10000, 12);
        let r8 = arm32cpu_memory.r8(0x10000);
        assert_eq!(r8, 12);

        arm32cpu_memory.w16(0x10000, 0x1234);
        let r16 = arm32cpu_memory.r16(0x10000);
        assert_eq!(r16, 0x1234);

        arm32cpu_memory.w32(0x10000, 0x12345678);
        let r32 = arm32cpu_memory.r32(0x10000);
        assert_eq!(r32, 0x12345678);
    }

    #[test]
    fn test_memory_unmapped_read() {
        let mut memory = EmulatedMemory::new();

        memory.map(0x10000, 0x10000);

        let mut buf = [0; 0x1000];
        assert!(memory.read_range(0x1f500, 0x1000, &mut buf).is_err());

        let mut access = memory.as_arm32cpu_memory();
        assert_eq!(access.r32(0x20000), 0);
        assert_eq!(access.memory_error.get(), Some(0x20000));
    }

    #[test]
    fn guest_reads_through_null_are_zero_and_writes_there_are_dropped_but_higher_accesses_still_fault() {
        let mut memory = EmulatedMemory::new();
        let mut access = memory.as_arm32cpu_memory();

        assert_eq!((access.r8(0), access.r16(0x10), access.r32(0xffc)), (0, 0, 0));
        assert_eq!(access.memory_error.get(), None);

        assert_eq!(access.r32(0x1000), 0);
        assert_eq!(access.memory_error.get(), Some(0x1000));

        // c36cbe78011f stores a byte at null + 0x3c (docs/report/0767): dropped, and the page reads 0 after it.
        access.memory_error.set(None);
        access.w8(0x3c, 0x10);
        access.w16(0x10, 1);
        access.w32(0xffc, 1);
        assert_eq!(access.fault(), None);
        assert_eq!((access.r8(0x3c), access.r16(0x10), access.r32(0xffc)), (0, 0, 0));

        access.w8(0x1000, 1);
        assert_eq!(access.memory_error.get(), Some(0x1000));

        assert!(memory.pages[0].bytes.is_none(), "a dropped write backs nothing");
        let mut buf = [0; 4];
        assert!(memory.read_range(0, 4, &mut buf).is_err(), "host-side reads keep faulting");
        assert!(memory.write_range(0, &buf).is_err(), "and host-side writes");
    }

    #[test]
    fn test_memory_unmapped_write() {
        let mut memory = EmulatedMemory::new();

        memory.map(0x10000, 0x10000);

        assert!(memory.write_range(0x1f500, &[12; 0x1000]).is_err());

        let mut access = memory.as_arm32cpu_memory();
        access.w32(0x20000, 12);
        assert_eq!(access.memory_error.get(), Some(0x20000));
    }

    struct Engines {
        interpreted: Arm32CpuEngine,
        native: Arm32CpuEngine,
        executed: Arc<AtomicBool>,
    }

    impl Engines {
        fn new(bytes: &[u8]) -> Self {
            Self::at(0x1000, bytes)
        }

        fn at(address: u32, bytes: &[u8]) -> Self {
            let executor = TestNativeExecutor::new();
            let executed = executor.executed.clone();
            let mut engines = Self {
                interpreted: Arm32CpuEngine::new(),
                native: Arm32CpuEngine::with_backend(Some(Box::new(executor))),
                executed,
            };
            for engine in [&mut engines.interpreted, &mut engines.native] {
                engine.mem_map(address, bytes.len(), MemoryPermission::ReadWriteExecute);
                engine.mem_write(address, bytes).unwrap();
                engine.mem_map(0x20000, 0x20000, MemoryPermission::ReadWrite);
            }
            engines.native.record_image(address, bytes.len());
            let preparation = engines.native.begin_preparation().unwrap().unwrap();
            let artifact = futures::executor::block_on(preparation).unwrap();
            engines.native.finish_preparation(Ok(artifact));
            engines
        }

        fn reset(&mut self, pc: u32, cpsr: u32, registers: &[(ArmRegister, u32)]) {
            for engine in [&mut self.interpreted, &mut self.native] {
                for index in 0..15 {
                    engine.cpu.reg_set(arm32_cpu::Mode::User, index, 0);
                }
                engine.reg_write(ArmRegister::Cpsr, cpsr);
                engine.reg_write(ArmRegister::PC, pc);
                engine.reg_write(ArmRegister::LR, 0x8000);
                for &(register, value) in registers {
                    engine.reg_write(register, value);
                }
            }
            self.executed.store(false, Ordering::Relaxed);
        }

        fn compare_run(&mut self, end: u32) -> bool {
            let pc = self.native.reg_read(ArmRegister::PC);
            let result = self.compare_slice(end, u32::MAX);
            // fork: upstream asserts this in the comparison, of every run. A budget shorter than the run of
            // instructions it starts on is the interpreter's whole (docs/report/0612), so `compare_slice`
            // leaves it to its callers.
            if result.as_ref().is_some_and(|result| result.budget_consumed > 0) {
                assert!(self.executed.load(Ordering::Relaxed), "native code must execute at {pc:#x}");
            }
            result.is_some()
        }

        // fork: upstream's `compare_run` with a budget, and with the count the two engines report held equal —
        // compiled code runs as many instructions of a budget as the interpreter does.
        fn compare_slice(&mut self, end: u32, count: u32) -> Option<EngineRunResult> {
            let pc = self.native.reg_read(ArmRegister::PC);
            let expected = self.interpreted.run(end, count);
            let actual = self.native.run(end, count);
            match (actual, expected) {
                (Ok(actual), Ok(expected)) => {
                    assert_eq!(
                        actual.budget_consumed, expected.budget_consumed,
                        "instructions run, pc={pc:#x}, end={end:#x}"
                    );
                    for index in 0..=16 {
                        assert_eq!(
                            self.native.cpu.reg_get(arm32_cpu::Mode::User, index),
                            self.interpreted.cpu.reg_get(arm32_cpu::Mode::User, index),
                            "register {index}, pc={pc:#x}, end={end:#x}"
                        );
                    }
                    match (&actual.stop_reason, expected.stop_reason) {
                        (EngineStopReason::End, EngineStopReason::End) | (EngineStopReason::Yield, EngineStopReason::Yield) => {}
                        (
                            EngineStopReason::Svc { category, lr, spsr },
                            EngineStopReason::Svc {
                                category: ec,
                                lr: el,
                                spsr: es,
                            },
                        ) => {
                            assert_eq!((*category, *lr, *spsr), (ec, el, es));
                        }
                        _ => panic!("different stop reasons"),
                    }
                    Some(actual)
                }
                (Err(WieError::InvalidMemoryAccess(_)), Err(WieError::InvalidMemoryAccess(_))) => None,
                (Err(actual), Err(expected)) => {
                    assert_eq!(alloc::format!("{actual:?}"), alloc::format!("{expected:?}"));
                    None
                }
                _ => panic!("different execution outcomes"),
            }
        }

        fn compare_memory(&self) {
            for page in [0, 2, 3, 0xffff] {
                assert!(
                    self.native.mem.pages[page].bytes == self.interpreted.mem.pages[page].bytes,
                    "memory page {page:#x}"
                );
            }
        }
    }

    // 2b1ed0c8d061 reads through a null pointer and goes on (docs/report/0391). Compiled code faulted
    // there instead: `Invalid memory access; address: 0` (docs/report/0607 §6).
    #[test]
    fn compiled_code_reads_through_null_like_the_interpreter() {
        // mov r3, r3; ldr r0, [r0]; bx lr / mov r3, r3; ldmia r0, {r1, r2}; bx lr / mov r3, r3; str r0, [r0]; bx lr
        // The mov is what shows the access was reached in native code: a run that faults on its first
        // instruction hands back the frame it was given.
        let code = [
            0xe1a0_3003_u32,
            0xe590_0000,
            0xe12f_ff1e,
            0xe1a0_3003,
            0xe890_0006,
            0xe12f_ff1e,
            0xe1a0_3003,
            0xe580_0000,
            0xe12f_ff1e,
        ];
        // Not at 0x1000: a host page is 64 KB, so code there maps the null page and every read hits memory.
        let mut engines = Engines::at(0x30000, &code.into_iter().flat_map(u32::to_le_bytes).collect::<Vec<_>>());
        assert!(engines.native.mem.pages[0].bytes.is_none());
        for (pc, r0, expected) in [
            (0x30000, 0, "Ok(0)"),
            (0x30000, 0xffc, "Ok(0)"),
            (0x3000c, 0, "Ok(0)"),
            (0x3000c, 0xffc, "Err(InvalidMemoryAccess(4096))"), // the second word is past the limit
            (0x30000, 0x1000, "Err(InvalidMemoryAccess(4096))"),
            (0x30018, 0, "Ok(0)"), // a write there is dropped (docs/report/0767)
            (0x30018, 0x1000, "Err(InvalidMemoryAccess(4096))"),
        ] {
            let key = RegionKey {
                pc,
                thumb: false,
                cpu_mode: 0x1f,
            };
            assert!(engines.native.aot.as_ref().unwrap().entries.contains_key(&key), "{pc:#x} is compiled");
            engines.reset(pc, 0x1f, &[(ArmRegister::R0, r0), (ArmRegister::R1, 0x55), (ArmRegister::R2, 0x55)]);
            for (name, engine) in [("interpreter", &mut engines.interpreted), ("AOT", &mut engines.native)] {
                let registers = engine
                    .run(0x8000, u32::MAX)
                    .map(|_| [ArmRegister::R0, ArmRegister::R1, ArmRegister::R2].map(|register| engine.reg_read(register)));
                let outcome = registers.map(|[r0, r1, r2]| if pc == 0x3000c { r1 | r2 } else { r0 });
                assert_eq!(alloc::format!("{outcome:?}"), expected, "{name}, pc={pc:#x}, r0={r0:#x}");
            }
            // The return behind a null read is the interpreter's: it is past the head of its run.
            assert!(engines.executed.load(Ordering::Relaxed), "the access is reached in native code");
            assert!(engines.native.aot.is_some(), "the backend stays");
        }
    }

    #[test]
    fn native_memory_transfers_preserve_completed_prefix() {
        let mut opcodes = vec![
            0xe581_2000,
            0xe591_2000,
            0xe5c1_2000,
            0xe5d1_2000,
            0xe1c1_20b0,
            0xe1d1_20b0,
            0xe1d1_20d0,
            0xe1d1_20f0,
            0xe101_2093,
            0xe141_2093,
            0xe101_2092,
            0xe581_f000,
            0xe5a1_2004,
            0xe481_2004,
            0xe1c2_20d0,
            0x0591_2000,
        ];
        for load in [0, 1] {
            for increment in [0, 1] {
                for before in [0, 1] {
                    for write_back in [0, 1] {
                        opcodes.push(0xe801_003c | load << 20 | write_back << 21 | increment << 23 | before << 24);
                    }
                }
            }
            for pre_index in [0, 1] {
                for subtract in [0, 1] {
                    opcodes.push(0xe041_2094 | (if load == 1 { 2 } else { 3 }) << 5 | pre_index << 24 | (1 - subtract) << 23);
                    opcodes.push(0xe401_2004 | load << 20 | pre_index << 24 | (1 - subtract) << 23);
                }
            }
        }
        opcodes.extend([0xe8a1_0006, 0xe891_0006]);
        // str r6,[r7] precedes every operation so a memory fault must preserve earlier writes.
        let bytes: Vec<_> = opcodes
            .iter()
            .flat_map(|opcode| [0xe587_6000, *opcode, 0xe12f_ff1e])
            .flat_map(u32::to_le_bytes)
            .collect();
        let mut engines = Engines::new(&bytes);
        for (index, opcode) in opcodes.into_iter().enumerate() {
            let pc = 0x1000 + index as u32 * 12;
            assert!(
                engines.native.aot.as_ref().unwrap().entries.contains_key(&RegionKey {
                    pc: pc + 4,
                    thumb: false,
                    cpu_mode: 0x1f
                }),
                "{opcode:08x}"
            );
            for mapped_second in [false, true] {
                for address in [0x21000u32, 0x21004, 0x2fff8, 0x2fffc, 0x30000, 0x40000, 0xffff_fff8, 0xffff_fffc] {
                    if opcode & 0x0e10_00d0 == 0x0000_00d0 {
                        let offset = ((opcode >> 4) & 0xf0) | (opcode & 15);
                        let effective = if opcode & 0x0100_0000 == 0 {
                            address
                        } else if opcode & 0x0080_0000 != 0 {
                            address.wrapping_add(offset)
                        } else {
                            address.wrapping_sub(offset)
                        };
                        if effective & 7 != 0 {
                            continue;
                        }
                    }
                    for engine in [&mut engines.interpreted, &mut engines.native] {
                        engine.mem.pages[2].bytes.as_mut().unwrap().fill(0x55);
                        engine.mem.pages[3].bytes = mapped_second.then(|| Box::new([0x66; 0x10000]));
                        engine.mem.pages[0xffff].bytes = Some(Box::new([0x77; 0x10000]));
                    }
                    engines.reset(
                        pc,
                        0x9800_001f,
                        &[
                            (ArmRegister::R1, address),
                            (ArmRegister::R2, if opcode == 0xe1c2_20d0 { address } else { 0x89ab_cdef }),
                            (ArmRegister::R3, 0x7654_3210),
                            (ArmRegister::R4, 0x1122_3344),
                            (ArmRegister::R5, 0x5566_7788),
                            (ArmRegister::R6, 42),
                            (ArmRegister::R7, 0x23000),
                        ],
                    );
                    if engines.compare_run(0x8000) {
                        engines.compare_memory();
                    } else {
                        assert_eq!(engines.native.reg_read(ArmRegister::PC), pc + 4, "{opcode:08x}");
                        assert_eq!(&engines.native.mem.pages[2].bytes.as_ref().unwrap()[0x3000..0x3004], &42u32.to_le_bytes());
                    }
                }
            }
        }
    }

    #[test]
    fn native_branch_exchange_pc_loads_and_interpreter_handoffs_match() {
        let opcodes = [
            0xe1a0_f000u32, // mov pc,r0
            0xe12f_ff10,    // bx r0
            0xe12f_ff30,    // blx r0
            0xe591_f000,    // ldr pc,[r1]
            0xe491_f004,    // ldr pc,[r1],#4
            0xe8b1_8001,    // ldmia r1!,{r0,pc}
            0x0591_f000,    // ldreq pc,[r1]
        ];
        let bytes: Vec<_> = opcodes
            .into_iter()
            .flat_map(|opcode| [opcode, 0xe12f_ff1e])
            .flat_map(u32::to_le_bytes)
            .collect();
        let mut engines = Engines::new(&bytes);
        for index in 0..opcodes.len() {
            for target in [0x8000, 0x8001, 0x8002, 0x8003, 0xffc] {
                // ARMv5 declares unaligned ARM-state PC writes UNPREDICTABLE.
                if target & 3 == 2 || (index == 0 && target & 3 != 0) {
                    continue;
                }
                let pc = 0x1000 + index as u32 * 8;
                engines.reset(pc, 0x1f, &[(ArmRegister::R0, target), (ArmRegister::R1, 0x21000)]);
                for engine in [&mut engines.interpreted, &mut engines.native] {
                    engine.mem_write(0x21000, &target.to_le_bytes().repeat(2)).unwrap();
                }
                engines.compare_run(0x8000);
            }
        }
        // Thumb: str r0,[r1]; svc #4. The SVC remains interpreter-owned.
        let mut engines = Engines::new(&[0x08, 0x60, 0x04, 0xdf]);
        engines.reset(0x1001, 0x3f, &[(ArmRegister::R0, 42), (ArmRegister::R1, 0x21000)]);
        engines.compare_run(0x8000);
        engines.compare_memory();
    }

    #[test]
    fn native_code_changes_only_after_explicit_instruction_cache_invalidation() {
        let mut engines = Engines::new(&[1, 0x20, 0x70, 0x47, 0x08, 0x68, 0x70, 0x47]); // movs r0,#1; bx lr; ldr r0,[r1]; bx lr
        for opcode in [0xee07_0f35u32, 0xee07_0f15] {
            engines.native.mem_write(0x1000, &[1, 0x20]).unwrap();
            engines.reset(0x1001, 0x3f, &[]);
            // fork: upstream tells compiled from interpreted by the count, 0 against 2. Compiled code counts
            // here, so `executed` tells them apart and the count is 2 either way.
            assert_eq!(engines.native.run(0x8000, 2).unwrap().budget_consumed, 2);
            assert!(engines.executed.load(Ordering::Relaxed));
            assert_eq!(engines.native.reg_read(ArmRegister::R0), 1);

            engines.native.mem_write(0x1000, &[2, 0x20]).unwrap();
            engines.reset(0x1001, 0x3f, &[]);
            engines.native.run(0x8000, 2).unwrap();
            assert_eq!(engines.native.reg_read(ArmRegister::R0), 1);

            engines.native.mem_write(0x1800, &opcode.to_le_bytes()).unwrap();
            engines.reset(0x1800, 0x1f, &[(ArmRegister::R0, 0x1000)]);
            engines.native.run(0x1804, 1).unwrap();
            let key = RegionKey {
                pc: 0x1000,
                thumb: true,
                cpu_mode: 0x1f,
            };
            assert!(!engines.native.aot.as_ref().unwrap().entries.contains_key(&key));
            engines.reset(0x1001, 0x3f, &[]);
            assert_eq!(engines.native.run(0x8000, 2).unwrap().budget_consumed, 2);
            assert!(!engines.executed.load(Ordering::Relaxed)); // fork
            assert_eq!(engines.native.reg_read(ArmRegister::R0), 2);
            let deadline = Instant::now() + Duration::from_secs(10);
            while !engines.native.aot.as_ref().unwrap().entries.contains_key(&key) {
                assert!(Instant::now() < deadline, "native recompilation did not finish");
                engines.native.aot.as_mut().unwrap().poll_recompilations();
                thread::yield_now();
            }
            engines.reset(0x1001, 0x3f, &[]);
            assert_eq!(engines.native.run(0x8000, 2).unwrap().budget_consumed, 2);
            assert!(engines.executed.load(Ordering::Relaxed)); // fork
            assert_eq!(engines.native.reg_read(ArmRegister::R0), 2);

            // Install the original bytes again before testing the next CP15 operation.
            engines.native.mem_write(0x1000, &[1, 0x20]).unwrap();
            engines.native.aot.as_mut().unwrap().invalidate(0x1000..0x1020);
            engines.reset(0x1001, 0x3f, &[]);
            engines.native.run(0x8000, 2).unwrap();
            let deadline = Instant::now() + Duration::from_secs(10);
            while !engines.native.aot.as_ref().unwrap().entries.contains_key(&key) {
                assert!(Instant::now() < deadline, "native recompilation did not finish");
                engines.native.aot.as_mut().unwrap().poll_recompilations();
                thread::yield_now();
            }
        }
        // A fault in cached native code must not replay newly written guest bytes.
        engines.native.mem_write(0x1004, &[7, 0x20]).unwrap();
        engines.reset(0x1005, 0x3f, &[(ArmRegister::R1, 0x40000)]);
        assert!(matches!(engines.native.run(0x8000, 2), Err(WieError::InvalidMemoryAccess(0x40000))));
        assert_eq!(engines.native.reg_read(ArmRegister::PC), 0x1004);
        assert_eq!(engines.native.reg_read(ArmRegister::R0), 0);
    }

    #[test]
    fn native_arithmetic_conditions_and_shifts_match_interpreter() {
        let mut opcodes = Vec::new();
        for op in 0..16 {
            let rd = if (8..=11).contains(&op) { 0 } else { 2 };
            opcodes.push(0xe010_0001 | op << 21 | rd << 12);
            if !(8..=11).contains(&op) {
                opcodes.push(0xe000_0001 | op << 21 | rd << 12);
            }
        }
        for kind in 0..4 {
            for set_flags in [0, 1] {
                for immediate in [0, 1, 31] {
                    opcodes.push(0xe1a0_2001 | set_flags << 20 | kind << 5 | immediate << 7);
                }
                opcodes.push(0xe1a0_2311 | set_flags << 20 | kind << 5);
            }
        }
        for set_flags in [0, 1] {
            opcodes.extend([0xe3a0_2000, 0xe3a0_2102, 0xe3e0_2000, 0xe3e0_2102].map(|opcode| opcode | set_flags << 20));
        }
        opcodes.extend([0xe012_0190, 0xe032_4190, 0xe16f_2f11, 0xe10f_2000, 0xe128_f001]);
        for signed in [0, 1] {
            for accumulate in [0, 1] {
                opcodes.push(0xe093_2190 | signed << 22 | accumulate << 21);
            }
        }
        for condition in 0..14 {
            opcodes.push(condition << 28 | 0x0280_2001);
        }
        let chains: &[&[u32]] = &[
            // Full flag writes separated by stores and loads remain dead.
            &[0xe090_2001, 0xe587_2000, 0xe050_3001, 0xe597_5000, 0xe090_4001],
            // adds; movs r3,r0; mrs r4,cpsr; movs r5,r0,lsl #1: preserve C/V, then V.
            &[0xe090_2001, 0xe1b0_3000, 0xe10f_4000, 0xe1b0_5080],
            // cmp; movs r2,r0,lsl r1; adc; sbcs; movs r6,r0,rrx: live carry inputs.
            &[0xe150_0001, 0xe1b0_2110, 0xe0a0_4001, 0xe0d0_5001, 0xe1b0_6060],
            // movs r2,r0,lsl #1; subsvs r3,r0,r1; adc: a skipped write preserves NZC.
            &[0xe1b0_2080, 0x6050_3001, 0xe0a0_4001],
        ];
        let mut bytes: Vec<_> = opcodes
            .iter()
            .flat_map(|opcode| [*opcode, 0xe12f_ff1e])
            .flat_map(u32::to_le_bytes)
            .collect();
        let chain_pc = 0x1000 + bytes.len() as u32;
        bytes.extend(
            chains
                .iter()
                .flat_map(|chain| chain.iter().copied().chain([0xe12f_ff1e]))
                .flat_map(u32::to_le_bytes),
        );
        let mut engines = Engines::new(&bytes);
        for (index, opcode) in opcodes.into_iter().enumerate() {
            let pc = 0x1000 + index as u32 * 8;
            assert!(
                engines.native.aot.as_ref().unwrap().entries.contains_key(&RegionKey {
                    pc,
                    thumb: false,
                    cpu_mode: 0x1f
                }),
                "{opcode:08x}"
            );
            for left in [0, 1, 0x7fff_ffff, 0x8000_0000, 0xffff_ffff] {
                for right in [0, 1, 0x8000_0001, 0xffff_ffff] {
                    for flags in (0..16).map(|flags| flags << 28) {
                        for amount in [0, 1, 31, 32, 33, 255, 256] {
                            if opcode & 0x0fef_0f10 != 0x01a0_0310 && amount != 0 {
                                continue;
                            }
                            engines.reset(
                                pc,
                                flags | 0x0800_001f,
                                &[
                                    (ArmRegister::R0, left),
                                    (ArmRegister::R1, right),
                                    (ArmRegister::R2, 0x7654_3210),
                                    (ArmRegister::R3, amount),
                                    (ArmRegister::R4, 0xffff_ffff),
                                ],
                            );
                            engines.compare_run(0x8000);
                        }
                    }
                }
            }
        }
        let mut pc = chain_pc;
        for chain in chains {
            for start in 0..chain.len() {
                let entry = pc + start as u32 * 4;
                assert!(engines.native.aot.as_ref().unwrap().entries.contains_key(&RegionKey {
                    pc: entry,
                    thumb: false,
                    cpu_mode: 0x1f
                }));
                for left in [0, 1, 0x7fff_ffff, 0x8000_0000, u32::MAX] {
                    for right in [0, 1, 31, 32, 256, 0x8000_0001, u32::MAX] {
                        for flags in (0..16).map(|flags| flags << 28) {
                            engines.reset(
                                entry,
                                flags | 0x0800_001f,
                                &[(ArmRegister::R0, left), (ArmRegister::R1, right), (ArmRegister::R7, 0x21000)],
                            );
                            // fork: a chain is one run, and one entered past its head is the interpreter's
                            // to the end (docs/report/0612). Upstream ran every entry in native code.
                            if start == 0 {
                                engines.compare_run(0x8000);
                            } else {
                                engines.compare_slice(0x8000, u32::MAX);
                                assert!(!engines.executed.load(Ordering::Relaxed), "{entry:#x} is past the head of its run");
                            }
                        }
                    }
                }
            }
            pc += (chain.len() + 1) as u32 * 4;
        }
    }

    // fork: upstream's `native_loops_and_interior_entries_run_without_interpreter_budget`. Its loop ran to
    // the end on a budget of 1 and reported 0 run; ours stops after one instruction (docs/report/0609).
    // An interior entry is the interpreter's up to the next head (0612) — every one here reaches the loop's.
    #[test]
    fn native_loops_and_interior_entries_count_against_the_budget() {
        // subs r0,#1; bne 0x1000; bx lr
        let bytes: Vec<_> = [0x3801u16, 0xd1fd, 0x4770].into_iter().flat_map(u16::to_le_bytes).collect();
        let mut engines = Engines::new(&bytes);
        for pc in [0x1000, 0x1002, 0x1004] {
            for end in [pc, 0x8000] {
                engines.reset(pc | 1, 0x3f, &[(ArmRegister::R0, 3)]);
                engines.compare_run(end);
            }
        }
        engines.reset(0x1001, 0x3f, &[(ArmRegister::R0, 3)]);
        assert!(matches!(engines.native.run(0x8000, 0).unwrap().stop_reason, EngineStopReason::Yield));
        assert_eq!(engines.native.reg_read(ArmRegister::PC), 0x1000);
        assert_eq!(engines.native.reg_read(ArmRegister::R0), 3);
        let result = engines.native.run(0x8000, 1).unwrap();
        assert!(matches!(result.stop_reason, EngineStopReason::Yield));
        assert_eq!(result.budget_consumed, 1);
        assert_eq!(
            (engines.native.reg_read(ArmRegister::PC), engines.native.reg_read(ArmRegister::R0)),
            (0x1002, 2)
        );
        let result = engines.native.run(0x8000, 100).unwrap();
        assert!(matches!(result.stop_reason, EngineStopReason::End));
        assert_eq!(result.budget_consumed, 6); // bne, then subs and bne twice, then bx lr
        assert_eq!(engines.native.reg_read(ArmRegister::R0), 0);

        // Carry flows through ADC and RRX. MSR then predicates both uses of the
        // same address, so an unmapped page may be skipped on every iteration.
        let words = [
            0xe0b1_1002u32, // adcs r1,r1,r2
            0xe1b0_3061,    // movs r3,r1,rrx
            0xe10f_5000,    // mrs r5,cpsr
            0xe128_f006,    // msr cpsr_f,r6
            0x15c4_3000,    // strbne r3,[r4]
            0x11d4_70b0,    // ldrhne r7,[r4]
            0xe250_0001,    // subs r0,r0,#1
            0x1aff_fff7,    // bne 0x1000
            0xe12f_ff1e,    // bx lr
        ];
        let mut engines = Engines::new(&words.into_iter().flat_map(u32::to_le_bytes).collect::<Vec<_>>());
        for entry in [0x1000, 0x1004, 0x100c, 0x1014] {
            for (flags, address) in [(0, 0x21002), (1 << 30, 0x40000)] {
                engines.reset(
                    entry,
                    0x4800_001f,
                    &[
                        (ArmRegister::R0, 3),
                        (ArmRegister::R1, u32::MAX),
                        (ArmRegister::R2, 1),
                        (ArmRegister::R4, address),
                        (ArmRegister::R6, flags),
                    ],
                );
                assert!(engines.compare_run(0x8000));
                engines.compare_memory();
            }
        }
        engines.reset(0x1000, 0x1f, &[(ArmRegister::R0, 3), (ArmRegister::R2, 5), (ArmRegister::R4, 0x40000)]);
        assert!(!engines.compare_run(0x8000));
        assert_eq!(engines.native.reg_read(ArmRegister::R1), 5);
        assert_eq!(engines.native.reg_read(ArmRegister::PC), 0x1010);

        for suffix in [0xf802u16, 0xe802] {
            let mut bytes: Vec<_> = [0xf000, suffix, 0x3001, 0x4770].into_iter().flat_map(u16::to_le_bytes).collect();
            // The callee returns through r4 because BL/BLX replaces LR.
            if suffix == 0xf802 {
                bytes.extend([0x3101u16, 0x4720].into_iter().flat_map(u16::to_le_bytes)); // adds r1,#1; bx r4
            } else {
                bytes.extend([0xe281_1001, 0xe12f_ff14].into_iter().flat_map(u32::to_le_bytes)); // add r1,r1,#1; bx r4
            }
            let mut engines = Engines::new(&bytes);
            engines.reset(0x1001, 0x3f, &[(ArmRegister::R4, 0x8000)]);
            engines.compare_run(0x8000);
            assert_eq!(engines.native.reg_read(ArmRegister::R1), 1);
        }
    }

    // fork: a budget that runs out in compiled code stops the run where the interpreter stops it — the same
    // pc, registers, flags, memory and count — wherever the slice falls: in a loop that keeps its registers
    // and flags in host locals, on a conditional instruction that is skipped, between a call and its return.
    #[test]
    fn compiled_code_is_sliced_where_the_interpreter_is() {
        let words = |code: &[u32]| code.iter().flat_map(|word| word.to_le_bytes()).collect::<Vec<_>>();
        // add r1,r1,r0; addne r2,r2,r1; addeq r3,r3,r1; subs r0,r0,#1; bne 0x1000; bx lr
        let arm_loop = words(&[0xe081_1000, 0x1082_2001, 0x0083_3001, 0xe250_0001, 0x1aff_fffa, 0xe12f_ff1e]);
        // bl 0x1008; adds r0,#1; bx r4; adds r1,#1; bx lr
        let thumb_call: Vec<_> = [0xf000u16, 0xf802, 0x3001, 0x4720, 0x3101, 0x4770]
            .into_iter()
            .flat_map(u16::to_le_bytes)
            .collect();
        let cases: [(&[u8], u32, u32, &[(ArmRegister, u32)], u32); 3] = [
            (&arm_loop, 0x1000, 0x1f, &[(ArmRegister::R0, 3), (ArmRegister::R1, 5)], 16),
            (&arm_loop, 0x1000, 0x4000_001f, &[(ArmRegister::R0, 3), (ArmRegister::R1, 5)], 16),
            (&thumb_call, 0x1001, 0x3f, &[(ArmRegister::R4, 0x8000)], 5),
        ];
        for (code, pc, cpsr, registers, instructions) in cases {
            let mut engines = Engines::new(code);
            for count in 1..=instructions {
                engines.reset(pc, cpsr, registers);
                let mut run = 0;
                loop {
                    let result = engines.compare_slice(0x8000, count).expect("no fault");
                    run += result.budget_consumed;
                    if matches!(result.stop_reason, EngineStopReason::End) {
                        break;
                    }
                    assert_eq!(result.budget_consumed, count, "a slice runs its whole budget");
                }
                assert_eq!(run, instructions, "slices of {count}");
                // Not every slice: one that does not cover the run it starts on is the interpreter's whole
                // (the loop's five under a budget of four). Every slicing covers the return's run of one.
                assert!(engines.executed.load(Ordering::Relaxed), "slices of {count}: native code ran");
            }
        }

        // A null read goes back to the interpreter, which counts it — it and the return behind it, which the
        // head of their run had taken off the budget with it. Were either still counted in the compiled
        // attempt, the budget of 2 that covers the run would be spent before the interpreter finished it.
        let mut engines = Engines::at(0x30000, &words(&[0xe590_0000, 0xe12f_ff1e])); // ldr r0,[r0]; bx lr
        for count in [1, 2] {
            engines.reset(0x30000, 0x1f, &[]);
            let first = engines.compare_slice(0x8000, count).expect("no fault");
            assert_eq!(first.budget_consumed, count);
            assert_eq!(matches!(first.stop_reason, EngineStopReason::End), count == 2);
            assert_eq!(engines.native.reg_read(ArmRegister::PC), if count == 2 { 0x8000 } else { 0x30004 });
        }
    }
}
