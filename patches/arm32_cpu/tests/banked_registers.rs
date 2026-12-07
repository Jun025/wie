//! wie patch (README.md, change 3): `slot` sits at four places in `src/reg.rs`. `RegFile::get` and
//! `set` are held by wie-core-arm's SVC tests; the other two — `Index` and `IndexMut`, what every
//! instruction's `self.reg[r]` goes through — had no test in a mode whose bank is not the user one.
//! wie runs guest code in System mode (bank 0), so a `slot(0, idx)` there passes everything else.

use arm32_cpu::{reg, Cpu, ExampleMem, Memory, Mode};

#[test]
fn an_instruction_in_a_banked_mode_reads_and_writes_that_mode_s_registers() {
    const SYSTEM: u32 = 0xdf;
    const WRITTEN: u32 = 0x600d_f00d;
    let banks = [
        (Mode::User, 0x10u32),
        (Mode::Fiq, 0x11),
        (Mode::Irq, 0x12),
        (Mode::Supervisor, 0x13),
        (Mode::Abort, 0x17),
        (Mode::Undefined, 0x1b),
    ];
    for &(mode, bits) in &banks[1..] {
        for r in 8..=reg::LR {
            let mut memory = ExampleMem::new();
            let program = [
                0xe121_f000,                        // msr cpsr_c, r0 — into `mode`
                0xe1a0_0001 | (u32::from(r) << 12), // mov rN, r1
                0xe1a0_2000 | u32::from(r),         // mov r2, rN
                0xe121_f003,                        // msr cpsr_c, r3 — back to System
                0xe1a0_4000 | u32::from(r),         // mov r4, rN
            ];
            for (i, &instruction) in program.iter().enumerate() {
                memory.w32(i as u32 * 4, instruction);
            }

            let mut cpu = Cpu::new();
            cpu.reg_set(Mode::User, reg::CPSR, SYSTEM);
            // Every bank's copy starts out different, so a read or a write that lands in the wrong
            // one shows.
            for (bank, &(owner, _)) in banks.iter().enumerate() {
                for n in 8..=reg::LR {
                    cpu.reg_set(owner, n, 0xb000_0000 | (bank as u32) << 8 | u32::from(n));
                }
            }
            cpu.reg_set(Mode::User, 0, 0xc0 | bits);
            cpu.reg_set(Mode::User, 1, WRITTEN);
            cpu.reg_set(Mode::User, 3, SYSTEM);

            // r8–r12 are FIQ's alone; SP and LR are every exception mode's.
            let banked = r >= reg::SP || mode == Mode::Fiq;
            let user_s = cpu.reg_get(Mode::User, r);
            let mut expected = cpu;
            expected.reg_set(mode, r, WRITTEN);
            expected.reg_set(Mode::User, 2, WRITTEN);
            expected.reg_set(Mode::User, 4, if banked { user_s } else { WRITTEN });
            expected.reg_set(Mode::User, reg::PC, 20);

            for _ in &program {
                assert!(cpu.step(&mut memory));
            }
            assert_eq!(cpu, expected, "{:?} r{}", mode, r);
        }
    }
}
