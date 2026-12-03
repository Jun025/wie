#![no_std]
// wie patch (README.md): the tarball's own clippy finding — `#[async_recursion]` marks a function
// `#[must_use]` whose boxed future already is. A registry crate is never linted; a workspace member
// is, with `-D warnings`.
#![allow(clippy::double_must_use)]
extern crate alloc;

mod array_class_definition;
mod array_class_instance;
mod as_any;
mod class_definition;
mod class_instance;
mod class_loader;
mod error;
mod external_roots;
mod field;
mod garbage_collector;
mod global_ref;
mod invoke_arg;
mod jvm;
mod method;
mod monitor;
mod thread;
mod value;

pub mod runtime;

/// wie patch marker. wie-jvm-support names it, so a build that silently fell back to the registry
/// crate (the `[patch.crates-io]` entry went unused) fails to compile instead — README.md.
#[doc(hidden)]
pub const WIE_PATCH: () = ();

use alloc::boxed::Box;
use core::result;

pub type Result<T> = result::Result<T, error::JavaError>;

#[async_trait::async_trait]
pub trait JvmCallback: Sync + Send {
    async fn call(&self, jvm: &Jvm, args: Box<[JavaValue]>) -> Result<JavaValue>;
}

pub use self::{
    array_class_definition::ArrayClassDefinition,
    array_class_instance::{ArrayClassInstance, ArrayRawBuffer, ArrayRawBufferMut},
    class_definition::ClassDefinition,
    class_instance::{Array, AsClassInstance, ClassInstance, ClassInstanceRef},
    class_loader::BootstrapClassLoader,
    error::JavaError,
    external_roots::ExternalRoots,
    field::Field,
    global_ref::GlobalRef,
    jvm::{Jvm, NativeFrame, ResolvedField, ResolvedInstanceField, ResolvedMethod, ResolvedVirtualMethod},
    method::Method,
    monitor::{MonitorWait, MonitorWaitTimeout},
    value::{JavaChar, JavaValue},
};
