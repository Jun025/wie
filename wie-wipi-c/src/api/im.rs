use alloc::{string::String, vec::Vec};

use bytemuck::{Pod, Zeroable};
use encoding_rs::EUC_KR;
use wie_util::{
    Result,
    keypad::{self, MULTITAP_MS, Mode},
    read_generic, write_generic, write_null_terminated_table,
};

use wipi_types::wipic::WIPICWord;

use crate::{
    context::WIPICContext,
    globals::{IM_STATE, INPUT_MODES_PTR},
};

// The order is the mode number `MC_imSetCurrentMode` takes, and only 3 is measured: 30c7bd6fb01b
// sets 3 on its «한글 4자» name prompt, as the Java titles do on theirs (wie-wipi-java
// `InputMethodHandler::MODES`, whose order this follows). ponytail: 0..2 are that table's assumption.
const INPUT_MODES: [&[u8]; 4] = [b"EN/L\0", b"EN/S\0", b"N123\0", b"KO\0"];
const MODES: [Mode; INPUT_MODES.len()] = [Mode::Upper, Mode::Lower, Mode::Digit, Mode::Hangul];

pub async fn get_support_mode_count(_context: &mut dyn WIPICContext) -> Result<i32> {
    tracing::debug!("MC_imGetSurpportModeCount()");
    Ok(INPUT_MODES.len() as i32)
}

pub async fn get_supported_modes(context: &mut dyn WIPICContext) -> Result<WIPICWord> {
    tracing::debug!("MC_imGetSupportedModes()");

    let modes: u32 = read_generic(context, INPUT_MODES_PTR)?;
    if modes != 0 {
        return Ok(modes);
    }

    let table_size = ((INPUT_MODES.len() + 1) * size_of::<u32>()) as u32;
    let strings_size = INPUT_MODES.iter().map(|mode| mode.len() as u32).sum::<u32>();
    let modes = context.alloc_raw(table_size + strings_size)?;
    let mut string_ptr = modes + table_size;
    let mut pointers = [0; INPUT_MODES.len()];
    for (pointer, mode) in pointers.iter_mut().zip(INPUT_MODES) {
        *pointer = string_ptr;
        context.write_bytes(string_ptr, mode)?;
        string_ptr += mode.len() as u32;
    }
    write_null_terminated_table(context, modes, &pointers)?;
    write_generic(context, INPUT_MODES_PTR, modes)?;
    Ok(modes)
}

const KEY_PRESS: i32 = 2; // MH_KEY_PRESSEVENT (docs/reference/WIPIHeader.h)

// The input method's state, in guest globals so each emulator has its own.
#[repr(C)]
#[derive(Clone, Copy, Pod, Zeroable)]
struct ImState {
    mode: u32,
    last_key: u32,
    last_at: u64,
    // The keys of the character still composing (wie_util::keypad tokens), zero-terminated.
    tokens: [u32; 16],
}

pub async fn set_current_mode(context: &mut dyn WIPICContext, mode: i32) -> Result<i32> {
    tracing::debug!("MC_imSetCurrentMode({mode})");

    if !(0..MODES.len() as i32).contains(&mode) {
        return Ok(-1);
    }
    // Changing the mode drops what was composing.
    let state = ImState {
        mode: mode as u32,
        ..Zeroable::zeroed()
    };
    write_generic(context, IM_STATE, state)?;

    Ok(0)
}

pub async fn get_current_mode(context: &mut dyn WIPICContext) -> Result<i32> {
    tracing::debug!("MC_imGetCurrentMode()");

    let state: ImState = read_generic(context, IM_STATE)?;
    Ok(state.mode as i32)
}

// `MC_imHandleInput(key, type, buf1, *size1, buf2, *size2)` — the handset's keypad automaton
// (wie_util::keypad), the same reading as wie-lgt's 0x130: buf1/*size1 is the text this key
// COMMITTED, buf2/*size2 the character still COMPOSING, both EUC-KR. A digit key composes (and
// commits what the composition can no longer change); any other key ends the composition, so what
// was composing comes back committed — 30c7bd6fb01b sends 0x9d on OK, before it deletes on CLR, and
// when a fifth character would not fit (then it drops what comes back). Returns 1 when either
// buffer holds text.
// ponytail: the mode before any MC_imSetCurrentMode is 0 — zeroed state, not a measured default.
pub async fn handle_input(
    context: &mut dyn WIPICContext,
    key: WIPICWord,
    event_type: i32,
    ptr_committed: WIPICWord,
    ptr_committed_size: WIPICWord,
    ptr_composing: WIPICWord,
    ptr_composing_size: WIPICWord,
) -> Result<i32> {
    tracing::debug!(
        "MC_imHandleInput({key:#x}, {event_type}, {ptr_committed:#x}, {ptr_committed_size:#x}, {ptr_composing:#x}, {ptr_composing_size:#x})"
    );

    let mut state: ImState = read_generic(context, IM_STATE)?;
    let mode = MODES[state.mode as usize % MODES.len()];
    let mut tokens: Vec<char> = state.tokens.iter().map_while(|&c| char::from_u32(c).filter(|&c| c != '\0')).collect();
    let key = key as u8; // the header's `char key`

    let (commit, compose) = if event_type != KEY_PRESS {
        (Vec::new(), Vec::new()) // a release or a repeat types nothing
    } else if key.is_ascii_digit() {
        let now = context.system().platform().now().raw();
        let again = state.last_key == key as u32 && now.saturating_sub(state.last_at) < MULTITAP_MS as u64;
        (state.last_key, state.last_at) = (key as u32, now);
        keypad::press(mode, &mut tokens, key - b'0', again);
        keypad::settle(mode, &mut tokens)
    } else {
        state.last_key = 0;
        (keypad::render(mode, &core::mem::take(&mut tokens)), Vec::new())
    };

    state.tokens = [0; 16];
    for (slot, token) in state.tokens.iter_mut().zip(tokens) {
        *slot = token as u32;
    }
    write_generic(context, IM_STATE, state)?;

    let mut written = 0;
    for (buf, size, text) in [
        (ptr_committed, ptr_committed_size, &commit),
        (ptr_composing, ptr_composing_size, &compose),
    ] {
        // On entry each size holds its buffer's (8 at both of 30c7bd6fb01b's call sites).
        let capacity: i32 = read_generic(context, size)?;
        let mut bytes = EUC_KR.encode(&text.iter().collect::<String>().replace('ᆢ', "ㆍㆍ")).0.into_owned();
        bytes.truncate(capacity.max(0) as usize);
        while EUC_KR.decode_without_bom_handling_and_without_replacement(&bytes).is_none() {
            bytes.pop(); // the size cut a 2-byte character in half
        }
        context.write_bytes(buf, &bytes)?;
        write_generic(context, size, bytes.len() as i32)?;
        written += bytes.len();
    }

    Ok(i32::from(written > 0))
}

#[cfg(test)]
mod tests {
    use wie_util::{Result, read_null_terminated_string_bytes, read_null_terminated_table};

    use crate::context::test::TestContext;

    use super::{get_support_mode_count, get_supported_modes};

    #[futures_test::test]
    async fn input_mode_queries_reuse_valid_guest_strings() -> Result<()> {
        let mut context = TestContext::new();
        let count = get_support_mode_count(&mut context).await?;
        let modes = get_supported_modes(&mut context).await?;
        let pointers = read_null_terminated_table(&context, modes)?;
        let expected = [b"EN/L".as_slice(), b"EN/S", b"N123", b"KO"];
        assert_eq!(count, expected.len() as i32);
        assert_eq!(pointers.len(), expected.len());
        for (pointer, name) in pointers.into_iter().zip(expected) {
            assert_eq!(read_null_terminated_string_bytes(&context, pointer)?, name);
        }
        assert_eq!(get_supported_modes(&mut context).await?, modes);
        Ok(())
    }
}
