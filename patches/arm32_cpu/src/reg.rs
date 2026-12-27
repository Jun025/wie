//! Register identifiers.

use std::ops::{Index, IndexMut};

use log::*;

use crate::mode::Mode;
use crate::util::bit::BitUtilExt;

pub type Reg = u8;

const NUM_RGSR: usize = 37;

/// Stack Pointer (R13)
pub const SP: Reg = 13;
/// Link Register (R14)
pub const LR: Reg = 14;
/// Program Counter (R15)
pub const PC: Reg = 15;
/// Current Program Status Register
pub const CPSR: Reg = 16;
/// Saved Program Status Register
pub const SPSR: Reg = 17;

pub(crate) mod cpsr {
    use super::Reg;

    pub const N: Reg = 31;
    pub const Z: Reg = 30;
    pub const C: Reg = 29;
    pub const V: Reg = 28;

    pub const T: Reg = 5;
}

#[rustfmt::skip]
const REG_MAP: [[usize; 18]; 6] = [
    [0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 16],   // user
    [0, 1, 2, 3, 4, 5, 6, 7, 17, 18, 19, 20, 21, 22, 23, 15, 16, 24], // fiq
    [0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 25, 26, 15, 16, 27],   // irq
    [0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 28, 29, 15, 16, 30],   // supervisor
    [0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 31, 32, 15, 16, 33],   // abort
    [0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 34, 35, 15, 16, 36],   // undefined
];

// wie patch: r0–r7, PC and CPSR have one slot whatever the bank, and that slot is the register's own
// number — the rows of REG_MAP differ only in columns 8..=14 and 17. Asking the table for them cost
// two loads and a bounds check per access, and a Thumb instruction makes six such accesses to PC and
// CPSR alone, before its operands (docs/report/0575 §3 · 0634 §3).
// `the_slot_of_every_register_is_the_table_s` holds this to the table.
#[inline(always)]
fn slot(bank: usize, reg: Reg) -> usize {
    let reg = reg as usize;
    if reg < 8 || reg == PC as usize || reg == CPSR as usize {
        reg
    } else {
        REG_MAP[bank][reg]
    }
}

#[derive(Copy, Clone)]
pub(crate) struct RegFile {
    reg: [u32; NUM_RGSR],
    bank: usize,
}

impl PartialEq for RegFile {
    fn eq(&self, other: &Self) -> bool {
        self.reg[..] == other.reg[..] && self.bank == other.bank
    }
}

impl Eq for RegFile {}

// This is pretty jank, due to the way registers are stored
// It could use some improvement.
impl std::fmt::Debug for RegFile {
    fn fmt(&self, fmt: &mut std::fmt::Formatter) -> std::fmt::Result {
        let mut builder = fmt.debug_struct("RegFile");
        builder.field("cur_bank", &self.bank);
        for (bank, map) in REG_MAP.iter().enumerate() {
            let mut regs = Vec::new();
            for (i, reg) in map.iter().copied().enumerate() {
                match i as u8 {
                    SP => regs.push(("SP".to_string(), self.reg[reg])),
                    LR => regs.push(("LR".to_string(), self.reg[reg])),
                    PC => regs.push(("PC".to_string(), self.reg[reg])),
                    CPSR => regs.push(("CPSR".to_string(), self.reg[reg])),
                    SPSR => regs.push(("SPSR".to_string(), self.reg[reg])),
                    _ => regs.push((format!("r{}", i), self.reg[reg])),
                };
            }
            builder.field(
                match bank {
                    0 => "user       ",
                    1 => "fiq        ",
                    2 => "irq        ",
                    3 => "supervisor ",
                    4 => "abort      ",
                    5 => "undefined  ",
                    _ => unreachable!(),
                },
                &format!("{:08x?}", regs).replace("\"", ""),
            );
        }
        builder.finish()
    }
}

impl RegFile {
    pub fn new_empty() -> RegFile {
        RegFile {
            reg: [0; NUM_RGSR],
            bank: 0,
        }
    }

    #[inline]
    pub fn mode(&self) -> Mode {
        // `expect` should never be fired, as mode bits are checked to be valid when
        // setting the CPSR value.
        Mode::from_bits(self.reg[CPSR as usize].extract(0, 5) as u8)
            .expect("CPSR contained invalid mode bits")
    }

    #[inline]
    pub fn update_bank(&mut self) {
        self.bank = self.mode().reg_bank();
    }

    #[inline]
    pub fn set(&mut self, bank: usize, reg: Reg, mut val: u32) {
        if reg == CPSR {
            let bits = val.extract(0, 5) as u8;
            let mode = Mode::from_bits(bits);
            if mode.is_none() {
                // Switching to an invalid mode leads to unpredictable behavior.
                //
                // Panicking here would be unnecessarily harsh, as the error is
                // originating from emulated code, which the end-user might not
                // have written themselves.
                //
                // Instead, we take a page out of QEMU's book and simply leave
                // the mode bits unchanged, while logging an error.
                error!(
                    "Attempted to write to CPSR with invalid mode bits: {:#x}",
                    bits
                );

                let oldval = self.reg[CPSR as usize];
                val = (val & !0x1f) | (oldval & 0x1f);
            }
        }

        self.reg[slot(bank, reg)] = val;
        if reg == CPSR {
            self.update_bank()
        }
    }

    /// wie patch: every slot at once, while the bank is the user/system one — there a register's
    /// slot is its own number (`REG_MAP` row 0), which is what `Cpu::run_thumb` indexes by.
    /// `the_user_bank_is_indexed_by_register_number` holds that row to it.
    #[inline]
    pub fn user_bank(&mut self) -> Option<&mut [u32; NUM_RGSR]> {
        if self.bank == 0 {
            Some(&mut self.reg)
        } else {
            None
        }
    }

    #[inline]
    pub fn get(&self, bank: usize, reg: Reg) -> u32 {
        self.reg[slot(bank, reg)]
    }
}

impl Index<Reg> for RegFile {
    type Output = u32;
    #[inline]
    fn index(&self, idx: Reg) -> &u32 {
        &self.reg[slot(self.bank, idx)]
    }
}

impl IndexMut<Reg> for RegFile {
    #[inline]
    fn index_mut(&mut self, idx: Reg) -> &mut u32 {
        &mut self.reg[slot(self.bank, idx)]
    }
}

#[cfg(test)]
mod test {
    use super::*;

    // wie patch: `Cpu::run_thumb` indexes the user/system bank by register number.
    #[test]
    fn the_user_bank_is_indexed_by_register_number() {
        for reg in 0..=CPSR {
            assert_eq!(REG_MAP[0][reg as usize], reg as usize);
        }
        let mut file = RegFile::new_empty();
        assert!(file.user_bank().is_some());
        file.set(0, CPSR, 0x13); // supervisor
        assert!(file.user_bank().is_none());
        file.set(0, CPSR, 0x1f); // system shares the user bank
        assert!(file.user_bank().is_some());
    }

    // wie patch: `slot` answers for r0–r7, PC and CPSR without the table; this holds it to the table.
    #[test]
    fn the_slot_of_every_register_is_the_table_s() {
        for (bank, row) in REG_MAP.iter().enumerate() {
            for (reg, &expected) in row.iter().enumerate() {
                assert_eq!(
                    slot(bank, reg as Reg),
                    expected,
                    "bank {} register {}",
                    bank,
                    reg
                );
            }
        }
    }
}
