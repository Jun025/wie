//! LG's handset API (`mmpp.*`) — what a title written for an LG phone's own MIDP reaches for beside MIDP itself:
//! the backlight, the vibrator, the phone's properties, a sound player, and a `Graphics` that blends.
//!
//! No handset document is in the repository. The class and method names are those of the `mmpp` package in the
//! ez-i emulator's jar (`game_lab/vendor_sdk`, read with `javap -p`); what a method does follows it where it does
//! anything, and is said beside the method where this differs.
pub mod media;
pub mod microedition;
pub mod phone;
