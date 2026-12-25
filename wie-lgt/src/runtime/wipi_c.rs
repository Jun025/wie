use alloc::{
    boxed::Box,
    collections::BTreeMap,
    string::{String, ToString},
    vec,
    vec::Vec,
};

mod context;
// ★slice D (orchestrator decision ⒝, 2026-09-16): upstream's LGT-specific graphics
// implementation (1,095 lines) is KEPT IN THE TREE but NOT WIRED — every graphics SVC
// below but one routes to the shared `wie_wipi_c::api::graphics` instead. Wiring it makes
// `keydraw_lgt` FAIL (measured 3/3, slice A) because it hands the guest a different
// record ABI (`LgtFramebuffer`, 16B, no `buf`) than the guest SDK reads
// (`WIPICFramebuffer`, 20B, pixel pointer at +16). This is a DEFERRAL, not a rejection:
// re-wiring is the same 27 lines, in reverse. See docs/upstream-realign-p3-slices.md §D.
// The framebuffer record is not the only one: the graphics CONTEXT record is a second
// axis. Handing the guest only the LGT context (`LgtGraphicsContext`, 56B, via an adapter
// on `InitContext`/`SetContext`) while keeping the shared framebuffer also fails
// `keydraw_lgt` with the same `Undefined instruction` in `CletWrapperCard.paint`
// (docs/report/0262 §3) — the fixture SDK reads the shared 48B context layout directly.
// So re-wiring swaps two record ABIs, not one.
//
// The one exception is `GetFramebufferBpp` (2026-09-25): its argument is not a
// framebuffer handle — the native accessor ignores it and the local one does too — so the
// shared accessor, which reads it as a `WIPICFramebuffer`, answered garbage and 하이브리드
// drew 500 uniform frames. It touches no record the fixture SDK reads (`keydraw_lgt` PASS
// 27/27 keys either way). Held by `wipic_framebuffer_bpp_ignores_its_argument`.
//
// `InitContext`/`SetContext` (2026-09-26) are not exceptions to the record choice: they
// still hand out the shared record, and only add the three native fields a title reads
// directly (foreground/background/alpha) in slots no shared reader draws with — see
// `graphics::init_shared_context`. Held by `wipic_context_keeps_native_foreground_and_alpha`.
//
// "NOT WIRED" scopes to those 27 SVCs ONLY — the module is still entered from two other
// places, so do not read it as unreachable: `clet_register` below calls
// `graphics::{init_process_state, set_use_annunciator}`, and `init.rs` routes
// `InitSvcId::SetDisplayProperty` to `graphics::set_display_property`. Measured
// 2026-09-16: 45 of the 57 top-level items are dead (that is what the `allow` below
// suppresses; removing it yields exactly those 45 warnings) and 12 are live — 42 and 15
// since the BPP row above (`get_framebuffer_bpp`, `state`, `FRAMEBUFFER_DEPTH`). Of the
// three live fns, two RUN on every LGT boot — a `panic!` in `init_process_state`
// (:70-98) or `set_use_annunciator` (:152-157) turns `keydraw_lgt` and `helloworld_lgt`
// into FAIL/paints 0; the same probe in `set_display_property` (:121-150) leaves both
// PASS, so that SVC is reachable but no fixture triggers it. Re-measured 2026-09-17:
// still true of the fixtures — the gap is now held by a unit test instead
// (`display_property_svc_reaches_graphics_through_the_import_table`), which resolves
// `(0x1f8, 0x16)` through the import table and executes the SVC stub, so both wiring
// hops go red if either is changed. A guest fixture would still add what that cannot:
// evidence that a real LGT title calls this SVC at all.
//
// What the gates DO hold: `allow(dead_code)` silences a lint, not compilation, so all
// 1,095 lines are type-checked by all four gates — this cannot rot into a build error
// unnoticed. What they do NOT hold is BEHAVIOUR: the 42 dead items are executed by
// nothing, so a semantic drift in them is silent until the 27 lines are re-wired.
#[allow(dead_code)]
pub(super) mod graphics;

use jvm::{Jvm, Result as JvmResult, runtime::JavaLangString};
use wipi_types::lgt::CletFunctions;
use wipi_types::wipic::{WIPICFramebuffer, WIPICImage, WIPICIndirectPtr, WIPICWord};

use encoding_rs::EUC_KR;
use spin::Mutex;
use wie_backend::{
    System,
    canvas::{FONT_SIZE, PixelType, Rgb565Pixel, VecImageBuffer},
};
use wie_core_arm::{ArmCore, EmulatedFunction, EmulatedFunctionParam, ResultWriter, SvcId};
use wie_jvm_support::JvmSupport;
use wie_util::keypad::{self, MULTITAP_MS, Mode};
use wie_util::{Result, read_generic, write_generic, write_null_terminated_string_bytes, write_null_terminated_table};
use wie_wipi_c::{
    MethodImpl, WIPICContext, WIPICMethodBody, WIPICResult,
    api::{fork_database, graphics as shared_graphics, kernel, media, misc, net, serial, term_res, uic},
};

use context::LgtWIPICContext;

use crate::runtime::{SVC_CATEGORY_WIPIC, globals::TIME_VALUE_PTR, svc_ids::WIPICSvcId};

struct WIPICMethodResult {
    result: WIPICResult,
}

impl ResultWriter<WIPICMethodResult> for WIPICMethodResult {
    fn write(self, core: &mut ArmCore, next_pc: u32) -> Result<()> {
        core.write_return_value(&self.result.results)?;
        core.set_next_pc(next_pc)?;

        Ok(())
    }
}

struct CMethodProxy {
    context: LgtWIPICContext,
    body: WIPICMethodBody,
}

async fn handle_wipic_svc(core: &mut ArmCore, (system, jvm): &mut (System, Jvm), id: SvcId) -> Result<()> {
    // upstream #1542: Java temporaries a call makes (resource-name strings …) go when it returns.
    let _frame = jvm.push_native_frame(&[]);
    let wipic_context = LgtWIPICContext::new(core.clone(), system.clone(), jvm.clone());
    let (_, lr) = core.read_pc_lr()?;
    // An unmapped id names its arguments and the guest return address, so the next round can read
    // the call site instead of re-running the title under a debugger to learn what was passed.
    let svc = WIPICSvcId::try_from(id).map_err(|_| {
        let [r0, r1, r2, r3] = [0, 1, 2, 3].map(|i| u32::get(core, i));
        wie_util::WieError::FatalError(alloc::format!(
            "Unknown LGT WIPIC SVC id {} (r0={r0:#x} r1={r1:#x} r2={r2:#x} r3={r3:#x} lr={lr:#x})",
            id.0
        ))
    })?;
    let method = match svc {
        WIPICSvcId::CletRegister => {
            return EmulatedFunction::call(&clet_register, core, &mut (system.clone(), jvm.clone()))
                .await?
                .write(core, lr);
        }
        WIPICSvcId::GetFramebufferPointer => wie_wipi_c::api::graphics::get_framebuffer_pointer.into_body(),
        WIPICSvcId::GetFramebufferWidth => wie_wipi_c::api::graphics::get_framebuffer_width.into_body(),
        WIPICSvcId::GetFramebufferHeight => wie_wipi_c::api::graphics::get_framebuffer_height.into_body(),
        WIPICSvcId::GetFramebufferBpl => wie_wipi_c::api::graphics::get_framebuffer_bpl.into_body(),
        WIPICSvcId::GetFramebufferBpp => graphics::get_framebuffer_bpp.into_body(),
        WIPICSvcId::Printk => kernel::printk.into_body(),
        WIPICSvcId::Sprintk => kernel::sprintk.into_body(),
        WIPICSvcId::TerminateProgram => terminate_program.into_body(),
        WIPICSvcId::Unk1 => unk1.into_body(),
        WIPICSvcId::Exit => kernel::exit.into_body(),
        WIPICSvcId::GetProgramName => kernel::get_program_name.into_body(),
        WIPICSvcId::Alloc => kernel::alloc.into_body(),
        WIPICSvcId::Calloc => kernel::calloc.into_body(),
        WIPICSvcId::Free => kernel::free.into_body(),
        WIPICSvcId::GetTotalMemory => get_memory.into_body(),
        WIPICSvcId::GetFreeMemory => get_memory.into_body(),
        WIPICSvcId::DefTimer => kernel::def_timer.into_body(),
        WIPICSvcId::SetTimer => kernel::set_timer.into_body(),
        WIPICSvcId::UnsetTimer => kernel::unset_timer.into_body(),
        WIPICSvcId::CurrentTime => kernel::current_time.into_body(),
        WIPICSvcId::GetSystemProperty => kernel::get_system_property.into_body(),
        WIPICSvcId::SetSystemProperty => kernel::set_system_property.into_body(),
        WIPICSvcId::GetResourceId => kernel::get_resource_id.into_body(),
        WIPICSvcId::GetResource => kernel::get_resource.into_body(),
        WIPICSvcId::Unk2 => unk2.into_body(),
        WIPICSvcId::GetImageProperty => wie_wipi_c::api::graphics::get_image_property.into_body(),
        WIPICSvcId::GetImageFramebuffer => wie_wipi_c::api::graphics::get_image_framebuffer.into_body(),
        WIPICSvcId::GetScreenFramebuffer => get_screen_framebuffer.into_body(),
        WIPICSvcId::DestroyOffscreenFramebuffer => wie_wipi_c::api::graphics::destroy_offscreen_framebuffer.into_body(),
        WIPICSvcId::CreateOffscreenFramebuffer => wie_wipi_c::api::graphics::create_offscreen_framebuffer.into_body(),
        WIPICSvcId::InitContext => graphics::init_shared_context.into_body(),
        WIPICSvcId::SetContext => graphics::set_shared_context.into_body(),
        WIPICSvcId::GetContext => wie_wipi_c::api::graphics::get_context.into_body(),
        WIPICSvcId::PutPixel => wie_wipi_c::api::graphics::put_pixel.into_body(),
        WIPICSvcId::DrawLine => wie_wipi_c::api::graphics::draw_line.into_body(),
        WIPICSvcId::DrawRect => wie_wipi_c::api::graphics::draw_rect.into_body(),
        WIPICSvcId::FillRect => wie_wipi_c::api::graphics::fill_rect.into_body(),
        WIPICSvcId::CopyFrameBuffer => graphics::copy_frame_buffer_with_pixel_op.into_body(),
        WIPICSvcId::DrawImage => graphics::draw_image_with_pixel_op.into_body(),
        WIPICSvcId::CopyArea => wie_wipi_c::api::graphics::copy_area.into_body(),
        WIPICSvcId::DrawArc => wie_wipi_c::api::graphics::draw_arc.into_body(),
        WIPICSvcId::FillArc => wie_wipi_c::api::graphics::fill_arc.into_body(),
        WIPICSvcId::DrawString => draw_string.into_body(),
        WIPICSvcId::GetRgbPixels => wie_wipi_c::api::graphics::get_rgb_pixels.into_body(),
        WIPICSvcId::SetRgbPixels => wie_wipi_c::api::graphics::set_rgb_pixels.into_body(),
        WIPICSvcId::FlushLcd => flush_lcd.into_body(),
        WIPICSvcId::GetPixelFromRgb => shared_graphics::get_pixel_from_rgb.into_body(),
        WIPICSvcId::GetRgbFromPixel => shared_graphics::get_rgb_from_pixel.into_body(),
        WIPICSvcId::GetDisplayInfo => wie_wipi_c::api::graphics::get_display_info.into_body(),
        WIPICSvcId::Repaint => shared_graphics::repaint.into_body(),
        WIPICSvcId::GetFont => shared_graphics::get_font.into_body(),
        WIPICSvcId::GetFontHeight => shared_graphics::get_font_height.into_body(),
        WIPICSvcId::GetFontAscent => shared_graphics::get_font_ascent.into_body(),
        WIPICSvcId::GetFontDescent => shared_graphics::get_font_descent.into_body(),
        WIPICSvcId::GetStringWidth => shared_graphics::get_string_width.into_body(),
        WIPICSvcId::CreateImage => create_image.into_body(),
        WIPICSvcId::Unk0 => unk0.into_body(),
        // `0xee` takes `(id, type, param1, param2)` — the `MC_grpPostEvent` shape — and the event
        // comes back through the clet's event handler. Measured on an LGT title whose first-run
        // auth notice posts `(0, 0x5001, 2, 0)` on its key: as a stub returning 0 the event never
        // arrived and the title sat on a white screen for the whole run; delivered, it goes on to
        // the title screen. Nine more titles post `0xa600` once at boot. Not the KTF slot order:
        // LGT has one more entry after `DrawImage`, so KTF's 36 lands at 0xed here, and the
        // argument shape — not the index — is what names it.
        WIPICSvcId::PostEvent => wie_wipi_c::api::graphics::post_event.into_body(),
        // `0xf0` is `(dst framebuffer, xs, ys, n)` with the two arrays side by side on the stack —
        // a polygon. One LGT title calls it with n = 4 right after setting the foreground pixel;
        // with no row the first call was a fatal «Unknown LGT WIPIC SVC id 240» mid-play.
        // Outline vs fill is unresolved: it may be `MC_grpFillPolygon` — the screen did not tell
        // them apart, and the index model leaves either open. The current implementation draws the outline.
        WIPICSvcId::DrawPolygon => wie_wipi_c::api::graphics::draw_polygon.into_body(),
        WIPICSvcId::ImGetSupportModeCount => im_get_support_mode_count.into_body(),
        WIPICSvcId::ImGetSupportedModes => im_get_supported_modes.into_body(),
        // The input method keeps state per emulator (mode, the keys being composed), so these three
        // take the core — its id keys `IM_STATE` — rather than a `WIPICContext`.
        WIPICSvcId::ImSetCurrentMode => {
            return EmulatedFunction::call(&im_set_current_mode, core, &mut (system.clone(), jvm.clone()))
                .await?
                .write(core, lr);
        }
        WIPICSvcId::ImGetCurrentMode => {
            return EmulatedFunction::call(&im_get_current_mode, core, &mut (system.clone(), jvm.clone()))
                .await?
                .write(core, lr);
        }
        WIPICSvcId::ImHandleInput => {
            return EmulatedFunction::call(&im_handle_input, core, &mut (system.clone(), jvm.clone()))
                .await?
                .write(core, lr);
        }
        WIPICSvcId::TimeNow => time_now.into_body(),
        WIPICSvcId::TimeComponent => time_component.into_body(),
        WIPICSvcId::TimeConvert => time_convert.into_body(),
        WIPICSvcId::TimeToTm => time_to_tm.into_body(),
        WIPICSvcId::DateTimeToTm => time_to_tm.into_body(),
        WIPICSvcId::UicConfigure => uic_configure.into_body(),
        WIPICSvcId::UicSetEnable => uic_set_enable.into_body(),
        WIPICSvcId::UicInsertText => uic_insert_text.into_body(),
        WIPICSvcId::UicSetMaxTextSize => uic_set_max_text_size.into_body(),
        WIPICSvcId::Htonl | WIPICSvcId::Ntohl => swap32.into_body(),
        WIPICSvcId::Htons | WIPICSvcId::Ntohs => swap16.into_body(),
        WIPICSvcId::InetAddr => wie_wipi_c::api::util::inet_addr.into_body(),
        WIPICSvcId::OpenDatabase => fork_database::open_database_lgt.into_body(),
        WIPICSvcId::ReadRecordSingle => fork_database::stream_read.into_body(),
        WIPICSvcId::WriteRecordSingle => fork_database::stream_write.into_body(),
        WIPICSvcId::CloseDatabase => fork_database::close_database.into_body(),
        WIPICSvcId::Unk12 => fork_database::seek_record_single.into_body(),
        WIPICSvcId::Unk9 => fork_database::list_record_info.into_body(),
        WIPICSvcId::DeleteRecord => fork_database::delete_database.into_body(),
        WIPICSvcId::ListRecord => fork_database::list_record.into_body(),
        WIPICSvcId::UpdateRecord => fork_database::update_record.into_body(),
        WIPICSvcId::SelectRecord => fork_database::select_record.into_body(),
        WIPICSvcId::ListDirectory => list_directory.into_body(),
        WIPICSvcId::ListDatabases => fork_database::list_databases.into_body(),
        WIPICSvcId::Unk8 => fork_database::exists_database.into_body(),
        WIPICSvcId::Connect => net::connect.into_body(),
        WIPICSvcId::Close => net::close.into_body(),
        WIPICSvcId::Socket | WIPICSvcId::SocketAlt => net::socket.into_body(),
        WIPICSvcId::SocketConnect => net::socket_connect.into_body(),
        WIPICSvcId::SocketWrite => net::socket_write.into_body(),
        WIPICSvcId::SocketRead => net::socket_read.into_body(),
        WIPICSvcId::SetReadCb => net::set_read_cb.into_body(),
        WIPICSvcId::SetWriteCb => net::set_write_cb.into_body(),
        WIPICSvcId::SocketClose => net::socket_close.into_body(),
        WIPICSvcId::ClipCreate => media::clip_create.into_body(),
        WIPICSvcId::ClipFree => media::clip_free.into_body(),
        WIPICSvcId::ClipPutData => media::clip_put_data.into_body(),
        WIPICSvcId::Unk15 => unk15.into_body(),
        WIPICSvcId::ClipGetVolume => media::clip_get_volume.into_body(),
        WIPICSvcId::ClipSetVolume => media::clip_set_volume.into_body(),
        WIPICSvcId::Play => media::play.into_body(),
        WIPICSvcId::Pause => media::pause.into_body(),
        WIPICSvcId::Resume => media::resume.into_body(),
        WIPICSvcId::Stop => media::stop.into_body(),
        WIPICSvcId::Unk5 => unk5.into_body(),
        WIPICSvcId::Vibrator => media::vibrator.into_body(),
        WIPICSvcId::Unk14 => unk14.into_body(),
        WIPICSvcId::ClipAllocPlayer => media::clip_alloc_player.into_body(),
        WIPICSvcId::ClipFreePlayer => media::clip_free_player.into_body(),
        WIPICSvcId::Unk10 => unk10.into_body(),
        WIPICSvcId::SetMuteState => media::set_mute_state.into_body(),
        WIPICSvcId::GetMuteState => media::get_mute_state.into_body(),
        WIPICSvcId::BackLight => misc::back_light.into_body(),
        WIPICSvcId::Unk16 => unk16.into_body(),
        WIPICSvcId::ListDataStores => list_data_stores.into_body(),
        // Ids only upstream maps (`svc_ids.rs`): its shared bodies, as upstream wires them.
        WIPICSvcId::Execute => kernel::execute.into_body(),
        WIPICSvcId::GetAccessLevel => kernel::get_access_level.into_body(),
        WIPICSvcId::EncodeImage => shared_graphics::encode_image.into_body(),
        WIPICSvcId::SerialOpen => serial::open.into_body(),
        WIPICSvcId::SerialWrite => serial::write.into_body(),
        WIPICSvcId::SerialSetWriteCallback => serial::set_write_callback.into_body(),
        WIPICSvcId::SerialClose => serial::close.into_body(),
        WIPICSvcId::UicPaint => uic::paint.into_body(),
        WIPICSvcId::UicHandleEvent => uic::handle_event.into_body(),
        WIPICSvcId::UicSetFgColor => uic::set_fg_color.into_body(),
        WIPICSvcId::UicSetBgColor => uic::set_bg_color.into_body(),
        WIPICSvcId::UicSetLabelAlignment => uic::set_label_alignment.into_body(),
        WIPICSvcId::UicDeleteText => uic::delete_text.into_body(),
        WIPICSvcId::UicGetTextSize => uic::get_text_size.into_body(),
        WIPICSvcId::UicGetText => uic::get_text.into_body(),
        WIPICSvcId::TermResGetCount => term_res::get_count.into_body(),
        WIPICSvcId::TermResGetList => term_res::get_list.into_body(),
        WIPICSvcId::TermResGetFormat => term_res::get_format.into_body(),
        WIPICSvcId::TermResGetSize => term_res::get_size.into_body(),
        WIPICSvcId::TermResGetUiName => term_res::get_ui_name.into_body(),
        WIPICSvcId::GetVolume => media::get_volume.into_body(),
    };

    EmulatedFunction::call(
        &CMethodProxy {
            context: wipic_context,
            body: method,
        },
        core,
        &mut (),
    )
    .await?
    .write(core, lr)
}

#[async_trait::async_trait]
impl EmulatedFunction<(), WIPICMethodResult, ()> for CMethodProxy {
    async fn call(&self, core: &mut ArmCore, _: &mut ()) -> Result<WIPICMethodResult> {
        let a0 = u32::get(core, 0);
        let a1 = u32::get(core, 1);
        let a2 = u32::get(core, 2);
        let a3 = u32::get(core, 3);
        let a4 = u32::get(core, 4);
        let a5 = u32::get(core, 5);
        let a6 = u32::get(core, 6);
        let a7 = u32::get(core, 7);
        let a8 = u32::get(core, 8);

        let result = self
            .body
            .call(&mut self.context.clone(), vec![a0, a1, a2, a3, a4, a5, a6, a7, a8].into_boxed_slice())
            .await?;

        Ok(WIPICMethodResult { result })
    }
}

pub fn register_wipic_svc_handler(core: &mut ArmCore, system: &System, jvm: &Jvm) -> Result<()> {
    core.register_svc_handler(SVC_CATEGORY_WIPIC, handle_wipic_svc, &(system.clone(), jvm.clone()))
}

async fn clet_register(core: &mut ArmCore, (system, jvm): &mut (System, Jvm), function_table: u32, a1: u32) -> Result<()> {
    tracing::debug!("clet_register({function_table:#x}, {a1:#x})");

    let (screen_width, screen_height) = {
        let screen = system.platform().screen();
        (screen.width(), screen.height())
    };
    graphics::init_process_state(core, screen_width, screen_height)?;
    graphics::set_use_annunciator(core, a1)?;
    let functions: CletFunctions = read_generic(core, function_table)?;

    jvm.put_static_field("net/wie/CletWrapper", "startClet", "I", functions.start_clet as i32)
        .await
        .unwrap();
    jvm.put_static_field("net/wie/CletWrapper", "pauseClet", "I", functions.pause_clet as i32)
        .await
        .unwrap();
    jvm.put_static_field("net/wie/CletWrapper", "resumeClet", "I", functions.resume_clet as i32)
        .await
        .unwrap();
    jvm.put_static_field("net/wie/CletWrapper", "destroyClet", "I", functions.destroy_clet as i32)
        .await
        .unwrap();
    jvm.put_static_field("net/wie/CletWrapper", "paintClet", "I", functions.paint_clet as i32)
        .await
        .unwrap();
    jvm.put_static_field("net/wie/CletWrapper", "handleCletEvent", "I", functions.handle_clet_event as i32)
        .await
        .unwrap();

    let main_class_name = JavaLangString::from_rust_string(jvm, "net/wie/CletWrapper").await.unwrap();
    let mut args_array = jvm.instantiate_array("Ljava/lang/String;", 1).await.unwrap();
    jvm.store_array(&mut args_array, 0, vec![main_class_name]).await.unwrap();

    let result: JvmResult<()> = jvm
        .invoke_static("org/kwis/msp/lcdui/Main", "main", "([Ljava/lang/String;)V", (args_array,))
        .await;

    if let Err(x) = result {
        return Err(JvmSupport::to_wie_err(jvm, x).await);
    }

    Ok(())
}

// LGT titles draw a soft-key bar BELOW the screen height they are told: `fe76e641bb3d` sizes its
// canvas `height + 24` by this exact width table (binary.mod 0x289c4), and `1eaa92092bee` blits
// down to row 343 of a 320-row screen. Without the rows that write lands on the next heap block's
// header and the allocator later fails with ~127MB free (docs/report/0392 §4, 0402).
fn softkey_rows(width: u32) -> u32 {
    match width {
        120 | 128 => 14,
        176 => 20,
        240 | 320 => 24,
        _ => 0,
    }
}

async fn get_screen_framebuffer(context: &mut dyn WIPICContext, a0: u32) -> Result<WIPICIndirectPtr> {
    let width = context.system().platform().screen().width();
    wie_wipi_c::api::graphics::screen_framebuffer(context, a0, softkey_rows(width))
}

// `MC_grpFlushLcd`, presenting the screen framebuffer from `graphics::screen_present_row` down.
async fn flush_lcd(
    context: &mut dyn WIPICContext,
    i: WIPICWord,
    framebuffer: WIPICIndirectPtr,
    x: WIPICWord,
    y: WIPICWord,
    w: WIPICWord,
    h: WIPICWord,
) -> Result<()> {
    if framebuffer.0 == shared_graphics::screen_framebuffer_handle(context)? {
        let fb: WIPICFramebuffer = read_generic(context, context.data_ptr(framebuffer)?)?;
        let width = context.system().platform().screen().width();
        let row = graphics::screen_present_row(context, &fb, softkey_rows(width))?;
        if row != 0 {
            tracing::debug!("MC_grpFlushLcd({i:#x}, {:#x}, ...) from row {row}", framebuffer.0);
            // the screen framebuffer is always 16bpp (`FRAMEBUFFER_DEPTH`)
            let mut pixels = vec![0u16; (fb.width * fb.height) as usize];
            context.read_bytes(context.data_ptr(fb.buf)? + row * fb.bpl, bytemuck::cast_slice_mut(&mut pixels))?;
            let image = VecImageBuffer::<Rgb565Pixel>::from_raw(fb.width, fb.height, pixels);
            context.system().platform().screen().paint(&image);
            return Ok(());
        }
    }

    shared_graphics::flush_lcd(context, i, framebuffer, x, y, w, h).await
}

/// A clet's `y` is the top of the text; the shared `draw_string` reads it as the baseline, which is
/// what a KTF title passes (one draws its bottom label at 314 of 320 rows — only a baseline fits).
/// 1045007289d8 puts a label in its 19-row button at `button.y + 4` — where the top of a 12-row font
/// goes to be centred. Read as a baseline, every string of the title sat an ascent too high, across
/// the top edge of its box. `FONT_SIZE` is that ascent: what `primitives::draw_text` takes off again.
async fn draw_string(
    context: &mut dyn WIPICContext,
    dst: WIPICIndirectPtr,
    x: i32,
    y: i32,
    ptr_string: WIPICWord,
    length: i32,
    pgc: WIPICWord,
) -> Result<()> {
    shared_graphics::draw_string(context, dst, x, y.wrapping_add(FONT_SIZE as i32), ptr_string, length, pgc).await
}

// `MC_grpCreateImage`, with the image stored at the handset's 16bpp. LGT titles ask
// `MC_GRP_GET_FRAME_BUFFER_BPP` (16, whatever the argument) and then read the framebuffer that
// `MC_grpGetImageFrameBuffer` hands back as RGB565 themselves; the shared decoder stores 32bpp
// ARGB, which read that way comes out as alternating garbage columns. A transparent pixel keeps its
// colour too: titles key transparency themselves on a colour they read out of an image, so the
// colour is what they need (docs/report/0462). The alpha goes beside it as an 8bpp `mask`, which the
// shared draw paths apply (`shared_graphics::image_alpha`).
async fn create_image(
    context: &mut dyn WIPICContext,
    ptr_image: WIPICWord,
    image_data: WIPICIndirectPtr,
    offset: u32,
    len: u32,
) -> Result<WIPICWord> {
    let result = shared_graphics::create_image(context, ptr_image, image_data, offset, len).await?;
    let memory: WIPICIndirectPtr = read_generic(context, ptr_image)?;
    let address = context.data_ptr(memory)?;
    let mut image: WIPICImage = read_generic(context, address)?;
    if image.img.bpp != 32 {
        return Ok(result);
    }
    let colors = shared_graphics::FrameBuffer(image.img).image(context)?.colors();
    if colors.iter().any(|color| color.a != 0xff) {
        let mask = shared_graphics::FrameBuffer::new(context, image.img.width, image.img.height, 8)?;
        mask.write(context, &colors.iter().map(|color| color.a).collect::<alloc::vec::Vec<_>>())?;
        image.mask = mask.0;
    }
    let pixels = colors.into_iter().map(Rgb565Pixel::from_color).collect();
    let rgb565 = VecImageBuffer::<Rgb565Pixel>::from_raw(image.img.width, image.img.height, pixels);
    context.free(image.img.buf)?;
    image.img = shared_graphics::FrameBuffer::from_image(context, &rgb565)?.0;
    tracing::debug!("MC_grpCreateImage: {:#x} stored as RGB565 (mask {})", memory.0, image.mask.bpp == 8);
    write_generic(context, address, image)?;
    Ok(result)
}

async fn unk0(_context: &mut dyn WIPICContext, a0: u32, a1: u32, a2: u32, a3: u32) -> Result<u32> {
    tracing::warn!("stub unk0({a0:#x}, {a1:#x}, {a2:#x}, {a3:#x})");

    // graphics

    Ok(0)
}

async fn unk1(_context: &mut dyn WIPICContext, a0: u32, a1: u32, a2: u32, a3: u32) -> Result<u32> {
    tracing::warn!("stub unk1({a0:#x}, {a1:#x}, {a2:#x}, {a3:#x})");

    // kernel

    Ok(0)
}

async fn unk2(context: &mut dyn WIPICContext) -> Result<u32> {
    tracing::warn!("stub unk2");

    // OEMC_knlGetProgramInfo? get app id
    let app_id = context.system().aid().to_string();
    let result = context.alloc_raw((app_id.len() + 1) as u32)?;
    write_null_terminated_string_bytes(context, result, app_id.as_bytes())?;

    Ok(result)
}

// 0x12c..0x130 is the input-method group: `MC_imGetSurpportModeCount`, `MC_imGetSupportedModes`,
// `MC_imSetCurrentMode`, `MC_imGetCurrentMode`, `MC_imHandleInput` (docs/reference/WIPIHeader.h:1442-1446,
// same order). Established from guest call sites, not from the header alone: 아니마 loops
// `i < 0x12c()` over `0x12d()[i]`, matches each name and passes `i` to `0x12e`; 제노니아1 reads
// `0x12d()[0]` straight into `strstr` — returning NULL there is the `address: 0` wall.
// Names are the vocabulary LGT guests search for (KO, EN/L, EN/S, N123 — 33 binaries in the corpus).
// ponytail: the ORDER is 아니마's own enum (0 EN/S, 1 EN/L, 2 KO, 3 N123), not a measured device order.
const IM_MODES: [&str; 4] = ["EN/S", "EN/L", "KO", "N123"];

async fn im_get_support_mode_count(_context: &mut dyn WIPICContext) -> Result<u32> {
    Ok(IM_MODES.len() as u32)
}

async fn im_get_supported_modes(context: &mut dyn WIPICContext) -> Result<u32> {
    let mut names = vec![];
    for mode in IM_MODES {
        let name = context.alloc_raw(mode.len() as u32 + 1)?;
        write_null_terminated_string_bytes(context, name, mode.as_bytes())?;
        names.push(name);
    }
    let table = context.alloc_raw((names.len() as u32 + 1) * 4)?;
    write_null_terminated_table(context, table, &names)?;

    Ok(table)
}

// The guest side of 0x12e..0x130, read off 1cd151222bde's text field (docs/report/0474 §2):
// - `0x12e(i)` takes an index into the 0x12d names; that title steps it with UP/DOWN.
// - `0x130(key, type, buf1, *size1, buf2, *size2)`, both buffers zero-filled and both sizes 0 on
//   entry, return ignored. buf1/*size1 is COMMITTED text: the caller copies it over the character
//   it is showing after its committed text and advances past it. buf2/*size2 is the character
//   still COMPOSING: shown after the committed text, not advanced past, replaced by the next call.
//   Bytes are EUC-KR — the caller walks them as KS X 1001 pairs (its own 0xb0..0xc8 / 0xa4 test).
//   Each buffer is 8 bytes from the other: at most 4 bytes and the NUL.
// - Only key presses reach it: digits, and UP/DOWN/RIGHT/CLR, after which the caller treats what it
//   shows as committed (it re-measures its text with strlen). No timer — a multi-tap letter is
//   committed by the next key, which is how the window below can be checked at press time.
// - Five other callers send key 0x9d, once before any digit or right after one (same buffer layout);
//   read as «finish the composition», which is what every non-digit key does here.
// Registering 0x130 at all matters once 0x12c reports modes: 236c7da689f6 goes on to call it and
// dies on `Unknown LGT WIPIC SVC id 304` without the row.
// ponytail: the mode before any 0x12e is index 0 (EN/S) — what 0x12f answered when it was a stub,
// not a measured device default.
async fn im_set_current_mode(core: &mut ArmCore, _: &mut (System, Jvm), mode: u32) -> Result<u32> {
    tracing::debug!("MC_imSetCurrentMode({mode})");

    let mut states = IM_STATE.lock();
    let state = states.entry(core.id()).or_default();
    *state = ImState {
        mode: mode as usize % IM_MODES.len(),
        ..Default::default()
    };

    Ok(0)
}

async fn im_get_current_mode(core: &mut ArmCore, _: &mut (System, Jvm)) -> Result<u32> {
    Ok(IM_STATE.lock().get(&core.id()).map_or(0, |state| state.mode as u32))
}

// Keyed by core id, as `HOST_FIELD_VALUES` is: two emulators in one process.
// ponytail: never removed — one small entry per emulator ever booted in the process.
static IM_STATE: Mutex<BTreeMap<usize, ImState>> = Mutex::new(BTreeMap::new());

#[derive(Default)]
struct ImState {
    mode: usize,
    // The keys of the character still composing (wie_util::keypad tokens).
    tokens: Vec<char>,
    last_key: u8,
    last_at: u64,
}

#[allow(clippy::too_many_arguments)] // the header's six arguments plus the core and its context
async fn im_handle_input(
    core: &mut ArmCore,
    (system, _): &mut (System, Jvm),
    key: u32,
    r#type: u32,
    buf1: u32,
    size1: u32,
    buf2: u32,
    size2: u32,
) -> Result<u32> {
    tracing::debug!("MC_imHandleInput({key:#x}, {type:#x}, {buf1:#x}, {size1:#x}, {buf2:#x}, {size2:#x})");

    let key = key as u8;
    let now = system.platform().now().raw();
    let (commit, compose) = {
        let mut states = IM_STATE.lock();
        let state = states.entry(core.id()).or_default();
        let mode = [Mode::Lower, Mode::Upper, Mode::Hangul, Mode::Digit][state.mode]; // IM_MODES order
        if key.is_ascii_digit() {
            let again = state.last_key == key && now.saturating_sub(state.last_at) < MULTITAP_MS as u64;
            (state.last_key, state.last_at) = (key, now);
            keypad::press(mode, &mut state.tokens, key - b'0', again);
            keypad::settle(mode, &mut state.tokens)
        } else {
            // Any other key ends the composition: what is shown is committed.
            let shown = keypad::render(mode, &state.tokens);
            *state = ImState {
                mode: state.mode,
                ..Default::default()
            };
            (shown, Vec::new())
        }
    };

    for (buf, size, text) in [(buf1, size1, &commit), (buf2, size2, &compose)] {
        if buf == 0 || size == 0 {
            continue;
        }
        let mut bytes = EUC_KR.encode(&text.iter().collect::<String>().replace('ᆢ', "ㆍㆍ")).0.into_owned();
        // The guest's buffers hold 4 bytes + NUL (docs/report/0474 §2); a character with ㆍㆍ after it is 6.
        bytes.truncate(4);
        write_null_terminated_string_bytes(core, buf, &bytes)?;
        write_generic(core, size, bytes.len() as u32)?;
    }

    Ok(!(commit.is_empty() && compose.is_empty()) as u32)
}

async fn unk5(_context: &mut dyn WIPICContext, a0: u32, a1: u32, a2: u32, a3: u32) -> Result<u32> {
    tracing::warn!("stub unk5({a0:#x}, {a1:#x}, {a2:#x}, {a3:#x})");

    // media

    Ok(0)
}

async fn time_now(context: &mut dyn WIPICContext, component_class: u32) -> Result<u32> {
    let epoch_seconds = context.system().platform().now().raw() / 1000;
    tracing::debug!("LGT_timeNow({component_class:#x}) -> {epoch_seconds}");

    write_time_value(context, epoch_seconds as u32)
}

/// WIPIC 900/902 (`htonl`/`ntohl`): the guest is little-endian, so network order is a swap.
async fn swap32(_context: &mut dyn WIPICContext, value: u32) -> Result<u32> {
    Ok(value.swap_bytes())
}

/// WIPIC 901/903 (`htons`/`ntohs`). Callers pass a sign-extended short and re-narrow the
/// result themselves, so only the low 16 bits are read and the answer is zero-extended.
async fn swap16(_context: &mut dyn WIPICContext, value: u32) -> Result<u32> {
    Ok(u32::from((value as u16).swap_bytes()))
}

async fn time_component(_context: &mut dyn WIPICContext, name: u32) -> Result<u32> {
    tracing::debug!("LGT_timeComponent({name:#x})");

    Ok(name)
}

async fn time_convert(context: &mut dyn WIPICContext, date_time: u32, component: u32) -> Result<u32> {
    tracing::debug!("LGT_timeConvert({date_time:#x}, {component:#x})");

    let timestamp = read_time_value(context, date_time)?;
    write_time_value(context, timestamp)
}

async fn time_to_tm(context: &mut dyn WIPICContext, time_value: u32, out_ptr: u32) -> Result<i32> {
    tracing::debug!("LGT_timeToTm({time_value:#x}, {out_ptr:#x})");

    let timestamp = read_time_value(context, time_value)?;
    let (year, month, day, hour, minute, second) = unix_seconds_to_utc(timestamp as i64);
    write_generic(context, out_ptr, second)?;
    write_generic(context, out_ptr + 4, minute)?;
    write_generic(context, out_ptr + 8, hour)?;
    write_generic(context, out_ptr + 12, day)?;
    write_generic(context, out_ptr + 16, month - 1)?;
    write_generic(context, out_ptr + 20, year - 1900)?;

    Ok(0)
}

fn write_time_value(context: &mut dyn WIPICContext, timestamp: u32) -> Result<u32> {
    let time_value_ptr: u32 = read_generic(context, TIME_VALUE_PTR)?;
    let memory = if time_value_ptr != 0 {
        WIPICIndirectPtr(time_value_ptr)
    } else {
        let memory = context.alloc(4)?;
        write_generic(context, TIME_VALUE_PTR, memory.0)?;
        memory
    };
    write_generic(context, context.data_ptr(memory)?, timestamp)?;
    Ok(memory.0)
}

fn read_time_value(context: &mut dyn WIPICContext, handle: u32) -> Result<u32> {
    read_generic(context, context.data_ptr(WIPICIndirectPtr(handle))?)
}

fn unix_seconds_to_utc(timestamp: i64) -> (i32, i32, i32, i32, i32, i32) {
    let days = timestamp.div_euclid(86_400);
    let seconds_of_day = timestamp.rem_euclid(86_400);
    let (year, month, day) = civil_from_days(days);
    let hour = (seconds_of_day / 3600) as i32;
    let minute = ((seconds_of_day % 3600) / 60) as i32;
    let second = (seconds_of_day % 60) as i32;

    (year, month, day, hour, minute, second)
}

fn civil_from_days(days: i64) -> (i32, i32, i32) {
    let days = days + 719_468;
    let era = if days >= 0 { days } else { days - 146_096 } / 146_097;
    let day_of_era = days - era * 146_097;
    let year_of_era = (day_of_era - day_of_era / 1460 + day_of_era / 36_524 - day_of_era / 146_096) / 365;
    let mut year = year_of_era + era * 400;
    let day_of_year = day_of_era - (365 * year_of_era + year_of_era / 4 - year_of_era / 100);
    let month_param = (5 * day_of_year + 2) / 153;
    let day = day_of_year - (153 * month_param + 2) / 5 + 1;
    let month = month_param + if month_param < 10 { 3 } else { -9 };
    year += if month <= 2 { 1 } else { 0 };

    (year as i32, month as i32, day as i32)
}

async fn unk10(_context: &mut dyn WIPICContext, a0: u32, a1: u32, a2: u32, a3: u32) -> Result<u32> {
    tracing::warn!("stub unk10({a0:#x}, {a1:#x}, {a2:#x}, {a3:#x})");

    Ok(0)
}

/// WIPIC kernel index 4 (`0x68`): ends the program. The guest does not expect it to return.
///
/// Identified from the call sites, not from a symbol — none of the LGT images names it. Six
/// titles that stopped on a first-run notice («게임을 다시 실행하여 주시기 바랍니다 · 아무키나
/// 누르세요», «메모리 부족 … 리셋하여 주시기 바랍니다», «다운로드 되었습니다 … EZ-i 메뉴로
/// 이동합니다») all do the same three things on the key: write a marker database (open with
/// create + close, or delete + recreate), then call this with ONE integer in r0 (0, 2, 0x1b or
/// -1 depending on the title — never a pointer), then discard the return value. With the old
/// stub returning 0 the title fell back into its notice loop and redrew it on every key (27 calls
/// in 27 keys on one title); what the notice text asks for is the phone taking the user back to
/// the menu. So the engine's half is the same as `MC_knlExit` (`0x6b`): tell the host the guest
/// asked to stop. Relaunching — with the database kept, which is where the marker lives — is the
/// host's half, and a relaunched title passes the notice (see `docs/report` for the round).
///
/// KTF's table puts `MC_knlMExecute` at this index; the argument here is not a program name, so
/// that is not what this is, and the name is deliberately behavioural.
async fn terminate_program(context: &mut dyn WIPICContext, code: i32) -> Result<()> {
    tracing::debug!("LGT WIPIC terminate_program({code})");

    context.system().exit_from_guest().await
}

/// `MC_knlGetTotalMemory` / `MC_knlGetFreeMemory` on LGT: a fixed 4MiB for both.
///
/// The shared kernel answers 1MiB, and one LGT title shows «메모리 부족 — 단말기 리셋» and quits
/// when free memory is ≤ 1,500,000 (`0x16e360`). It is LGT-only because KTF must stay at 1MiB: a
/// KTF title sizes its pool as `free - 100KB` and dies at boot once that pool passes 1MiB
/// (measured at 1,200,000). LGT callers were swept at 2/4/8MiB with no other change; the
/// emulator's real heap is not answered because it is 256MiB and allocation-dependent — see
/// `docs/report` for the round.
async fn get_memory(_context: &mut dyn WIPICContext) -> Result<i32> {
    tracing::debug!("LGT MC_knlGetTotalMemory/GetFreeMemory()");

    Ok(LGT_MEMORY)
}

const LGT_MEMORY: i32 = 0x400000;

/// UIC 809/811/833 (`MC_uicConfigure`/`SetEnable`/`SetMaxTextSize`): the components 800–802 hand out
/// are not real, so there is nothing to place, enable or size — accept and report success.
async fn uic_configure(_context: &mut dyn WIPICContext, comp: u32, x: i32, y: i32, w: i32, h: i32, flags: u32) -> Result<u32> {
    tracing::debug!("stub LGT MC_uicConfigure({comp:#x}, {x}, {y}, {w}, {h}, {flags:#x})");

    Ok(0)
}

async fn uic_set_enable(_context: &mut dyn WIPICContext, comp: u32, enable: u32) -> Result<u32> {
    tracing::debug!("stub LGT MC_uicSetEnable({comp:#x}, {enable})");

    Ok(0)
}

async fn uic_set_max_text_size(_context: &mut dyn WIPICContext, comp: u32, size: i32) -> Result<u32> {
    tracing::debug!("stub LGT MC_uicSetMaxTextSize({comp:#x}, {size})");

    Ok(0)
}

/// UIC 830 (`MC_uicInsertText`): the component is not real, so there is no text to hold — accept.
/// The one importer (1cd151222bde) imports none of 831/834/835 (delete · length · read).
async fn uic_insert_text(_context: &mut dyn WIPICContext, comp: u32, pos: i32, text: u32, len: i32) -> Result<u32> {
    tracing::debug!("stub LGT MC_uicInsertText({comp:#x}, {pos}, {text:#x}, {len})");

    Ok(0)
}

/// WIPIC 410: a directory's entry names, NUL-separated, into `buf`. An empty list — see the id.
// ponytail: empty, not the real entries — the backend has no directory listing. The one caller
// skips every packaged name (≤ 11) and counts only extra content, so empty is what it acts on;
// a title that lists its own saved files would see none. List the jar + database repository then.
async fn list_directory(context: &mut dyn WIPICContext, dir: u32, buf: u32, len: i32, mode: i32) -> Result<i32> {
    tracing::debug!("LGT list_directory({dir:#x}, {buf:#x}, {len}, {mode}) -> empty");

    if buf != 0 && len > 0 {
        write_generic(context, buf, 0u8)?;
    }

    Ok(0)
}

/// WIPIC 1100: the phone's data-store names, NUL-separated, into `buf`. An empty list — see the id.
async fn list_data_stores(context: &mut dyn WIPICContext, buf: u32, len: i32) -> Result<i32> {
    tracing::debug!("LGT list_data_stores({buf:#x}, {len}) -> empty");

    if buf != 0 && len > 0 {
        write_generic(context, buf, 0u8)?;
    }

    Ok(0)
}

async fn unk14(_context: &mut dyn WIPICContext, a0: u32, a1: u32, a2: u32, a3: u32) -> Result<u32> {
    tracing::warn!("stub unk14({a0:#x}, {a1:#x}, {a2:#x}, {a3:#x})");

    // media

    Ok(0)
}

async fn unk15(_context: &mut dyn WIPICContext, a0: u32, a1: u32, a2: u32, a3: u32) -> Result<u32> {
    tracing::warn!("stub unk15({a0:#x}, {a1:#x}, {a2:#x}, {a3:#x})");

    // media

    Ok(0)
}

async fn unk16(_context: &mut dyn WIPICContext, a0: u32, a1: u32, a2: u32, a3: u32) -> Result<u32> {
    tracing::warn!("stub unk16({a0:#x}, {a1:#x}, {a2:#x}, {a3:#x})");

    // misc

    Ok(0)
}

#[cfg(test)]
mod tests {
    use alloc::{boxed::Box, sync::Arc, vec, vec::Vec};
    use core::sync::atomic::{AtomicBool, Ordering};

    use test_utils::{TestClock, TestPlatform, TestPlatformEvent};
    use wie_backend::{
        DefaultTaskRunner, Event, System,
        canvas::{ArgbPixel, VecImageBuffer, encode_png},
    };
    use wie_core_arm::{Allocator, ArmCore};
    use wie_util::{ByteWrite, Result, read_generic, write_generic};
    use wie_wipi_c::WIPICContext;
    use wipi_types::wipic::{WIPICFramebuffer, WIPICImage, WIPICIndirectPtr};

    use super::{LgtWIPICContext, graphics, register_wipic_svc_handler};
    use crate::runtime::{SVC_CATEGORY_WIPIC, java::init_jvm, svc_ids::WIPICSvcId};

    // 7e2247bdf565 makes and drops a small offscreen buffer ~400 times a second. Destroy freed
    // the record and kept the pixels, so the next create landed somewhere new every time.
    #[test]
    fn destroyed_offscreen_framebuffer_returns_its_pixels() -> Result<()> {
        let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
        let done = Arc::new(AtomicBool::new(false));
        let done_clone = done.clone();
        let system_clone = system.clone();

        system.spawn(async move || {
            let (jvm, mut core, _) = init_jvm(&system_clone).await?;
            register_wipic_svc_handler(&mut core, &system_clone, &jvm)?;
            let create = core.make_svc_stub(SVC_CATEGORY_WIPIC, WIPICSvcId::CreateOffscreenFramebuffer)?;
            let destroy = core.make_svc_stub(SVC_CATEGORY_WIPIC, WIPICSvcId::DestroyOffscreenFramebuffer)?;
            let pointer = core.make_svc_stub(SVC_CATEGORY_WIPIC, WIPICSvcId::GetFramebufferPointer)?;

            let first: u32 = core.run_function(create, &[9, 11]).await?;
            let first_pixels: u32 = core.run_function(pointer, &[first]).await?;
            let _: u32 = core.run_function(destroy, &[first]).await?;

            let second: u32 = core.run_function(create, &[9, 11]).await?;
            let second_pixels: u32 = core.run_function(pointer, &[second]).await?;
            assert_eq!(second_pixels, first_pixels, "the destroyed buffer's pixels were not freed");

            done_clone.store(true, Ordering::Relaxed);
            Ok(())
        });

        while !done.load(Ordering::Relaxed) {
            system.tick()?;
        }

        Ok(())
    }

    /// WIPIC `0x68` ends the program: it reaches `Platform::exit`, the way `MC_knlExit` does.
    ///
    /// Six LGT titles call it from their first-run notice with one integer (0x1b here is what
    /// one of them passes). As a stub returning 0 it never told the host anything, and each title
    /// redrew the notice on every key forever; the host could not tell «waiting» from «done».
    #[test]
    fn wipic_0x68_terminates_the_program() -> Result<()> {
        let exited = Arc::new(AtomicBool::new(false));
        let exited_clone = exited.clone();
        let platform = TestPlatform::with_event_handler(move |event| {
            if let TestPlatformEvent::Exit = event {
                exited_clone.store(true, Ordering::Relaxed);
            }
        });
        let mut system = System::new(Box::new(platform), "", "", DefaultTaskRunner);
        let done = Arc::new(AtomicBool::new(false));
        let done_clone = done.clone();
        let system_clone = system.clone();

        system.spawn(async move || {
            let (jvm, mut core, _) = init_jvm(&system_clone).await?;
            register_wipic_svc_handler(&mut core, &system_clone, &jvm)?;
            assert_eq!(WIPICSvcId::TerminateProgram as u32, 0x68);
            let stub = core.make_svc_stub(SVC_CATEGORY_WIPIC, WIPICSvcId::TerminateProgram)?;
            let _: u32 = core.run_function(stub, &[0x1b]).await?;

            // Never reached: an exit does not return to the guest (`System::exit_from_guest`).
            done_clone.store(true, Ordering::Relaxed);
            Ok(())
        });

        for _ in 0..1000 {
            system.tick()?;
            if exited.load(Ordering::Relaxed) {
                break;
            }
        }
        system.tick()?;
        assert!(exited.load(Ordering::Relaxed), "0x68 must reach Platform::exit");
        assert!(!done.load(Ordering::Relaxed), "0x68 returned to the guest");

        Ok(())
    }

    /// WIPIC `0xee` posts its event: `(id, type, param1, param2)` reaches the host event queue.
    ///
    /// The arguments are the ones an LGT title passes after its first-run auth notice. As a stub
    /// the event was dropped and the title stayed on a white screen for the whole run.
    #[test]
    fn wipic_0xee_posts_the_event() -> Result<()> {
        let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
        let done = Arc::new(AtomicBool::new(false));
        let done_clone = done.clone();
        let system_clone = system.clone();

        system.spawn(async move || {
            let (jvm, mut core, _) = init_jvm(&system_clone).await?;
            register_wipic_svc_handler(&mut core, &system_clone, &jvm)?;
            assert_eq!(WIPICSvcId::PostEvent as u32, 0xee);
            let stub = core.make_svc_stub(SVC_CATEGORY_WIPIC, WIPICSvcId::PostEvent)?;
            let _: u32 = core.run_function(stub, &[0, 0x5001, 2, 0]).await?;
            let posted = matches!(
                system_clone.event_queue().pop(),
                Some(Event::Notify {
                    r#type: 0x5001,
                    param1: 2,
                    param2: 0
                })
            );
            assert!(posted, "0xee must push the event it was given");

            done_clone.store(true, Ordering::Relaxed);
            Ok(())
        });

        while !done.load(Ordering::Relaxed) {
            system.tick()?;
        }

        Ok(())
    }

    /// LGT memory queries answer above the 1,500,000 threshold one title checks, and free ≤ total.
    #[test]
    fn wipic_memory_queries_clear_the_low_memory_notice() -> Result<()> {
        let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
        let done = Arc::new(AtomicBool::new(false));
        let done_clone = done.clone();
        let system_clone = system.clone();

        system.spawn(async move || {
            let (jvm, mut core, _) = init_jvm(&system_clone).await?;
            register_wipic_svc_handler(&mut core, &system_clone, &jvm)?;
            let free_stub = core.make_svc_stub(SVC_CATEGORY_WIPIC, WIPICSvcId::GetFreeMemory)?;
            let total_stub = core.make_svc_stub(SVC_CATEGORY_WIPIC, WIPICSvcId::GetTotalMemory)?;
            let free: u32 = core.run_function(free_stub, &[]).await?;
            let total: u32 = core.run_function(total_stub, &[]).await?;
            assert!(free > 1_500_000, "free {free} would show the low-memory notice");
            assert!(free <= total);

            done_clone.store(true, Ordering::Relaxed);
            Ok(())
        });

        while !done.load(Ordering::Relaxed) {
            system.tick()?;
        }

        Ok(())
    }

    /// WIPIC 900–904 answer through the SVC table: byte swaps and `inet_addr`.
    ///
    /// Before, the table had no row for any of them and the first call was a fatal
    /// «Unknown LGT WIPIC SVC id» — two titles died at boot on 900 (the value feeds their
    /// backlight colour), others on 904 when opening a connection. The inputs are the ones
    /// measured at call sites: port `0xffffa482` (a sign-extended short), a dotted-quad string (the test uses a TEST-NET address).
    #[test]
    fn wipic_byte_order_section_answers() -> Result<()> {
        let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
        let done = Arc::new(AtomicBool::new(false));
        let done_clone = done.clone();
        let system_clone = system.clone();

        system.spawn(async move || {
            let (jvm, mut core, _) = init_jvm(&system_clone).await?;
            register_wipic_svc_handler(&mut core, &system_clone, &jvm)?;
            let call = async |core: &mut wie_core_arm::ArmCore, id: WIPICSvcId, arg: u32| -> Result<u32> {
                let stub = core.make_svc_stub(SVC_CATEGORY_WIPIC, id)?;
                core.run_function(stub, &[arg]).await
            };

            for (id, number) in [(WIPICSvcId::Htonl, 900), (WIPICSvcId::Ntohl, 902)] {
                assert_eq!(id as u32, number);
                assert_eq!(call(&mut core, id, 0x0000_ffff).await?, 0xffff_0000);
            }
            for (id, number) in [(WIPICSvcId::Htons, 901), (WIPICSvcId::Ntohs, 903)] {
                assert_eq!(id as u32, number);
                assert_eq!(call(&mut core, id, 0xffff_a482).await?, 0x82a4);
            }

            assert_eq!(WIPICSvcId::InetAddr as u32, 904);
            let text = Allocator::alloc(&mut core, 32)?;
            core.write_bytes(text, b"192.0.2.45\0")?;
            assert_eq!(call(&mut core, WIPICSvcId::InetAddr, text).await?.to_le_bytes(), [192, 0, 2, 45]);
            core.write_bytes(text, b"192.0.2\0")?;
            assert_eq!(call(&mut core, WIPICSvcId::InetAddr, text).await?, u32::MAX);

            done_clone.store(true, Ordering::Relaxed);
            Ok(())
        });

        while !done.load(Ordering::Relaxed) {
            system.tick()?;
        }

        Ok(())
    }

    /// `MC_GRP_GET_FRAME_BUFFER_BPP` answers the display depth whatever its argument is.
    ///
    /// LGT titles pass a value that is not a framebuffer handle here (하이브리드 passes
    /// `0x4904dbe5`, an odd address, every frame). The shared accessor read that as a
    /// `WIPICFramebuffer` record and returned whatever sat at +12, and the title then drew
    /// nothing visible: 500 uniform frames. Routed to the LGT accessor, which ignores its
    /// argument the way the native one does, the same title draws its first screen.
    /// The argument below points at zeroed memory, so the shared accessor answers 0.
    #[test]
    fn wipic_framebuffer_bpp_ignores_its_argument() -> Result<()> {
        let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
        let done = Arc::new(AtomicBool::new(false));
        let done_clone = done.clone();
        let system_clone = system.clone();

        system.spawn(async move || {
            let (jvm, mut core, _) = init_jvm(&system_clone).await?;
            register_wipic_svc_handler(&mut core, &system_clone, &jvm)?;
            graphics::init_process_state(&mut core, 240, 320)?;
            let stub = core.make_svc_stub(SVC_CATEGORY_WIPIC, WIPICSvcId::GetFramebufferBpp)?;
            assert_eq!(WIPICSvcId::GetFramebufferBpp as u32, 0x36);

            let not_a_handle = Allocator::alloc(&mut core, 0x20)?;
            core.write_bytes(not_a_handle, &[0; 0x20])?;
            let bpp: u32 = core.run_function(stub, &[not_a_handle]).await?;
            assert_eq!(bpp, 16);

            done_clone.store(true, Ordering::Relaxed);
            Ok(())
        });

        while !done.load(Ordering::Relaxed) {
            system.tick()?;
        }

        Ok(())
    }

    /// 0x130 as 1cd151222bde's text field reads it (docs/report/0474 §2): buf1 is committed, buf2 is
    /// the character still composing, both EUC-KR. A digit key in number mode commits itself (the
    /// field stayed empty while this was a no-op); a letter key cycles within the multi-tap window
    /// and is committed by the next different key, the same key after the window, or a non-digit key.
    #[test]
    fn wipic_im_handle_input_commits_and_composes() -> Result<()> {
        let clock = TestClock::new();
        let mut system = System::new(Box::new(TestPlatform::with_clock(clock.clone())), "", "", DefaultTaskRunner);
        let done = Arc::new(AtomicBool::new(false));
        let done_clone = done.clone();
        let system_clone = system.clone();

        system.spawn(async move || {
            let (jvm, mut core, _) = init_jvm(&system_clone).await?;
            register_wipic_svc_handler(&mut core, &system_clone, &jvm)?;
            let set_mode = core.make_svc_stub(SVC_CATEGORY_WIPIC, WIPICSvcId::ImSetCurrentMode)?;
            let get_mode = core.make_svc_stub(SVC_CATEGORY_WIPIC, WIPICSvcId::ImGetCurrentMode)?;
            let stub = core.make_svc_stub(SVC_CATEGORY_WIPIC, WIPICSvcId::ImHandleInput)?;
            assert_eq!(WIPICSvcId::ImHandleInput as u32, 0x130);

            let mem = Allocator::alloc(&mut core, 0x20)?;
            let (buf2, buf1, size1, size2) = (mem, mem + 8, mem + 0x10, mem + 0x14);
            // (key, committed, composing) — the caller zero-fills both buffers before every call.
            let press = async |core: &mut ArmCore, key: u32| -> Result<(Vec<u8>, Vec<u8>)> {
                core.write_bytes(mem, &[0; 0x20])?;
                let _: u32 = core.run_function(stub, &[key, 0x1f6, buf1, size1, buf2, size2]).await?;
                let (n1, n2): (u32, u32) = (read_generic(core, size1)?, read_generic(core, size2)?);
                let b1: [u8; 8] = read_generic(core, buf1)?;
                let b2: [u8; 8] = read_generic(core, buf2)?;
                Ok((b1[..n1 as usize].to_vec(), b2[..n2 as usize].to_vec()))
            };
            let none: Vec<u8> = Vec::new();

            let _: u32 = core.run_function(set_mode, &[3]).await?; // N123
            assert_eq!(core.run_function::<u32>(get_mode, &[]).await?, 3);
            assert_eq!(press(&mut core, b'7' as u32).await?, (b"7".to_vec(), none.clone()));

            let _: u32 = core.run_function(set_mode, &[1]).await?; // EN/L
            assert_eq!(press(&mut core, b'2' as u32).await?, (none.clone(), b"A".to_vec()));
            assert_eq!(press(&mut core, b'2' as u32).await?, (none.clone(), b"B".to_vec()));
            assert_eq!(press(&mut core, b'3' as u32).await?, (b"B".to_vec(), b"D".to_vec()));
            clock.advance(1500);
            assert_eq!(press(&mut core, b'3' as u32).await?, (b"D".to_vec(), b"D".to_vec()));
            assert_eq!(press(&mut core, 0xfc).await?, (b"D".to_vec(), none.clone())); // RIGHT
            assert_eq!(press(&mut core, 0xfc).await?, (none.clone(), none.clone()));

            let _: u32 = core.run_function(set_mode, &[2]).await?; // KO, 천지인: ㄱ ㅣ ㆍ ㄱ ㅣ
            assert_eq!(press(&mut core, b'4' as u32).await?, (none.clone(), vec![0xa4, 0xa1])); // ㄱ
            assert_eq!(press(&mut core, b'1' as u32).await?, (none.clone(), vec![0xb1, 0xe2])); // 기
            assert_eq!(press(&mut core, b'2' as u32).await?, (none.clone(), vec![0xb0, 0xa1])); // 가
            assert_eq!(press(&mut core, b'4' as u32).await?, (none.clone(), vec![0xb0, 0xa2])); // 각
            assert_eq!(press(&mut core, b'1' as u32).await?, (vec![0xb0, 0xa1], vec![0xb1, 0xe2])); // 가 + 기
            assert_eq!(press(&mut core, 0xfc).await?, (vec![0xb1, 0xe2], none.clone()));
            // ㆍ / ㆍㆍ is half a vowel: the consonant before it stays composing (ㅅ ㆍ ㆍ ㅣ → 셔).
            assert_eq!(press(&mut core, b'8' as u32).await?, (none.clone(), vec![0xa4, 0xb5])); // ㅅ
            assert_eq!(press(&mut core, b'2' as u32).await?, (none.clone(), vec![0xa4, 0xb5, 0xa4, 0xfd])); // ㅅㆍ
            assert_eq!(press(&mut core, b'2' as u32).await?, (none.clone(), vec![0xa4, 0xb5, 0xa4, 0xfd])); // ㅅㆍㆍ, cut to 4 bytes
            assert_eq!(press(&mut core, b'1' as u32).await?, (none.clone(), vec![0xbc, 0xc5])); // 셔

            done_clone.store(true, Ordering::Relaxed);
            Ok(())
        });

        while !done.load(Ordering::Relaxed) {
            system.tick()?;
        }

        Ok(())
    }

    /// The LGT screen framebuffer has 24 soft-key rows below the height it reports (240 or 320 wide).
    ///
    /// Two LGT titles draw those rows (docs/report/0402); without them the 25th row lands on the
    /// next heap block's header. The reported height must not grow — every LGT title lays out by it.
    #[test]
    fn wipic_screen_framebuffer_has_softkey_rows_below_its_height() -> Result<()> {
        let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
        let done = Arc::new(AtomicBool::new(false));
        let done_clone = done.clone();
        let system_clone = system.clone();

        system.spawn(async move || {
            let (jvm, mut core, _) = init_jvm(&system_clone).await?;
            register_wipic_svc_handler(&mut core, &system_clone, &jvm)?;
            let stub = core.make_svc_stub(SVC_CATEGORY_WIPIC, WIPICSvcId::GetScreenFramebuffer)?;
            let handle: u32 = core.run_function(stub, &[0]).await?;

            let framebuffer: WIPICFramebuffer = read_generic(&core, handle)?;
            assert_eq!((framebuffer.width, framebuffer.height), (320, 240)); // TestPlatform's screen
            let allocated: u32 = read_generic(&core, framebuffer.buf.0 - 4)?;
            assert_eq!(allocated, framebuffer.bpl * (240 + 24));

            done_clone.store(true, Ordering::Relaxed);
            Ok(())
        });

        while !done.load(Ordering::Relaxed) {
            system.tick()?;
        }

        Ok(())
    }

    /// Four annunciator titles leave the top 24 rows blank and draw their soft-key bar into the
    /// spare rows (docs/report/0405 §2). The first `MC_grpFlushLcd` that shows it moves the
    /// presented window 24 rows down, and keeps it there through frames that do not.
    #[test]
    fn flush_lcd_latches_window_below_blank_annunciator_rows() -> Result<()> {
        let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
        let done = Arc::new(AtomicBool::new(false));
        let done_clone = done.clone();
        let system_clone = system.clone();

        system.spawn(async move || {
            let (jvm, mut core, _) = init_jvm(&system_clone).await?;
            register_wipic_svc_handler(&mut core, &system_clone, &jvm)?;
            graphics::init_process_state(&mut core, 320, 240)?;
            let get = core.make_svc_stub(SVC_CATEGORY_WIPIC, WIPICSvcId::GetScreenFramebuffer)?;
            let flush = core.make_svc_stub(SVC_CATEGORY_WIPIC, WIPICSvcId::FlushLcd)?;
            let handle: u32 = core.run_function(get, &[0]).await?;
            let mut context = LgtWIPICContext::new(core.clone(), system_clone.clone(), jvm.clone());
            let fb: WIPICFramebuffer = read_generic(&core, context.data_ptr(WIPICIndirectPtr(handle))?)?;
            let pixels = context.data_ptr(fb.buf)?;
            let (top, bottom) = (pixels + 3 * fb.bpl, pixels + (fb.height + 23) * fb.bpl);
            core.write_bytes(bottom, &[0xff, 0xff])?;

            graphics::set_use_annunciator(&mut core, 0)?;
            assert_eq!(graphics::screen_present_row(&mut context, &fb, 24)?, 0);
            graphics::set_use_annunciator(&mut core, 1)?;
            core.write_bytes(top, &[1, 0])?;
            assert_eq!(graphics::screen_present_row(&mut context, &fb, 24)?, 0);

            core.write_bytes(top, &[0, 0])?;
            let _: u32 = core.run_function(flush, &[0, handle, 0, 0, 0, 0]).await?;
            core.write_bytes(bottom, &[0, 0])?;
            core.write_bytes(top, &[1, 0])?;
            assert_eq!(graphics::screen_present_row(&mut context, &fb, 24)?, 24);

            done_clone.store(true, Ordering::Relaxed);
            Ok(())
        });

        while !done.load(Ordering::Relaxed) {
            system.tick()?;
        }

        Ok(())
    }

    /// `MC_grpInitContext`/`MC_grpSetContext` leave the text colour where LGT titles read it.
    ///
    /// The record stays the shared 52B layout (`keydraw_lgt` embeds that struct), but the
    /// native offsets a title reads directly — foreground +16, alpha +24 — must hold the
    /// native values. With the shared SVCs +16 stays 0 and alpha 0, and 0236 §2-2's title
    /// drew its 2,125 glyph pixels as `#fffbff` on white.
    #[test]
    fn wipic_context_keeps_native_foreground_and_alpha() -> Result<()> {
        let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
        let done = Arc::new(AtomicBool::new(false));
        let done_clone = done.clone();
        let system_clone = system.clone();

        system.spawn(async move || {
            let (jvm, mut core, _) = init_jvm(&system_clone).await?;
            register_wipic_svc_handler(&mut core, &system_clone, &jvm)?;
            let init = core.make_svc_stub(SVC_CATEGORY_WIPIC, WIPICSvcId::InitContext)?;
            let set = core.make_svc_stub(SVC_CATEGORY_WIPIC, WIPICSvcId::SetContext)?;

            let record = Allocator::alloc(&mut core, 52)?;
            let _: u32 = core.run_function(init, &[record]).await?;
            let _: u32 = core.run_function(set, &[record, 1, 0xf800]).await?; // fg
            let _: u32 = core.run_function(set, &[record, 2, 0x1234]).await?; // bg
            let word = |offset: u32| read_generic::<u32, _>(&core, record + offset);
            assert_eq!(word(12)?, 0xf800, "shared fgpxl, read by the host");
            assert_eq!(word(16)?, 0xf800, "native foreground, read by the title");
            assert_eq!(word(20)?, 0x1234, "native background");
            assert_eq!(word(24)?, 255, "native alpha");

            done_clone.store(true, Ordering::Relaxed);
            Ok(())
        });

        while !done.load(Ordering::Relaxed) {
            system.tick()?;
        }

        Ok(())
    }

    /// `MC_grpCopyFrameBuffer` and `MC_grpDrawImage` run the title's pixel-op proc from the native
    /// `pixel_op` (+28), on 16-bit pixels.
    ///
    /// Two LGT titles key their text and sprites this way: they store a proc at +28 directly and it
    /// returns `dst` when `src` is their key 0xf81f (docs/report/0399). Ignoring it drew the key as
    /// magenta. A decoded image is ARGB, so its opaque magenta must reach the proc as 0xf81f.
    /// The proc here is written for the test: `src == 0xf81f ? dst : src`.
    #[test]
    fn wipic_blits_run_the_native_pixel_op() -> Result<()> {
        let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
        let done = Arc::new(AtomicBool::new(false));
        let done_clone = done.clone();
        let system_clone = system.clone();

        system.spawn(async move || {
            let (jvm, mut core, _) = init_jvm(&system_clone).await?;
            register_wipic_svc_handler(&mut core, &system_clone, &jvm)?;
            let create = core.make_svc_stub(SVC_CATEGORY_WIPIC, WIPICSvcId::CreateOffscreenFramebuffer)?;
            let init = core.make_svc_stub(SVC_CATEGORY_WIPIC, WIPICSvcId::InitContext)?;
            let copy = core.make_svc_stub(SVC_CATEGORY_WIPIC, WIPICSvcId::CopyFrameBuffer)?;
            let draw = core.make_svc_stub(SVC_CATEGORY_WIPIC, WIPICSvcId::DrawImage)?;

            let proc_code = Allocator::alloc(&mut core, 14)?;
            // movs r3,#0xf8; lsls r3,r3,#8; adds r3,#0x1f; cmp r1,r3; beq +0; movs r0,r1; bx lr
            write_generic(&mut core, proc_code, [0x23f8u16, 0x021b, 0x331f, 0x4299, 0xd000, 0x0008, 0x4770])?;

            let src: u32 = core.run_function(create, &[2, 1]).await?;
            let dst: u32 = core.run_function(create, &[2, 1]).await?;
            let pixels = |core: &ArmCore, framebuffer: u32| -> Result<u32> {
                let buf: u32 = read_generic(core, framebuffer + 16)?;
                read_generic(core, buf)
            };
            let fill = |core: &mut ArmCore, framebuffer: u32, value: u32| -> Result<()> {
                let buf: u32 = read_generic(core, framebuffer + 16)?;
                write_generic(core, buf, value)
            };
            let record = Allocator::alloc(&mut core, 52)?;
            let _: u32 = core.run_function(init, &[record]).await?;

            fill(&mut core, src, 0x1234_f81f)?; // [key, 0x1234]
            fill(&mut core, dst, 0xaaaa_aaaa)?;
            let _: u32 = core.run_function(copy, &[dst, 0, 0, 2, 1, src, 0, 0, record]).await?;
            assert_eq!(pixels(&core, dst)?, 0x1234_f81f, "no pixel op: a plain copy");

            fill(&mut core, dst, 0xaaaa_aaaa)?;
            write_generic(&mut core, record + 28, proc_code | 1)?;
            let _: u32 = core.run_function(copy, &[dst, 0, 0, 2, 1, src, 0, 0, record]).await?;
            assert_eq!(pixels(&core, dst)?, 0x1234_aaaa, "the key keeps dst, the rest takes src");

            // An image record starts with its framebuffer: 2x1, 32bpp, [opaque magenta, #123456].
            let argb = Allocator::alloc(&mut core, 8)?;
            write_generic(&mut core, argb, [0xffff_00ffu32, 0xff12_3456])?;
            let image = Allocator::alloc(&mut core, 20)?;
            write_generic(&mut core, image, [2u32, 1, 8, 32, argb])?;
            fill(&mut core, dst, 0xaaaa_aaaa)?;
            let _: u32 = core.run_function(draw, &[dst, 0, 0, 2, 1, image, 0, 0, record]).await?;
            assert_eq!(pixels(&core, dst)?, 0x11aa_aaaa, "#ff00ff is the key; #123456 lands as RGB565 0x11aa");

            done_clone.store(true, Ordering::Relaxed);
            Ok(())
        });

        while !done.load(Ordering::Relaxed) {
            system.tick()?;
        }

        Ok(())
    }

    /// `MC_grpCreateImage` stores an image at 16bpp: titles read image pixels themselves as RGB565,
    /// and a 32bpp image read that way stripes (whole title screens). A transparent pixel keeps its
    /// colour — titles key on it — and its alpha goes to an 8bpp `mask` that `MC_grpDrawImage` applies.
    #[test]
    fn wipic_create_image_stores_images_as_rgb565_with_an_alpha_mask() -> Result<()> {
        let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
        let done = Arc::new(AtomicBool::new(false));
        let done_clone = done.clone();
        let system_clone = system.clone();

        system.spawn(async move || {
            let (jvm, mut core, _) = init_jvm(&system_clone).await?;
            register_wipic_svc_handler(&mut core, &system_clone, &jvm)?;
            let create = core.make_svc_stub(SVC_CATEGORY_WIPIC, WIPICSvcId::CreateImage)?;
            let create_framebuffer = core.make_svc_stub(SVC_CATEGORY_WIPIC, WIPICSvcId::CreateOffscreenFramebuffer)?;
            let init = core.make_svc_stub(SVC_CATEGORY_WIPIC, WIPICSvcId::InitContext)?;
            let draw = core.make_svc_stub(SVC_CATEGORY_WIPIC, WIPICSvcId::DrawImage)?;

            let create_image = async |core: &mut ArmCore, argb: [u32; 2]| -> Result<(u32, WIPICImage, u32)> {
                let png = encode_png(&VecImageBuffer::<ArgbPixel>::from_raw(2, 1, argb.to_vec()))?;
                let data = Allocator::alloc(core, png.len() as u32)?;
                core.write_bytes(data, &png)?;
                let out = Allocator::alloc(core, 4)?;
                let _: u32 = core.run_function(create, &[out, data, 0, png.len() as u32]).await?;
                let handle: u32 = read_generic(core, out)?;
                let image: WIPICImage = read_generic(core, handle)?;
                let first: u32 = read_generic(core, image.img.buf.0)?;
                Ok((handle, image, first))
            };

            let (_, opaque, pixels) = create_image(&mut core, [0xff12_3456, 0xffff_00ff]).await?;
            assert_eq!((opaque.img.bpp, opaque.img.bpl), (16, 4));
            assert_eq!(pixels, 0xf81f_11aa, "#123456 and #ff00ff as RGB565, as the title reads them");
            assert_eq!(opaque.mask.buf.0, 0, "an opaque image needs no mask");

            let (handle, transparent, pixels) = create_image(&mut core, [0x00ff_00ff, 0xff12_3456]).await?;
            assert_eq!((transparent.img.bpp, transparent.img.bpl), (16, 4));
            assert_eq!(pixels, 0x11aa_f81f, "the transparent pixel keeps its colour: titles key on it");
            assert_eq!((transparent.mask.bpp, transparent.mask.bpl), (8, 2));
            let alpha: u16 = read_generic(&core, transparent.mask.buf.0)?;
            assert_eq!(alpha, 0xff00);

            let dst: u32 = core.run_function(create_framebuffer, &[2, 1]).await?;
            let dst_buf: u32 = read_generic(&core, dst + 16)?;
            write_generic(&mut core, dst_buf, 0xaaaa_aaaau32)?;
            let record = Allocator::alloc(&mut core, 52)?;
            let _: u32 = core.run_function(init, &[record]).await?;
            let _: u32 = core.run_function(draw, &[dst, 0, 0, 2, 1, handle, 0, 0, record]).await?;
            let drawn: u32 = read_generic(&core, dst_buf)?;
            assert_eq!(drawn, 0x11aa_aaaa, "the masked pixel leaves dst, the opaque one lands");

            // The same through a title's pixel-op proc, here `return src` (movs r0,r1; bx lr).
            let (handle, _, _) = create_image(&mut core, [0x0012_3456, 0xffff_00ff]).await?;
            let proc_code = Allocator::alloc(&mut core, 4)?;
            write_generic(&mut core, proc_code, [0x0008u16, 0x4770])?;
            write_generic(&mut core, record + 28, proc_code | 1)?;
            write_generic(&mut core, dst_buf, 0xaaaa_aaaau32)?;
            let _: u32 = core.run_function(draw, &[dst, 0, 0, 2, 1, handle, 0, 0, record]).await?;
            let drawn: u32 = read_generic(&core, dst_buf)?;
            assert_eq!(drawn, 0xf81f_aaaa, "the proc never sees the masked pixel");

            done_clone.store(true, Ordering::Relaxed);
            Ok(())
        });

        while !done.load(Ordering::Relaxed) {
            system.tick()?;
        }

        Ok(())
    }

    /// A clet's text hangs from the `y` it gives: no ink above that row, ink in the rows a font's height below it.
    ///
    /// 1045007289d8 centres a label in a 19-row button at `button.y + 4`. Read as a baseline (the shared
    /// reading, right for KTF) the label's ink started ten rows higher, across the button's top edge.
    #[test]
    fn wipic_draw_string_hangs_the_text_from_its_y() -> Result<()> {
        let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
        let done = Arc::new(AtomicBool::new(false));
        let done_clone = done.clone();
        let system_clone = system.clone();

        system.spawn(async move || {
            let (jvm, mut core, _) = init_jvm(&system_clone).await?;
            register_wipic_svc_handler(&mut core, &system_clone, &jvm)?;
            let create = core.make_svc_stub(SVC_CATEGORY_WIPIC, WIPICSvcId::CreateOffscreenFramebuffer)?;
            let init = core.make_svc_stub(SVC_CATEGORY_WIPIC, WIPICSvcId::InitContext)?;
            let set = core.make_svc_stub(SVC_CATEGORY_WIPIC, WIPICSvcId::SetContext)?;
            let draw = core.make_svc_stub(SVC_CATEGORY_WIPIC, WIPICSvcId::DrawString)?;

            let dst: u32 = core.run_function(create, &[32, 48]).await?;
            let record = Allocator::alloc(&mut core, 52)?;
            let _: u32 = core.run_function(init, &[record]).await?;
            let _: u32 = core.run_function(set, &[record, 1, 0xffff]).await?; // FgPixelIdx, white
            let text = Allocator::alloc(&mut core, 4)?;
            core.write_bytes(text, &[0xb0, 0xa1, 0])?; // 가
            let _: u32 = core.run_function(draw, &[dst, 2, 16, text, -1i32 as u32, record]).await?;

            let (bpl, buf): (u32, u32) = (read_generic(&core, dst + 8)?, read_generic(&core, dst + 16)?);
            let mut inked = Vec::new();
            for y in 0..48u32 {
                for x in 0..32u32 {
                    if read_generic::<u16, _>(&core, buf + y * bpl + x * 2)? != 0 {
                        inked.push(y);
                        break;
                    }
                }
            }
            let (first, last) = (*inked.first().expect("the glyph left ink"), *inked.last().unwrap());
            assert!(first >= 16, "no ink above the y the clet gave (first inked row {first})");
            assert!(last < 16 + 14, "the glyph ends within a font's height of it (last inked row {last})");

            done_clone.store(true, Ordering::Relaxed);
            Ok(())
        });

        while !done.load(Ordering::Relaxed) {
            system.tick()?;
        }

        Ok(())
    }

    /// WIPIC `0xf0` draws the closed outline through its points in the foreground pixel (current
    /// implementation — outline vs fill is unresolved, see `handle_wipic_svc`).
    ///
    /// An LGT title calls it mid-tutorial with `(dst, xs, ys, 4)`; with no row that call was fatal.
    #[test]
    fn wipic_0xf0_draws_the_polygon_outline() -> Result<()> {
        let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
        let done = Arc::new(AtomicBool::new(false));
        let done_clone = done.clone();
        let system_clone = system.clone();

        system.spawn(async move || {
            let (jvm, mut core, _) = init_jvm(&system_clone).await?;
            register_wipic_svc_handler(&mut core, &system_clone, &jvm)?;
            assert_eq!(WIPICSvcId::DrawPolygon as u32, 0xf0);
            let create = core.make_svc_stub(SVC_CATEGORY_WIPIC, WIPICSvcId::CreateOffscreenFramebuffer)?;
            let init = core.make_svc_stub(SVC_CATEGORY_WIPIC, WIPICSvcId::InitContext)?;
            let set = core.make_svc_stub(SVC_CATEGORY_WIPIC, WIPICSvcId::SetContext)?;
            let polygon = core.make_svc_stub(SVC_CATEGORY_WIPIC, WIPICSvcId::DrawPolygon)?;

            let dst: u32 = core.run_function(create, &[5, 5]).await?;
            let record = Allocator::alloc(&mut core, 52)?;
            let _: u32 = core.run_function(init, &[record]).await?;
            let _: u32 = core.run_function(set, &[record, 1, 0xffff]).await?; // FgPixelIdx, white
            let xs = Allocator::alloc(&mut core, 16)?;
            let ys = Allocator::alloc(&mut core, 16)?;
            write_generic(&mut core, xs, [0i32, 4, 4, 0])?;
            write_generic(&mut core, ys, [0i32, 0, 4, 4])?;
            let _: u32 = core.run_function(polygon, &[dst, xs, ys, 4, record]).await?;

            let (bpl, buf): (u32, u32) = (read_generic(&core, dst + 8)?, read_generic(&core, dst + 16)?);
            let pixel = |x: u32, y: u32| read_generic::<u16, _>(&core, buf + y * bpl + x * 2);
            assert_eq!(pixel(2, 0)?, 0xffff, "top edge");
            assert_eq!(pixel(0, 2)?, 0xffff, "the closing edge back to the first point");
            assert_eq!(pixel(2, 2)?, 0, "the current implementation draws the outline (fill unresolved)");

            done_clone.store(true, Ordering::Relaxed);
            Ok(())
        });

        while !done.load(Ordering::Relaxed) {
            system.tick()?;
        }

        Ok(())
    }

    /// The ids named 2026-09-30 answer through the SVC table, and an id still unmapped names its arguments.
    ///
    /// Eight LGT titles stopped on `Unknown LGT WIPIC SVC id` 809 · 1100 · 1212 · 2000 (and next on 830 · 410), each at a call site
    /// read from the image (see each id in `svc_ids`). The answers are the no-device ones: no socket (-1),
    /// an empty data-store list, and accepted UIC/media calls. The unmapped-id message carries r0–r3 and lr
    /// because without them each id cost a debugger rerun of the title before its call site could be read.
    #[test]
    fn wipic_svc_ids_named_from_call_sites_answer() -> Result<()> {
        let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
        let done = Arc::new(AtomicBool::new(false));
        let done_clone = done.clone();
        let system_clone = system.clone();

        system.spawn(async move || {
            let (jvm, mut core, _) = init_jvm(&system_clone).await?;
            register_wipic_svc_handler(&mut core, &system_clone, &jvm)?;

            for (id, number) in [(WIPICSvcId::Socket, 602), (WIPICSvcId::SocketAlt, 2000)] {
                assert_eq!(id as u32, number);
                let stub = core.make_svc_stub(SVC_CATEGORY_WIPIC, id)?;
                assert_eq!(
                    core.run_function::<u32>(stub, &[2, 1]).await?,
                    u32::MAX,
                    "SVC {number} must answer «no socket»"
                );
            }
            for (id, number) in [
                (WIPICSvcId::UicConfigure, 809),
                (WIPICSvcId::UicSetEnable, 811),
                (WIPICSvcId::UicInsertText, 830),
                (WIPICSvcId::UicSetMaxTextSize, 833),
                (WIPICSvcId::Pause, 1211),
                (WIPICSvcId::Resume, 1212),
            ] {
                assert_eq!(id as u32, number);
                let stub = core.make_svc_stub(SVC_CATEGORY_WIPIC, id)?;
                assert_eq!(core.run_function::<u32>(stub, &[0, 0x5a, 0xf8, 0x3c]).await?, 0);
            }

            assert_eq!(WIPICSvcId::ListDataStores as u32, 1100);
            let buf = Allocator::alloc(&mut core, 16)?;
            core.write_bytes(buf, b"PHONEBOOK\0")?;
            let stub = core.make_svc_stub(SVC_CATEGORY_WIPIC, WIPICSvcId::ListDataStores)?;
            let _: u32 = core.run_function(stub, &[buf, 0xffe]).await?;
            assert_eq!(read_generic::<u8, _>(&core, buf)?, 0, "1100 must hand back an empty list");

            assert_eq!(WIPICSvcId::ListDirectory as u32, 410);
            core.write_bytes(buf, b"012\0\0")?;
            let stub = core.make_svc_stub(SVC_CATEGORY_WIPIC, WIPICSvcId::ListDirectory)?;
            assert_eq!(
                core.run_function::<u32>(stub, &[0, buf, 0x3ff, 1]).await?,
                0,
                "410's caller reads only a 0"
            );
            assert_eq!(read_generic::<u8, _>(&core, buf)?, 0, "410 must hand back an empty list");

            let stub = core.make_svc_stub(SVC_CATEGORY_WIPIC, 0x7d1u32)?;
            let err = core.run_function::<u32>(stub, &[0x11, 0x22, 0x33, 0x44]).await.unwrap_err();
            let text = alloc::format!("{err}");
            assert!(
                text.contains("Unknown LGT WIPIC SVC id 2001 (r0=0x11 r1=0x22 r2=0x33 r3=0x44 lr=0x"),
                "{text}"
            );

            done_clone.store(true, Ordering::Relaxed);
            Ok(())
        });

        while !done.load(Ordering::Relaxed) {
            system.tick()?;
        }

        Ok(())
    }

    /// upstream #1542, with the native frame it added to `handle_wipic_svc`.
    #[test]
    fn resource_calls_release_java_temporaries() -> Result<()> {
        use jvm::{ClassInstance, runtime::JavaLangString};
        use wie_backend::Options;
        use wie_util::write_null_terminated_string_bytes;

        use crate::runtime::LgtJvmSupport;

        let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
        let task_system = system.clone();
        let done = Arc::new(AtomicBool::new(false));
        let task_done = done.clone();
        system.spawn(async move || {
            let mut core = ArmCore::new(Options {
                enable_gdbserver: false,
                aot: None,
                profile: None,
            })?;
            Allocator::init(&mut core)?;
            let mut registers = core.save_context();
            registers.sp = Allocator::alloc(&mut core, 0x100)? + 0x100;
            core.restore_context(&registers);
            let jvm = LgtJvmSupport::init(&mut core, &task_system, None, &[]).await?;
            register_wipic_svc_handler(&mut core, &task_system, &jvm)?;
            let name = Allocator::alloc(&mut core, 8)?;
            write_null_terminated_string_bytes(&mut core, name, b"missing")?;
            let lookup = core.make_svc_stub(SVC_CATEGORY_WIPIC, WIPICSvcId::GetResourceId)?;
            for _ in 0..8 {
                let result: u32 = core.run_function(lookup, &[name, 0, 0, 0, 0, 0, 0, 0, 0]).await?;
                assert_eq!(result as i32, -12);
                assert!(
                    jvm.collect_garbage().unwrap() >= 2,
                    "Resource lookup strings must not accumulate in the guest frame"
                );
            }
            {
                let _frame = jvm.push_native_frame(&[]);
                let original = {
                    let _frame = jvm.push_native_frame(&[]);
                    let name = JavaLangString::from_rust_string(&jvm, "copied thread").await.unwrap();
                    jvm.new_class("java/lang/Thread", "(Ljava/lang/String;)V", (name,)).await.unwrap()
                };
                let copied = jvm.shallow_clone(&original).unwrap();
                // Only the copy remains rooted, so its runtime fields must retain the name.
                jvm.collect_garbage().unwrap();
                let thread_name: Box<dyn ClassInstance> = jvm
                    .invoke_virtual(&copied, "java/lang/Thread", "getName", "()Ljava/lang/String;", ())
                    .await
                    .unwrap();
                assert_eq!(JavaLangString::to_rust_string(&jvm, &thread_name).await.unwrap(), "copied thread");
            }
            assert!(
                jvm.collect_garbage().unwrap() >= 3,
                "The copied thread, name and character array must be released"
            );
            task_done.store(true, Ordering::Relaxed);
            Ok(())
        });
        while !done.load(Ordering::Relaxed) {
            system.tick()?;
        }
        Ok(())
    }
}
