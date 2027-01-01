#![no_std]
extern crate alloc;

mod filesystem;
mod host;
mod jvm;
mod ledger;
mod native_executor;
mod platform;
mod zip;

pub use self::{
    filesystem::MemoryFilesystem,
    host::{FRAME_MS, FrameHost},
    jvm::{run_jvm_test, run_jvm_test_until_exit, run_jvm_test_with_runner, run_jvm_test_with_system},
    ledger::{LEDGER, assert_ledger_lists, hex, ledger_keys},
    native_executor::TestNativeExecutor,
    platform::{TestClock, TestPlatform, TestPlatformEvent, TestScreen, guest_line_complete},
    zip::stored_zip,
};

/// `futures::FutureExt::now_or_never`, for tests of a crate that has no `futures`: a future's output when
/// its first poll gives it. No store of `TestPlatform` waits.
pub trait NowOrNever: core::future::Future + Sized {
    fn now_or_never(self) -> Option<Self::Output> {
        let mut context = core::task::Context::from_waker(core::task::Waker::noop());
        match core::pin::pin!(self).poll(&mut context) {
            core::task::Poll::Ready(output) => Some(output),
            core::task::Poll::Pending => None,
        }
    }
}

impl<F: core::future::Future> NowOrNever for F {}
