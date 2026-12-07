use alloc::{boxed::Box, vec};

use jvm::Jvm;
use wie_backend::System;
use wie_core_arm::{ArmCore, EmulatedFunction, EmulatedFunctionParam, ResultWriter, SvcId};
use wie_util::{Result, WieError};
use wie_wipi_c::{WIPICMethodBody, WIPICResult, api::graphics::ScreenFramebufferSync};

use crate::runtime::SVC_CATEGORY_WIPIC;
use crate::runtime::svc_ids::{WIPICKernelMethodId, WIPICTableId};

mod context;
pub mod interface;
mod local_net;
mod method_table;

use context::{KtfWIPICContext, ResourceCache};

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
    context: KtfWIPICContext,
    body: WIPICMethodBody,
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

async fn handle_wipic_svc(core: &mut ArmCore, (system, jvm, resources, wide): &mut (System, Jvm, ResourceCache, bool), id: SvcId) -> Result<()> {
    let _frame = jvm.push_native_frame(&[]);
    let table_id = WIPICTableId::try_from(id.0 >> 16)?;
    let function_id = id.0 as u16;
    let (_, lr) = core.read_pc_lr()?;
    if table_id == WIPICTableId::Kernel && function_id == WIPICKernelMethodId::Reserved1 as u16 {
        return interface::get_wipic_interfaces(
            core,
            &mut KtfWIPICContext::new(core.clone(), system.clone(), jvm.clone(), resources.clone()).with_wide_graphics_context(*wide),
        )
        .await?
        .write(core, lr);
    }

    if table_id == WIPICTableId::Kernel && function_id == WIPICKernelMethodId::Reserved4 as u16 {
        let ptr_name = core.read_param(0)?;
        return interface::get_extension_interface(
            core,
            &mut KtfWIPICContext::new(core.clone(), system.clone(), jvm.clone(), resources.clone()).with_wide_graphics_context(*wide),
            ptr_name,
        )?
        .write(core, lr);
    }

    let body = method_table::get_method_body(table_id, function_id)
        .ok_or_else(|| WieError::FatalError(alloc::format!("Unknown KTF WIPIC SVC id {:#x}", id.0)))?;

    EmulatedFunction::call(
        &CMethodProxy {
            context: KtfWIPICContext::new(core.clone(), system.clone(), jvm.clone(), resources.clone()).with_wide_graphics_context(*wide),
            body,
        },
        core,
        &mut (),
    )
    .await?
    .write(core, lr)
}

/// `wide_graphics_context`: the image runs on the KTF SDK runtime (see `init::load_native`).
pub fn register_wipic_svc_handler(core: &mut ArmCore, system: &System, jvm: &Jvm, wide_graphics_context: bool) -> Result<()> {
    let resources = ResourceCache::default();

    // Clet mode presents only when this drew native pixels (see `Display`'s paint)
    let mut context =
        KtfWIPICContext::new(core.clone(), system.clone(), jvm.clone(), resources.clone()).with_wide_graphics_context(wide_graphics_context);
    let mut sync = ScreenFramebufferSync::default();
    system.set_screen_compositor(Box::new(move |current, target| {
        sync.compose(&mut context, current, target).unwrap_or_else(|err| {
            tracing::warn!("screen framebuffer compose failed: {err:?}");
            false
        })
    }));

    core.register_svc_handler(
        SVC_CATEGORY_WIPIC,
        handle_wipic_svc,
        &(system.clone(), jvm.clone(), resources, wide_graphics_context),
    )
}

#[cfg(test)]
mod tests {
    use alloc::{boxed::Box, sync::Arc, vec::Vec};
    use core::sync::atomic::{AtomicUsize, Ordering};

    use test_utils::{TestClock, TestPlatform, run_jvm_test_with_system};
    use wipi_types::{
        ktf::wipic::{WIPICGraphicsInterface, WIPICInterface},
        wipic::WIPICFramebuffer,
    };

    use wie_backend::Options;
    use wie_core_arm::{Allocator, ArmCore};
    use wie_util::{Result, read_generic, write_generic};

    use super::{SVC_CATEGORY_WIPIC, WIPICKernelMethodId, WIPICTableId, register_wipic_svc_handler};

    /// `MC_imSetCurrentMode` / `MC_imHandleInput` through both table slots a guest reaches them by,
    /// as 30c7bd6fb01b's name prompt drives them (docs/report/0686): mode 3 is 한글, a digit composes
    /// 천지인 in buf2, the character it finishes comes back in buf1, and 0x9d (that title's OK)
    /// commits what is composing. Each size holds its buffer's on entry and the text's on return.
    #[test]
    fn native_input_composes_and_commits_keypad_text() -> Result<()> {
        let clock = TestClock::new();
        run_jvm_test_with_system(
            Box::new([]),
            Box::new(TestPlatform::with_clock(clock.clone())),
            |jvm, system| async move {
                let mut core = ArmCore::new(Options {
                    enable_gdbserver: false,
                    aot: None,
                    profile: None,
                })
                .unwrap();
                Allocator::init(&mut core).unwrap();
                let mut registers = core.save_context();
                registers.sp = Allocator::alloc(&mut core, 0x100).unwrap() + 0x100;
                core.restore_context(&registers);
                register_wipic_svc_handler(&mut core, &system, &jvm, false).unwrap();
                let get_interfaces = core
                    .make_svc_stub(SVC_CATEGORY_WIPIC, WIPICTableId::Kernel.function_id(WIPICKernelMethodId::Reserved1))
                    .unwrap();
                let interfaces: u32 = core.run_function(get_interfaces, &[]).await.unwrap();
                let interfaces: WIPICInterface = read_generic(&core, interfaces).unwrap();
                let handle_input: u32 = read_generic(&core, interfaces.interface_3).unwrap();
                let graphics: WIPICGraphicsInterface = read_generic(&core, interfaces.graphics_interface).unwrap();
                let buffer = Allocator::alloc(&mut core, 24).unwrap();
                for function in [handle_input, graphics.handle_input] {
                    // (key, event, buf1 capacity) -> (committed, composing); bytes past the text stay the caller's.
                    let press = async |core: &mut ArmCore, key: u8, event: u32, capacity: i32| -> (Vec<u8>, Vec<u8>) {
                        write_generic(core, buffer, [0xabu8; 8]).unwrap();
                        write_generic(core, buffer + 8, capacity).unwrap();
                        write_generic(core, buffer + 12, [0xcdu8; 8]).unwrap();
                        write_generic(core, buffer + 20, 8i32).unwrap();
                        let handled: u32 = core
                            .run_function(function, &[u32::from(key), event, buffer, buffer + 8, buffer + 12, buffer + 20])
                            .await
                            .unwrap();
                        let (n1, n2) = (
                            read_generic::<i32, _>(core, buffer + 8).unwrap() as usize,
                            read_generic::<i32, _>(core, buffer + 20).unwrap() as usize,
                        );
                        let committed: [u8; 8] = read_generic(core, buffer).unwrap();
                        let composing: [u8; 8] = read_generic(core, buffer + 12).unwrap();
                        assert!(committed[n1..].iter().all(|byte| *byte == 0xab));
                        assert!(composing[n2..].iter().all(|byte| *byte == 0xcd));
                        assert_eq!(handled, u32::from(n1 + n2 > 0));
                        (committed[..n1].to_vec(), composing[..n2].to_vec())
                    };
                    let text = |committed: &[u8], composing: &[u8]| (committed.to_vec(), composing.to_vec());

                    assert_eq!(core.run_function::<u32>(graphics.set_current_mode, &[3]).await.unwrap(), 0); // 한글
                    assert_eq!(core.run_function::<u32>(graphics.get_current_mode, &[]).await.unwrap(), 3);
                    assert_eq!(press(&mut core, b'4', 2, 8).await, text(b"", &[0xa4, 0xa1])); // ㄱ
                    assert_eq!(press(&mut core, b'1', 2, 8).await, text(b"", &[0xb1, 0xe2])); // 기
                    assert_eq!(press(&mut core, b'2', 2, 8).await, text(b"", &[0xb0, 0xa1])); // 가
                    assert_eq!(press(&mut core, b'2', 3, 8).await, text(b"", b"")); // release
                    assert_eq!(press(&mut core, b'2', 4, 8).await, text(b"", b"")); // repeat
                    assert_eq!(press(&mut core, b'5', 2, 8).await, text(b"", &[0xb0, 0xa3])); // 간
                    assert_eq!(press(&mut core, b'1', 2, 8).await, text(&[0xb0, 0xa1], &[0xb4, 0xcf])); // 가 + 니
                    assert_eq!(press(&mut core, 0x9d, 2, 8).await, text(&[0xb4, 0xcf], b"")); // 니
                    assert_eq!(press(&mut core, 0x9d, 2, 8).await, text(b"", b""));

                    // ㆍ is half a vowel: the character before it stays composing until the next stroke
                    // joins them (거), or takes its final consonant along (간 ㆍ ㅣ → 가너).
                    assert_eq!(press(&mut core, b'4', 2, 8).await, text(b"", &[0xa4, 0xa1])); // ㄱ
                    assert_eq!(press(&mut core, b'2', 2, 8).await, text(b"", &[0xa4, 0xa1, 0xa4, 0xfd])); // ㄱㆍ
                    assert_eq!(press(&mut core, b'1', 2, 8).await, text(b"", &[0xb0, 0xc5])); // 거
                    assert_eq!(press(&mut core, 0x9d, 2, 1).await, text(b"", b"")); // size 1: no half of 거
                    for (key, composing) in [(b'4', [0xa4, 0xa1]), (b'1', [0xb1, 0xe2]), (b'2', [0xb0, 0xa1]), (b'5', [0xb0, 0xa3])] {
                        assert_eq!(press(&mut core, key, 2, 8).await, text(b"", &composing)); // ㄱ 기 가 간
                    }
                    assert_eq!(press(&mut core, b'2', 2, 8).await, text(b"", &[0xb0, 0xa3, 0xa4, 0xfd])); // 간ㆍ
                    assert_eq!(press(&mut core, b'1', 2, 8).await, text(&[0xb0, 0xa1], &[0xb3, 0xca])); // 가 + 너
                    assert_eq!(press(&mut core, 0x9d, 2, 8).await, text(&[0xb3, 0xca], b"")); // 너

                    assert_eq!(core.run_function::<u32>(graphics.set_current_mode, &[0]).await.unwrap(), 0); // EN/L
                    assert_eq!(press(&mut core, b'2', 2, 8).await, text(b"", b"A"));
                    assert_eq!(press(&mut core, b'2', 2, 8).await, text(b"", b"B"));
                    clock.advance(1500);
                    assert_eq!(press(&mut core, b'2', 2, 8).await, text(b"B", b"A"));

                    assert_eq!(core.run_function::<u32>(graphics.set_current_mode, &[2]).await.unwrap(), 0); // N123
                    assert_eq!(press(&mut core, b'7', 2, 8).await, text(b"7", b""));
                    assert_eq!(press(&mut core, b'7', 2, 0).await, text(b"", b""));
                    assert_eq!(core.run_function::<u32>(graphics.set_current_mode, &[4]).await.unwrap(), u32::MAX);
                    assert_eq!(core.run_function::<u32>(graphics.get_current_mode, &[]).await.unwrap(), 2);
                }
                Ok(())
            },
        )
    }

    #[test]
    fn native_screen_flush_presents_guest_framebuffer() -> Result<()> {
        let paints = Arc::new(AtomicUsize::new(0));
        let observed_paints = paints.clone();
        let platform = TestPlatform::with_paint_handler(move |image| {
            assert_eq!((image.width(), image.height()), (3, 2));
            let expected = [(255, 0, 0), (0, 255, 0)][observed_paints.fetch_add(1, Ordering::Relaxed)];
            let pixel = image.get_pixel(2, 1);
            assert_eq!((pixel.r, pixel.g, pixel.b), expected);
        });
        run_jvm_test_with_system(Box::new([]), Box::new(platform), |jvm, system| async move {
            system.platform().screen().resize(3, 2).unwrap();
            let mut core = ArmCore::new(Options {
                enable_gdbserver: false,
                aot: None,
                profile: None,
            })
            .unwrap();
            Allocator::init(&mut core).unwrap();
            let mut registers = core.save_context();
            registers.sp = Allocator::alloc(&mut core, 0x100).unwrap() + 0x100;
            core.restore_context(&registers);
            register_wipic_svc_handler(&mut core, &system, &jvm, false).unwrap();
            let get_interfaces = core
                .make_svc_stub(SVC_CATEGORY_WIPIC, WIPICTableId::Kernel.function_id(WIPICKernelMethodId::Reserved1))
                .unwrap();
            let interfaces: u32 = core.run_function(get_interfaces, &[]).await.unwrap();
            let interfaces: WIPICInterface = read_generic(&core, interfaces).unwrap();
            let graphics: WIPICGraphicsInterface = read_generic(&core, interfaces.graphics_interface).unwrap();
            let framebuffer: u32 = core.run_function(graphics.get_screen_framebuffer, &[0]).await.unwrap();
            let framebuffer_data: u32 = read_generic(&core, framebuffer).unwrap();
            let framebuffer: WIPICFramebuffer = read_generic(&core, framebuffer_data + 8).unwrap();
            let pixels: u32 = read_generic(&core, framebuffer.buf.0).unwrap();
            let flush: u32 = read_generic(&core, interfaces.interface_12 + 4).unwrap();
            for color in [0xf800u16, 0x07e0u16] {
                write_generic(&mut core, pixels + 8 + 10, color).unwrap();
                core.run_function::<u32>(flush, &[]).await.unwrap();
            }
            Ok(())
        })?;
        assert_eq!(paints.load(Ordering::Relaxed), 2);
        Ok(())
    }
}
