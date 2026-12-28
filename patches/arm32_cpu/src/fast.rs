//! wie patch: a run of Thumb instructions in one loop — README.md.
//!
//! `Cpu::step` pays, per guest instruction, for what a run of them shares: pc and cpsr go through
//! the register file, the instruction is dispatched twice (its class, then its sub-operation), and
//! the caller's loop tests its stops around every one. `Cpu::run_thumb` keeps pc and cpsr in
//! locals for the whole run and dispatches once, on the instruction's top ten bits — they name the
//! sub-operation of every Thumb instruction (`KINDS`).
//!
//! Two more things are shared across a run (docs/report/0764). The code is read from a stretch of
//! memory borrowed once (`ThumbMemory::code`) instead of looked up for every instruction, and the
//! four condition flags stay in locals of their own, folded into cpsr where the run ends.
//!
//! It executes nothing `step` would execute differently: every arm below is `execute_thumb`'s arm
//! for that sub-operation, calling the same helpers — but for the flags of an addition or a
//! subtraction, which are computed here without branches. An instruction it has no arm for is left
//! to `step`, untouched. `run_thumb_is_step_for_every_word` holds the two together on all 65,536
//! words, `a_run_of_many_is_as_many_steps` on runs of several (stores into the code ahead among
//! them), `the_flags_are_in_cpsr_at_every_way_out` at each stop, and
//! `the_flags_of_add_and_sub_are_upstreams` the two flag helpers to upstream's.

use log::*;

use crate::alignment::AlignmentWrapper;
use crate::reg::{self, cpsr};
use crate::util::arm::*;
use crate::util::bit::BitUtilExt;
use crate::{Cpu, Memory};

/// What `Cpu::run_thumb` needs from memory beyond `Memory`.
pub trait ThumbMemory: Memory {
    /// A stretch of memory that holds the instruction at `pc`, and the address of its first byte,
    /// when plain reads give those bytes — with no side effect either way. `None` leaves the
    /// instruction to `Cpu::step` and whatever its `r16` does there. The borrow is all the run
    /// keeps: it ends before every store, and an instruction is read from the bytes each time.
    fn code(&self, pc: u32) -> Option<(u32, &[u8])>;
    /// `Memory::r8`, `r16` and `r32` through a shared borrow — the stretch of code stays borrowed
    /// across a load. Each answers exactly as its namesake, and a failed one shows in `faulted`.
    fn load8(&self, addr: u32) -> u8;
    fn load16(&self, addr: u32) -> u16;
    fn load32(&self, addr: u32) -> u32;
    /// Whether an access has failed since this memory object was made. The run stops after the
    /// instruction that failed, as a caller testing after every `step` would.
    fn faulted(&self) -> bool;
}

#[derive(Clone, Copy, PartialEq, Debug)]
#[repr(u8)]
#[rustfmt::skip]
enum Kind {
    Step, // not run here: `Cpu::step` takes it
    Lsl0, LslImm, Lsr32, LsrImm, Asr32, AsrImm,
    AddReg, SubReg, AddImm3, SubImm3,
    MovImm, CmpImm, AddImm8, SubImm8,
    And, Eor, LslReg, LsrReg, AsrReg, Adc, Sbc, RorReg, Tst, Neg, Cmp, Cmn, Orr, Mul, Bic, Mvn,
    AddHi, CmpHi, MovHi, Bx,
    LdrPc,
    StrR, StrbR, LdrR, LdrbR, StrhR, LdrhR, LdsbR, LdshR,
    StrI, LdrI, StrbI, LdrbI, StrhI, LdrhI, StrSp, LdrSp,
    Adr, AddSpReg, AddSp, SubSp,
    Push, Pop, Stmia, Ldmia,
    Beq, Bne, Bcs, Bcc, Bmi, Bpl, Bvs, Bvc, Bhi, Bls, Bge, Blt, Bgt, Ble, Bal,
    B, Bl, Nop,
}

/// The sub-operation of the Thumb instruction whose top ten bits are the index.
#[rustfmt::skip]
const KINDS: [Kind; 1024] = {
    use Kind::*;
    const ALU: [Kind; 16] = [And, Eor, LslReg, LsrReg, AsrReg, Adc, Sbc, RorReg, Tst, Neg, Cmp, Cmn, Orr, Mul, Bic, Mvn];
    const COND: [Kind; 16] = [Beq, Bne, Bcs, Bcc, Bmi, Bpl, Bvs, Bvc, Bhi, Bls, Bge, Blt, Bgt, Ble, Bal, Step];
    let mut table = [Step; 1024];
    let mut top = 0;
    while top < 1024 {
        let inst = top << 6;
        let shift = (inst >> 6) & 31;
        table[top] = match inst >> 11 {
            0 => if shift == 0 { Lsl0 } else { LslImm },
            1 => if shift == 0 { Lsr32 } else { LsrImm },
            2 => if shift == 0 { Asr32 } else { AsrImm },
            3 => [AddReg, SubReg, AddImm3, SubImm3][(inst >> 9) & 3],
            4 => MovImm,
            5 => CmpImm,
            6 => AddImm8,
            7 => SubImm8,
            8 => if inst & 0x400 == 0 { ALU[(inst >> 6) & 15] } else { [AddHi, CmpHi, MovHi, Bx][(inst >> 8) & 3] },
            9 => LdrPc,
            10 | 11 => [StrR, StrhR, StrbR, LdsbR, LdrR, LdrhR, LdrbR, LdshR][(inst >> 9) & 7],
            12 => StrI,
            13 => LdrI,
            14 => StrbI,
            15 => LdrbI,
            16 => StrhI,
            17 => LdrhI,
            18 => StrSp,
            19 => LdrSp,
            20 => Adr,
            21 => AddSpReg,
            22 | 23 => match (inst >> 8) & 0xf {
                0 => if inst & 0x80 == 0 { AddSp } else { SubSp },
                4 | 5 => Push,
                12 | 13 => Pop,
                15 => Nop, // only the word 0xbf00; the arm tests the rest
                _ => Step,
            },
            24 => Stmia,
            25 => Ldmia,
            26 | 27 => COND[(inst >> 8) & 15],
            28 => B,
            30 | 31 => Bl,
            _ => Step,
        };
        top += 1;
    }
    table
};

/// `BitUtilExt::add_flags` — result, overflow, carry — with its three sign tests as bit operations.
/// The upstream form compiles to branches on the operands' signs, which nothing predicts: in the
/// browser's wasm they were a tenth of what an instruction costs here (docs/report/0755 §2).
#[inline(always)]
fn add_flags(lhs: u32, rhs: u32, carry: u32) -> (u32, u32, u32) {
    let res = lhs.wrapping_add(rhs).wrapping_add(carry);
    (
        res,
        ((lhs ^ res) & (rhs ^ res)) >> 31,
        ((lhs & rhs) | ((lhs | rhs) & !res)) >> 31,
    )
}

/// `BitUtilExt::sub_flags`, the same way.
#[inline(always)]
fn sub_flags(lhs: u32, rhs: u32, carry: u32) -> (u32, u32, u32) {
    let res = lhs.wrapping_sub(rhs).wrapping_sub(carry);
    (
        res,
        ((lhs ^ rhs) & (lhs ^ res)) >> 31,
        ((lhs & !rhs) | ((lhs | !rhs) & !res)) >> 31,
    )
}

impl Cpu {
    /// Run Thumb instructions until `budget` of them ran, pc is `end` or below 0x1000, one is left
    /// to `step`, the state leaves Thumb, or a memory access failed. Returns how many ran — each one
    /// exactly as `step` runs it. 0 with budget left and pc elsewhere: `step` takes the next one.
    #[inline]
    pub fn run_thumb(&mut self, mem: &mut impl ThumbMemory, end: u32, budget: u32) -> u32 {
        // In the user/system bank every register's slot is its own number (`REG_MAP` row 0).
        let Some(r) = self.reg.user_bank() else {
            return 0;
        };
        let mut cpsr = r[reg::CPSR as usize];
        if cpsr & (1 << cpsr::T) == 0 {
            return 0;
        }
        let mut pc = r[reg::PC as usize];
        let mut ran = 0;

        // The four flags, apart from cpsr for the run: N is bit 31 of `n`, Z is `z == 0`, and `c` and
        // `v` are 0 or 1. An instruction that sets them writes two to four locals instead of folding
        // them into cpsr, and a conditional branch reads the ones it tests. Until the fold below — the
        // one way out of the loop — bits 28–31 of the local `cpsr` are stale.
        let mut n = cpsr;
        let mut z = !cpsr & (1 << cpsr::Z);
        let mut c = cpsr.get_bit(cpsr::C);
        let mut v = cpsr.get_bit(cpsr::V);

        macro_rules! set_nz {
            ($res:expr) => {{
                let res: u32 = $res;
                n = res;
                z = res;
            }};
        }
        macro_rules! set_flags {
            ($res:expr, $new_v:expr, $new_c:expr) => {{
                set_nz!($res);
                v = $new_v;
                c = $new_c;
            }};
        }
        // Instructions are fetched from a stretch of code borrowed from `mem` (`code`), one read
        // each, for as long as none stores: `mem` is lent out whole for a store, so the instruction
        // after one starts from `'window` again — as does one outside the stretch. Nothing of the
        // code is kept but the borrow: every instruction is read where it lies, a rewritten one too.
        // (The borrow checker holds that: a fetch from `code` after a store does not compile.)
        'window: while let Some((base, code)) = mem.code(pc) {
            let mut fetched = false;
            loop {
                if ran == budget || pc == end || pc < 0x1000 {
                    break 'window;
                }
                let offset = pc.wrapping_sub(base) as usize;
                let Some(word) = code.get(offset..).and_then(<[u8]>::first_chunk::<2>) else {
                    if fetched {
                        continue 'window;
                    }
                    break 'window; // a stretch without the instruction it was asked for
                };
                fetched = true;
                let inst = u16::from_le_bytes(*word) as u32;
                let rd = (inst & 7) as usize;
                let rs = ((inst >> 3) & 7) as usize;
                let rn = ((inst >> 6) & 7) as usize; // also `ro`
                let r8 = ((inst >> 8) & 7) as usize; // the register of the 8-bit-immediate forms
                let imm5 = (inst >> 6) & 31;
                let imm8 = inst & 0xff;
                let mut next = pc.wrapping_add(2);

                macro_rules! mmu {
                    () => {
                        AlignmentWrapper::new(mem)
                    };
                }
                // A word as `AlignmentWrapper::r32` loads one: from its aligned address, rotated.
                macro_rules! load32 {
                    ($addr:expr) => {{
                        let addr: u32 = $addr;
                        mem.load32(addr & !3).rotate_right((addr & 3) * 8)
                    }};
                }

                macro_rules! shift_by_reg {
                    ($shift_type:expr) => {{
                        let shift = r[rs] & 0xff;
                        let (res, new_c) = if shift == 0 {
                            (r[rd], c)
                        } else {
                            arg_shift(r[rd], shift, $shift_type)
                        };
                        r[rd] = res;
                        set_nz!(res);
                        c = new_c;
                    }};
                }
                // The two registers of a hi-register form. pc as either is `step`'s.
                macro_rules! hi_regs {
                    () => {{
                        let crs = ((inst >> 3) & 15) as usize;
                        let crd = (inst.get_bit(7) * 8) as usize + rd;
                        if crs == reg::PC as usize || crd == reg::PC as usize {
                            break 'window;
                        }
                        (crs, crd)
                    }};
                }
                // `cond_met`'s row for each condition, on the flags where they are.
                macro_rules! branch_if {
                    ($cond:expr) => {
                        if $cond {
                            next = pc.wrapping_add(4).wrapping_add((imm8 as i8 as u32) << 1);
                        }
                    };
                }

                use Kind::*;
                let kind = KINDS[(inst >> 6) as usize];
                // An instruction ran. `execute_thumb`'s two trace lines go with it, for whoever traces this
                // crate in a debug build — after it rather than before, so one left to `step` is traced once.
                let at = pc;
                macro_rules! ran {
                    () => {{
                        trace!("THM: pc: {:#010x}, inst: {:#06x}", at, inst);
                        trace!("Instruction: {:?}", kind);
                        ran += 1;
                    }};
                }
                // After the loads of an instruction that stores nothing: the stretch of code is still
                // borrowed. A load that failed read 0, as `step` reads it; the run stops after it.
                macro_rules! loaded {
                    () => {
                        if mem.faulted() {
                            pc = next;
                            ran!();
                            break 'window;
                        }
                    };
                }
                // The end of an instruction that stored: the next one starts from a stretch borrowed
                // anew. A store that failed was dropped, as `step` drops it; the run stops after it.
                macro_rules! stored {
                    () => {{
                        pc = next;
                        ran!();
                        if mem.faulted() {
                            break 'window;
                        }
                        continue 'window;
                    }};
                }
                match kind {
                    Step => break 'window,
                    Lsl0 => {
                        let (res, new_c) = arg_shift0(r[rs], 0, c);
                        r[rd] = res;
                        set_nz!(res);
                        c = new_c;
                    }
                    LslImm => {
                        let (res, new_c) = arg_shift(r[rs], imm5, 0);
                        r[rd] = res;
                        set_nz!(res);
                        c = new_c;
                    }
                    Lsr32 => {
                        let (res, new_c) = arg_shift0(r[rs], 1, c);
                        r[rd] = res;
                        set_nz!(res);
                        c = new_c;
                    }
                    LsrImm => {
                        let (res, new_c) = arg_shift(r[rs], imm5, 1);
                        r[rd] = res;
                        set_nz!(res);
                        c = new_c;
                    }
                    Asr32 => {
                        let (res, new_c) = arg_shift0(r[rs], 2, c);
                        r[rd] = res;
                        set_nz!(res);
                        c = new_c;
                    }
                    AsrImm => {
                        let (res, new_c) = arg_shift(r[rs], imm5, 2);
                        r[rd] = res;
                        set_nz!(res);
                        c = new_c;
                    }
                    AddReg => {
                        let (res, new_v, new_c) = add_flags(r[rs], r[rn], 0);
                        r[rd] = res;
                        set_flags!(res, new_v, new_c);
                    }
                    SubReg => {
                        let (res, new_v, new_c) = sub_flags(r[rs], r[rn], 0);
                        r[rd] = res;
                        set_flags!(res, new_v, new_c);
                    }
                    AddImm3 => {
                        let (res, new_v, new_c) = add_flags(r[rs], rn as u32, 0);
                        r[rd] = res;
                        set_flags!(res, new_v, new_c);
                    }
                    SubImm3 => {
                        let (res, new_v, new_c) = sub_flags(r[rs], rn as u32, 0);
                        r[rd] = res;
                        set_flags!(res, new_v, new_c);
                    }
                    MovImm => {
                        r[r8] = imm8;
                        set_nz!(imm8);
                    }
                    CmpImm => {
                        let (res, new_v, new_c) = sub_flags(r[r8], imm8, 0);
                        set_flags!(res, new_v, new_c);
                    }
                    AddImm8 => {
                        let (res, new_v, new_c) = add_flags(r[r8], imm8, 0);
                        r[r8] = res;
                        set_flags!(res, new_v, new_c);
                    }
                    SubImm8 => {
                        let (res, new_v, new_c) = sub_flags(r[r8], imm8, 0);
                        r[r8] = res;
                        set_flags!(res, new_v, new_c);
                    }
                    And => {
                        let res = r[rd] & r[rs];
                        r[rd] = res;
                        set_nz!(res);
                    }
                    Tst => set_nz!(r[rd] & r[rs]),
                    Eor => {
                        let res = r[rd] ^ r[rs];
                        r[rd] = res;
                        set_nz!(res);
                    }
                    Orr => {
                        let res = r[rd] | r[rs];
                        r[rd] = res;
                        set_nz!(res);
                    }
                    Bic => {
                        let res = r[rd] & !r[rs];
                        r[rd] = res;
                        set_nz!(res);
                    }
                    Mvn => {
                        let res = !r[rs];
                        r[rd] = res;
                        set_nz!(res);
                    }
                    Mul => {
                        let res = r[rd].wrapping_mul(r[rs]);
                        r[rd] = res;
                        set_nz!(res);
                    }
                    LslReg => shift_by_reg!(0),
                    LsrReg => shift_by_reg!(1),
                    AsrReg => shift_by_reg!(2),
                    RorReg => shift_by_reg!(3),
                    Adc => {
                        let (res, new_v, new_c) = add_flags(r[rd], r[rs], c);
                        r[rd] = res;
                        set_flags!(res, new_v, new_c);
                    }
                    Sbc => {
                        let (res, new_v, new_c) = sub_flags(r[rd], r[rs], 1 - c);
                        r[rd] = res;
                        set_flags!(res, new_v, new_c);
                    }
                    Neg => {
                        let (res, new_v, new_c) = sub_flags(0, r[rs], 0);
                        r[rd] = res;
                        set_flags!(res, new_v, new_c);
                    }
                    Cmp => {
                        let (res, new_v, new_c) = sub_flags(r[rd], r[rs], 0);
                        set_flags!(res, new_v, new_c);
                    }
                    Cmn => {
                        let (res, new_v, new_c) = add_flags(r[rd], r[rs], 0);
                        set_flags!(res, new_v, new_c);
                    }
                    AddHi => {
                        let (crs, crd) = hi_regs!();
                        r[crd] = r[crd].wrapping_add(r[crs]);
                    }
                    CmpHi => {
                        let (crs, crd) = hi_regs!();
                        let (res, new_v, new_c) = sub_flags(r[crd], r[crs], 0);
                        set_flags!(res, new_v, new_c);
                    }
                    MovHi => {
                        let (crs, crd) = hi_regs!();
                        r[crd] = r[crs];
                    }
                    Bx => {
                        let (crs, _) = hi_regs!();
                        let vals = r[crs];
                        let new_t = vals.get_bit(0);
                        let mask: u32 = if new_t == 0 { !3 } else { !1 };
                        cpsr = (cpsr & !(1 << cpsr::T)) | (new_t << cpsr::T);
                        if inst.get_bit(7) == 1 {
                            r[reg::LR as usize] = pc.wrapping_add(2) | 1;
                        }
                        pc = vals & mask;
                        ran!();
                        if new_t == 0 {
                            break 'window;
                        }
                        continue;
                    }
                    LdrPc => {
                        let addr = pc.wrapping_add(4).wrapping_add(imm8 * 4) & !3;
                        r[r8] = load32!(addr);
                        loaded!()
                    }
                    StrR => {
                        mmu!().w32(r[rs].wrapping_add(r[rn]), r[rd]);
                        stored!()
                    }
                    StrbR => {
                        mmu!().w8(r[rs].wrapping_add(r[rn]), r[rd] as u8);
                        stored!()
                    }
                    LdrR => {
                        r[rd] = load32!(r[rs].wrapping_add(r[rn]));
                        loaded!()
                    }
                    LdrbR => {
                        r[rd] = mem.load8(r[rs].wrapping_add(r[rn])) as u32;
                        loaded!()
                    }
                    StrhR => {
                        mmu!().w16(r[rs].wrapping_add(r[rn]) & !1, r[rd] as u16);
                        stored!()
                    }
                    LdrhR => {
                        r[rd] = mem.load16(r[rs].wrapping_add(r[rn]) & !1) as u32;
                        loaded!()
                    }
                    LdsbR => {
                        r[rd] = mem.load8(r[rs].wrapping_add(r[rn])) as i8 as u32;
                        loaded!()
                    }
                    LdshR => {
                        r[rd] = mem.load16(r[rs].wrapping_add(r[rn]) & !1) as i16 as u32;
                        loaded!()
                    }
                    StrI => {
                        mmu!().w32(r[rs].wrapping_add(imm5 * 4), r[rd]);
                        stored!()
                    }
                    LdrI => {
                        r[rd] = load32!(r[rs].wrapping_add(imm5 * 4));
                        loaded!()
                    }
                    StrbI => {
                        mmu!().w8(r[rs].wrapping_add(imm5), r[rd] as u8);
                        stored!()
                    }
                    LdrbI => {
                        r[rd] = mem.load8(r[rs].wrapping_add(imm5)) as u32;
                        loaded!()
                    }
                    StrhI => {
                        mmu!().w16(r[rs].wrapping_add(imm5 * 2) & !1, r[rd] as u16);
                        stored!()
                    }
                    LdrhI => {
                        r[rd] = mem.load16(r[rs].wrapping_add(imm5 * 2) & !1) as u32;
                        loaded!()
                    }
                    StrSp => {
                        mmu!().w32(r[reg::SP as usize].wrapping_add(imm8 * 4), r[r8]);
                        stored!()
                    }
                    LdrSp => {
                        r[r8] = load32!(r[reg::SP as usize].wrapping_add(imm8 * 4));
                        loaded!()
                    }
                    Adr => r[r8] = (pc.wrapping_add(4) & !2).wrapping_add(imm8 * 4),
                    AddSpReg => r[r8] = r[reg::SP as usize].wrapping_add(imm8 * 4),
                    AddSp => {
                        r[reg::SP as usize] = r[reg::SP as usize].wrapping_add((inst & 0x7f) * 4)
                    }
                    SubSp => {
                        r[reg::SP as usize] = r[reg::SP as usize].wrapping_sub((inst & 0x7f) * 4)
                    }
                    Push => {
                        let lr = inst.get_bit(8);
                        let total = imm8.count_ones() + lr;
                        let addr = r[reg::SP as usize].wrapping_sub(total * 4);
                        let mut rem = imm8 | (lr << reg::LR);
                        for i in 0..total {
                            let reg = rem.trailing_zeros();
                            mmu!().w32(addr.wrapping_add(i * 4), r[reg as usize]);
                            rem -= 1 << reg;
                        }
                        r[reg::SP as usize] = addr;
                        stored!()
                    }
                    Pop => {
                        let to_pc = inst.get_bit(8);
                        let total = imm8.count_ones() + to_pc;
                        let addr = r[reg::SP as usize];
                        let mut rem = imm8;
                        for i in 0..imm8.count_ones() {
                            let reg = rem.trailing_zeros();
                            r[reg as usize] = load32!(addr.wrapping_add(i * 4));
                            rem -= 1 << reg;
                        }
                        r[reg::SP as usize] = addr.wrapping_add(total * 4);
                        if to_pc == 1 {
                            let val = load32!(addr.wrapping_add((total - 1) * 4));
                            let new_t = val.get_bit(0);
                            cpsr = (cpsr & !(1 << cpsr::T)) | (new_t << cpsr::T);
                            next = val & !1;
                            if new_t == 0 {
                                pc = next;
                                ran!();
                                break 'window;
                            }
                        }
                        loaded!()
                    }
                    kind @ (Stmia | Ldmia) => {
                        let total = imm8.count_ones();
                        let base = r[r8];
                        // FIXME (upstream's): if rlist is empty weird stuff happens
                        r[r8] = base.wrapping_add(total * 4);
                        let mut rem = imm8;
                        for i in 0..total {
                            let reg = rem.trailing_zeros() as usize;
                            let idx_addr = base.wrapping_add(i * 4);
                            if kind == Stmia {
                                let val = if i == 0 && reg == r8 { base } else { r[reg] };
                                mmu!().w32(idx_addr, val);
                            } else {
                                r[reg] = load32!(idx_addr);
                            }
                            rem -= 1 << reg;
                        }
                        stored!() // `Ldmia` too: the arm is one
                    }
                    Beq => branch_if!(z == 0),
                    Bne => branch_if!(z != 0),
                    Bcs => branch_if!(c != 0),
                    Bcc => branch_if!(c == 0),
                    Bmi => branch_if!(u32::is_neg(n)),
                    Bpl => branch_if!(u32::is_pos(n)),
                    Bvs => branch_if!(v != 0),
                    Bvc => branch_if!(v == 0),
                    Bhi => branch_if!(c != 0 && z != 0),
                    Bls => branch_if!(c == 0 || z == 0),
                    Bge => branch_if!(n >> 31 == v),
                    Blt => branch_if!(n >> 31 != v),
                    Bgt => branch_if!(z != 0 && n >> 31 == v),
                    Ble => branch_if!(z == 0 || n >> 31 != v),
                    Bal => branch_if!(true),
                    B => {
                        next = pc
                            .wrapping_add(4)
                            .wrapping_add(((inst & 0x7ff) << 1).sign_extend(12))
                    }
                    Bl => {
                        // The second half is fetched, not read: where this stretch does not hold it, `step`.
                        let Some(second) =
                            code.get(offset + 2..).and_then(<[u8]>::first_chunk::<2>)
                        else {
                            break 'window;
                        };
                        let inst2 = u16::from_le_bytes(*second) as u32;
                        let lr = pc
                            .wrapping_add(4)
                            .wrapping_add(((inst & 0x7ff) << 12).sign_extend(23));
                        let offset_lo = inst2 & 0x7ff;
                        if inst2.mask_match(0xf800, 0xf800) {
                            next = lr.wrapping_add(offset_lo << 1);
                            r[reg::LR as usize] = pc.wrapping_add(4) | 1;
                        } else if inst2.mask_match(0xf801, 0xe800) {
                            r[reg::LR as usize] = pc.wrapping_add(4) | 1;
                            cpsr &= !(1 << cpsr::T);
                            pc = lr.wrapping_add(offset_lo << 1) & !3;
                            ran!();
                            break 'window;
                        } else {
                            break 'window; // undefined — `step` raises it
                        }
                    }
                    Nop => {
                        if inst != 0xbf00 {
                            break 'window;
                        }
                    }
                }
                pc = next;
                ran!();
            }
        }

        r[reg::PC as usize] = pc;
        r[reg::CPSR as usize] = cpsr & 0x0fff_ffff
            | n & (1 << cpsr::N)
            | ((z == 0) as u32) << cpsr::Z
            | c << cpsr::C
            | v << cpsr::V;
        ran
    }
}

#[cfg(test)]
mod test {
    use std::cell::Cell;
    use std::collections::BTreeMap;

    use super::*;
    use crate::Mode;

    /// Bytes in stretches of 16, 0 where none was written — short, so that a run leaves its stretch
    /// of code every few instructions. An access to `bad` fails the way wie's memory fails one: a
    /// read gives 0, a write is dropped, and `faulted` says so afterwards.
    #[derive(Clone, Default, PartialEq)]
    struct Mem {
        bytes: BTreeMap<u32, [u8; 16]>,
        bad: Option<u32>,
        failed: Cell<bool>,
    }

    impl Memory for Mem {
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
            if self.bad == Some(addr) {
                self.failed.set(true);
                return;
            }
            self.bytes.entry(addr / 16).or_default()[addr as usize % 16] = val;
        }
        fn w16(&mut self, addr: u32, val: u16) {
            self.w8(addr, val as u8);
            self.w8(addr.wrapping_add(1), (val >> 8) as u8);
        }
        fn w32(&mut self, addr: u32, val: u32) {
            self.w16(addr, val as u16);
            self.w16(addr.wrapping_add(2), (val >> 16) as u16);
        }
    }

    impl ThumbMemory for Mem {
        fn code(&self, pc: u32) -> Option<(u32, &[u8])> {
            Some((pc & !15, self.bytes.get(&(pc / 16)).unwrap_or(&[0; 16])))
        }
        fn load8(&self, addr: u32) -> u8 {
            if self.bad == Some(addr) {
                self.failed.set(true);
                return 0;
            }
            self.bytes
                .get(&(addr / 16))
                .map_or(0, |x| x[addr as usize % 16])
        }
        fn load16(&self, addr: u32) -> u16 {
            self.load8(addr) as u16 | (self.load8(addr.wrapping_add(1)) as u16) << 8
        }
        fn load32(&self, addr: u32) -> u32 {
            self.load16(addr) as u32 | (self.load16(addr.wrapping_add(2)) as u32) << 16
        }
        fn faulted(&self) -> bool {
            self.failed.get()
        }
    }

    fn thumb_cpu(pc: u32) -> Cpu {
        let mut cpu = Cpu::new();
        cpu.reg_set(Mode::User, reg::PC, pc);
        cpu.reg_set(Mode::User, reg::CPSR, 0x1f | 1 << cpsr::T);
        cpu
    }

    fn program(words: &[u16]) -> Mem {
        let mut mem = Mem::default();
        for (i, word) in words.iter().enumerate() {
            mem.w16(0x1000 + 2 * i as u32, *word);
        }
        mem
    }

    #[test]
    fn the_flags_of_add_and_sub_are_upstreams() {
        // The signs of both operands and of the result decide the flags: every corner, with each carry.
        let corners = [
            0,
            1,
            2,
            0x7fff_fffe,
            0x7fff_ffff,
            0x8000_0000,
            0x8000_0001,
            0xffff_fffe,
            0xffff_ffff,
            0x1234_5678,
            0xedcb_a988,
        ];
        for lhs in corners {
            for rhs in corners {
                for carry in [0, 1] {
                    assert_eq!(
                        add_flags(lhs, rhs, carry),
                        lhs.add_flags(rhs, carry),
                        "{:#x} + {:#x} + {}",
                        lhs,
                        rhs,
                        carry
                    );
                    assert_eq!(
                        sub_flags(lhs, rhs, carry),
                        lhs.sub_flags(rhs, carry),
                        "{:#x} - {:#x} - {}",
                        lhs,
                        rhs,
                        carry
                    );
                }
            }
        }
    }

    #[test]
    fn the_kind_table_leaves_to_step_what_the_decoder_calls_undefined_or_svc() {
        for top in 0..1024u32 {
            let inst = top << 6;
            let step_only = inst >> 11 == 29
                || inst >> 8 == 0xdf
                || (inst >> 12 == 0xb && ![0, 4, 5, 12, 13, 15].contains(&((inst >> 8) & 15)));
            assert_eq!(
                KINDS[top as usize] == Kind::Step,
                step_only,
                "{:#06x}",
                inst
            );
        }
    }

    // Every Thumb word, in six register states, with a second word behind it that a long branch may
    // or may not accept: one instruction through `run_thumb` leaves the registers and the memory
    // `step` leaves — or runs nothing and changes nothing.
    #[test]
    fn run_thumb_is_step_for_every_word() {
        let mut seed = 0x2545_f491_4f6c_dd1du64;
        let mut next = move || {
            seed ^= seed << 13;
            seed ^= seed >> 7;
            seed ^= seed << 17;
            (seed >> 16) as u32
        };
        let mut ran = 0u32;
        for inst in 0..=u16::MAX {
            for round in 0..6 {
                let pc = 0x2000 + (next() & 0xffe);
                let second = match round {
                    0 => 0xf800 | next() as u16 & 0x7ff, // BL's second half
                    1 => 0xe800 | next() as u16 & 0x7fe, // BLX's
                    _ => next() as u16,
                };
                let mut mem = Mem::default();
                let mut cpu = Cpu::new();
                for reg in 0..15 {
                    // Small values make shifts-by-register and nearby addresses common; the rest are wide.
                    let value = match next() % 4 {
                        0 => next() & 0xff,
                        1 => 0x8000 + (next() & 0xfff),
                        _ => next(),
                    };
                    cpu.reg_set(Mode::User, reg, value);
                    mem.w32(value & !3, next());
                }
                mem.w16(pc, inst);
                mem.w16(pc + 2, second);
                cpu.reg_set(Mode::User, reg::PC, pc);
                cpu.reg_set(
                    Mode::User,
                    reg::CPSR,
                    0x1f | 1 << cpsr::T | next() & 0xf000_0000,
                );

                let (before_cpu, before_mem) = (cpu, mem.clone());
                let (mut step_cpu, mut step_mem) = (cpu, mem.clone());
                let stepped = step_cpu.step(&mut step_mem);
                if cpu.run_thumb(&mut mem, 0, 1) == 0 {
                    assert!(
                        cpu == before_cpu && mem == before_mem,
                        "{:#06x} was left to step, but not untouched",
                        inst
                    );
                    continue;
                }
                ran += 1;
                assert!(
                    stepped,
                    "{:#06x} {:#06x}: step calls it undefined",
                    inst, second
                );
                assert_eq!(cpu, step_cpu, "{:#06x} {:#06x} at {:#x}", inst, second, pc);
                assert!(mem == step_mem, "{:#06x} {:#06x}: memory", inst, second);
            }
        }
        // Of the 393,216 cases, about 47,000 are `step`'s: undefined words, svc, pc as a hi-register
        // operand, and a long branch whose second half is neither BL's nor BLX's.
        assert!(ran > 340_000, "{} instructions ran here", ran);
    }

    #[test]
    fn a_run_stops_where_the_callers_loop_would() {
        let words = [0x2001, 0x2102, 0x2203, 0xe7fe]; // mov r0,#1; mov r1,#2; mov r2,#3; b .
        let (mut cpu, mut mem) = (thumb_cpu(0x1000), program(&words));
        assert_eq!(cpu.run_thumb(&mut mem, 0, 2), 2, "the budget");
        assert_eq!(cpu.reg_get(Mode::User, reg::PC), 0x1004);
        assert_eq!(cpu.run_thumb(&mut mem, 0x1006, 100), 1, "end");
        assert_eq!(cpu.reg_get(Mode::User, reg::PC), 0x1006);
        assert_eq!(
            cpu.run_thumb(&mut mem, 0, 100),
            100,
            "a loop runs the budget out"
        );
        assert_eq!(cpu.run_thumb(&mut mem, 0, 0), 0, "no budget");

        let (mut cpu, mut mem) = (thumb_cpu(0xffe), program(&words));
        assert_eq!(cpu.run_thumb(&mut mem, 0, 100), 0, "below 0x1000");

        let (mut cpu, mut mem) = (thumb_cpu(0x1000), program(&words));
        cpu.reg_set(Mode::User, reg::CPSR, 0x1f);
        assert_eq!(cpu.run_thumb(&mut mem, 0, 100), 0, "ARM state");
        cpu.reg_set(Mode::User, reg::CPSR, 0x13 | 1 << cpsr::T);
        assert_eq!(
            cpu.run_thumb(&mut mem, 0, 100),
            0,
            "a bank that is not the user/system one"
        );
        assert_eq!(cpu, {
            let mut untouched = thumb_cpu(0x1000);
            untouched.reg_set(Mode::User, reg::CPSR, 0x13 | 1 << cpsr::T);
            untouched
        });
    }

    #[test]
    fn a_run_leaves_thumb_on_the_instruction_that_does() {
        // 0x1000: bx r0 (r0 = 0x1008, ARM); 0x1002: mov r1,#1 — never reached in this run
        let (mut cpu, mut mem) = (thumb_cpu(0x1000), program(&[0x4700, 0x2101]));
        cpu.reg_set(Mode::User, 0, 0x1008);
        let mut by_step = cpu;
        assert_eq!(cpu.run_thumb(&mut mem, 0, 100), 1);
        assert!(by_step.step(&mut mem));
        assert_eq!(cpu, by_step);
        assert!(!cpu.thumb_mode());
        assert_eq!(cpu.reg_get(Mode::User, reg::PC), 0x1008);
    }

    #[test]
    fn a_failed_access_ends_the_run_after_its_instruction() {
        // mov r0,#1; str r0,[r1]; mov r2,#3
        let (mut cpu, mut mem) = (thumb_cpu(0x1000), program(&[0x2001, 0x6008, 0x2203]));
        cpu.reg_set(Mode::User, 1, 0x5000);
        mem.bad = Some(0x5000);
        let (mut by_step, mut step_mem) = (cpu, mem.clone());
        assert_eq!(cpu.run_thumb(&mut mem, 0, 100), 2);
        assert!(mem.faulted());
        assert!(by_step.step(&mut step_mem) && by_step.step(&mut step_mem));
        assert!(
            cpu == by_step && mem == step_mem,
            "the failing store completed as step completes it"
        );
        assert_eq!(cpu.reg_get(Mode::User, 2), 0, "and nothing ran after it");
    }
    // The same with a load that fails: it reads 0, and the stretch of code it left borrowed is not
    // fetched from again.
    #[test]
    fn a_failed_load_ends_the_run_after_its_instruction() {
        // mov r0,#1; ldr r0,[r1]; mov r2,#3
        let (mut cpu, mut mem) = (thumb_cpu(0x1000), program(&[0x2001, 0x6808, 0x2203]));
        cpu.reg_set(Mode::User, 1, 0x5000);
        mem.bad = Some(0x5000);
        let (mut by_step, mut step_mem) = (cpu, mem.clone());
        assert_eq!(cpu.run_thumb(&mut mem, 0, 100), 2);
        assert!(mem.faulted());
        assert!(by_step.step(&mut step_mem) && by_step.step(&mut step_mem));
        assert!(cpu == by_step && mem == step_mem);
        assert_eq!(
            (cpu.reg_get(Mode::User, 0), cpu.reg_get(Mode::User, 2)),
            (0, 0)
        );
    }

    // Nothing of the code is kept across a store: the instruction it rewrote — the very next one,
    // or one further on in the same stretch — runs as stored.
    #[test]
    fn a_store_into_the_code_ahead_runs_as_stored() {
        // strh r0,[r1]; mov r2,#3; mov r3,#3; b . — r0 is `mov r2,#7`
        for (target, expected) in [(0x1002, (7, 3)), (0x1004, (7, 0))] {
            let words = [0x8008, 0x2203, 0x2303, 0xe7fe];
            let (mut cpu, mut mem) = (thumb_cpu(0x1000), program(&words));
            cpu.reg_set(Mode::User, 0, 0x2207);
            cpu.reg_set(Mode::User, 1, target);
            let (mut by_step, mut step_mem) = (cpu, mem.clone());
            assert_eq!(cpu.run_thumb(&mut mem, 0, 3), 3);
            assert_eq!(
                (cpu.reg_get(Mode::User, 2), cpu.reg_get(Mode::User, 3)),
                expected,
                "the store to {:#x}",
                target
            );
            assert!((0..3).all(|_| by_step.step(&mut step_mem)));
            assert!(cpu == by_step && mem == step_mem);
        }
    }

    // The flags live in locals for a run and are folded into cpsr where it ends. Every way a run
    // ends, behind an instruction that set them: cpsr — and the spsr an exception then banks — is
    // what `step` leaves.
    #[test]
    fn the_flags_are_in_cpsr_at_every_way_out() {
        // (instruction, the flags it sets as NZCV) with r0 = 0x8000_0000, r1 = 1, r2 = 0x7fff_ffff
        let setters: [(u16, u32); 5] = [
            (0x4200, 0b1000), // tst r0, r0
            (0x405b, 0b0100), // eor r3, r3
            (0x428a, 0b0010), // cmp r2, r1
            (0x1853, 0b1001), // add r3, r2, r1
            (0x42c0, 0b0111), // cmn r0, r0
        ];
        // (what follows the setter at 0x1002, the budget of the run, its end) — r4 = 0x1008 (ARM
        // code), r5 = 0x5000 (no memory there), r6 = 0x801 (Thumb code under 0x1000), sp -> 0x1008
        let ways: [(&[u16], u32, u32, &str); 11] = [
            (&[0x46c0], 1, 0, "the budget"),
            (&[0x46c0], 9, 0x1002, "the end address"),
            (&[0xdf2a], 9, 0, "svc"),
            (&[0xe800], 9, 0, "an undefined word"),
            (&[0x46f8], 9, 0x1004, "mov r8, pc — step's"),
            (&[0x4720], 9, 0, "bx r4 to ARM"),
            (&[0xf000, 0xe804], 9, 0, "blx to ARM"),
            (&[0xbd00], 9, 0, "pop {pc} to ARM"),
            (&[0x6029], 9, 0, "a store that fails"),
            (&[0x6829], 9, 0, "a load that fails"),
            (&[0x4730], 9, 0, "bx r6 under 0x1000"),
        ];
        for (setter, flags) in setters {
            for (way, budget, end, name) in ways {
                let mut words = vec![setter];
                words.extend_from_slice(way);
                let (mut cpu, mut mem) = (thumb_cpu(0x1000), program(&words));
                for (reg, value) in
                    (0..).zip([0x8000_0000, 1, 0x7fff_ffff, 0, 0x1008, 0x5000, 0x801])
                {
                    cpu.reg_set(Mode::User, reg, value);
                }
                cpu.reg_set(Mode::User, reg::SP, 0x2000);
                mem.w32(0x2000, 0x1008);
                mem.bad = Some(0x5000);
                let (mut by_step, mut step_mem) = (cpu, mem.clone());

                // The caller's loop: runs, and a `step` for what a run leaves to it.
                let mut done = 0;
                while done != budget
                    && done != 2
                    && cpu.reg_get(Mode::User, reg::PC) != end
                    && !mem.faulted()
                {
                    match cpu.run_thumb(&mut mem, end, budget - done) {
                        0 => {
                            cpu.step(&mut mem);
                            done += 1;
                        }
                        ran => done += ran,
                    }
                }
                (0..done).for_each(|_| {
                    by_step.step(&mut step_mem);
                });
                assert!(
                    cpu == by_step && mem == step_mem,
                    "{:#06x}, then {}",
                    setter,
                    name
                );
                // Where the flags are now: an exception moved cpsr to its mode's spsr.
                let mode = cpu.mode();
                let holder = if mode == Mode::System {
                    reg::CPSR
                } else {
                    reg::SPSR
                };
                assert_eq!(
                    cpu.reg_get(mode, holder) >> 28,
                    flags,
                    "{:#06x}, then {}",
                    setter,
                    name
                );
            }
        }
    }

    // Runs of several instructions, where the exhaustive test above runs one: random code in random
    // registers — a third of them pointing into the code, so that stores rewrite it and loads read
    // it — through one `run_thumb` and through as many `step`s. The same registers and memory, and
    // a run that stopped where the caller's loop would have stopped it or `step` has to take over.
    #[test]
    fn a_run_of_many_is_as_many_steps() {
        let mut seed = 0x9e37_79b9_7f4a_7c15u64;
        let mut next = move || {
            seed ^= seed << 13;
            seed ^= seed >> 7;
            seed ^= seed << 17;
            (seed >> 16) as u32
        };
        let (mut ran_in_all, mut rewrote, mut longest) = (0, 0, 0);
        for _ in 0..20_000 {
            let mut mem = Mem::default();
            let mut cpu = Cpu::new();
            for at in (0x2000..0x2040).step_by(2) {
                mem.w16(at, next() as u16);
            }
            let code = mem.clone();
            for reg in 0..15 {
                let value = match next() % 6 {
                    0 | 1 => 0x2000 + (next() & 0x3f),
                    2 => next() & 0xff,
                    3 => 0x8000 + (next() & 0xfff),
                    _ => next(),
                };
                cpu.reg_set(Mode::User, reg, value);
            }
            cpu.reg_set(Mode::User, reg::PC, 0x2000 + (next() & 0x1e));
            cpu.reg_set(
                Mode::User,
                reg::CPSR,
                0x1f | 1 << cpsr::T | next() & 0xf000_0000,
            );
            let end = 0x2000 + (next() & 0x7e);
            let budget = 1 + next() % 48;

            let (mut by_step, mut step_mem) = (cpu, mem.clone());
            let ran = cpu.run_thumb(&mut mem, end, budget);
            for _ in 0..ran {
                let pc = by_step.reg_get(Mode::User, reg::PC);
                assert!(
                    pc != end && pc >= 0x1000 && by_step.thumb_mode() && !step_mem.faulted(),
                    "the run went past a stop"
                );
                assert!(by_step.step(&mut step_mem));
            }
            assert!(
                cpu == by_step && mem == step_mem,
                "after {} instructions",
                ran
            );

            // It stopped for one of the caller's reasons, or on an instruction it leaves to `step` —
            // which `step` then finds as it would have: the flags are in cpsr.
            let pc = cpu.reg_get(Mode::User, reg::PC);
            if ran != budget && pc != end && pc >= 0x1000 && cpu.thumb_mode() && !mem.faulted() {
                assert_eq!(
                    cpu.run_thumb(&mut mem, end, 1),
                    0,
                    "a run that stopped for nothing"
                );
                assert_eq!(cpu.step(&mut mem), by_step.step(&mut step_mem));
                assert!(
                    cpu == by_step && mem == step_mem,
                    "the instruction left to step"
                );
            }
            ran_in_all += ran;
            longest = longest.max(ran);
            rewrote += (0x2000..0x2040).any(|at| mem.load8(at) != code.load8(at)) as u32;
        }
        // The floors keep the test what it says: runs of many, and code rewritten under them.
        assert!(
            ran_in_all > 100_000 && longest >= 40 && rewrote > 1_000,
            "{} instructions in all, the longest run {}, {} programs rewrote their code",
            ran_in_all,
            longest,
            rewrote
        );
    }
}
