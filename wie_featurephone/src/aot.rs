//! EXPERIMENT (docs/report — fpperf E2, not landed): upstream's browser ARM AOT executor
//! (`wie-web/src/rust/aot.rs`) ported to this host, without the IndexedDB cache and without a JS
//! snippet (this build is `wasm-bindgen --target web` with two artifact files). Opt-in at runtime:
//! `globalThis.__wie_aot = true` before `new WieEmulator(…)`.
//!
//! fork rules (docs/report/0607 §6 · 0608 · 0609): the generated code counts `RunFrame::budget`
//! (`wie-core-arm-wasm`, this branch), and a fault below `NULL_READ_LIMIT` goes back to the interpreter.
use std::{cell::RefCell, collections::HashMap, rc::Rc};

use futures::channel::oneshot;
use js_sys::{Function, Object, Promise, Reflect, Uint8Array, WebAssembly};
use wasm_bindgen::{JsCast, prelude::*};
use wasm_bindgen_futures::{JsFuture, spawn_local};
use wie_core_arm_aot::{
    CompileRequest, CompiledArtifact, CompiledExecutor, CompiledExit, CompiledHandle, CompiledRegion, ExecutionAccess, NULL_READ_LIMIT,
    PreparationFuture, RunFrame,
};
use wie_core_arm_wasm::{Compiler, WasmArtifact};
use wie_util::{Result as WieResult, WieError};

thread_local! {
    // [executes, dispatch, end, interpret_one, guest_fault, null_reads]
    static COUNTS: RefCell<[f64; 6]> = const { RefCell::new([0.0; 6]) };
}

/// Measurement only: executor calls and how they ended, since the page loaded.
#[wasm_bindgen]
pub fn aot_counts() -> Vec<f64> {
    COUNTS.with(|counts| counts.borrow().to_vec())
}

fn stat(key: &str, value: f64) {
    let global = js_sys::global();
    let stats = Reflect::get(&global, &"__wie_aot_stats".into()).ok().filter(|v| v.is_object()).unwrap_or_else(|| {
        let object: JsValue = js_sys::Array::new().into();
        let _ = Reflect::set(&global, &"__wie_aot_stats".into(), &object);
        object
    });
    let entry = js_sys::Array::of2(&key.into(), &value.into());
    stats.unchecked_ref::<js_sys::Array>().push(&entry);
}

#[derive(Default)]
pub struct WasmExecutor {
    modules: Rc<RefCell<HashMap<u32, (Function, usize)>>>,
    next_module: u32,
}

// The browser host is single-agent: JS handles and synchronous borrowed execution
// contexts never leave its main thread.
unsafe impl Send for WasmExecutor {}

impl CompiledExecutor for WasmExecutor {
    fn prepare(&mut self, request: CompileRequest) -> PreparationFuture {
        let weak = Rc::downgrade(&self.modules);
        let module = self.next_module;
        self.next_module += 1;
        let (sender, receiver) = oneshot::channel();
        spawn_local(async move {
            let result = prepare_module(request, module).await;
            let Some(state) = weak.upgrade() else { return };
            let mut state = state.borrow_mut();
            let result = match result {
                Ok((artifact, dispatcher)) => {
                    if !artifact.regions.is_empty() {
                        state.insert(module, (dispatcher, artifact.regions.len()));
                    }
                    Ok(artifact)
                }
                Err(error) => Err(WieError::FatalError(format!("ARM AOT preparation: {error:?}"))),
            };
            if sender.send(result).is_err() {
                state.remove(&module);
            }
        });
        // Only the Send receiver crosses the host initialization future's await.
        Box::pin(async move { receiver.await.map_err(|_| WieError::FatalError("ARM AOT owner was dropped".into()))? })
    }

    fn release(&mut self, handle: CompiledHandle) {
        let mut modules = self.modules.borrow_mut();
        if let Some(entry) = modules.get_mut(&handle.module) {
            entry.1 -= 1;
            if entry.1 == 0 {
                modules.remove(&handle.module);
            }
        }
    }

    fn execute(&mut self, handle: CompiledHandle, frame: &mut RunFrame, access: &mut dyn ExecutionAccess) -> WieResult<CompiledExit> {
        let state = self.modules.borrow();
        let (function, _) = state
            .get(&handle.module)
            .ok_or_else(|| WieError::FatalError("compiled dispatcher is unavailable".into()))?;
        let mut context = ExecutionContext {
            access,
            frame,
            module: handle.module,
        };
        let frame_ptr = context.frame as u32;
        let context_ptr = &mut context as *mut ExecutionContext<'_> as u32;
        let result = function.call3(&JsValue::NULL, &frame_ptr.into(), &context_ptr.into(), &handle.slot.into());
        let fault_address = unsafe { (*context.frame).fault_address };
        drop(state);
        let exit = match result {
            Ok(value) => match value.as_f64() {
                Some(0.0) => CompiledExit::Dispatch,
                Some(3.0) => CompiledExit::End,
                Some(4.0) => CompiledExit::InterpretOne,
                // fork: a null-page access goes back to the interpreter — a read gets its 0 there, a write
                // faults there as it did here (docs/report/0608 · wie-core-arm-native/src/lib.rs).
                Some(6.0) if fault_address < NULL_READ_LIMIT => {
                    COUNTS.with(|counts| counts.borrow_mut()[5] += 1.0);
                    CompiledExit::InterpretOne
                }
                Some(6.0) => CompiledExit::GuestFault,
                _ => return Err(WieError::FatalError(format!("compiled ABI returned invalid exit: {value:?}"))),
            },
            Err(error) => return Err(WieError::FatalError(format!("generated code trapped: {error:?}"))),
        };
        COUNTS.with(|counts| {
            let mut counts = counts.borrow_mut();
            counts[0] += 1.0;
            counts[match exit {
                CompiledExit::Dispatch => 1,
                CompiledExit::End => 2,
                CompiledExit::InterpretOne => 3,
                CompiledExit::GuestFault => 4,
            }] += 1.0;
        });
        Ok(exit)
    }
}

async fn prepare_module(request: CompileRequest, module: u32) -> Result<(CompiledArtifact, Function), JsValue> {
    let started = js_sys::Date::now();
    let mut group_started = started;
    let mut compiler = Compiler::new(request);
    loop {
        preparation_checkpoint(&mut group_started).await?;
        if compiler.step().map_err(|error| JsValue::from_str(&error))? {
            break;
        }
    }
    let WasmArtifact { mut chunks, manifest } = compiler.finish();
    let regions: Vec<_> = manifest
        .into_iter()
        .enumerate()
        .map(|(slot, manifest)| CompiledRegion {
            manifest,
            handle: CompiledHandle { module, slot: slot as u32 },
        })
        .collect();
    // Move the module chunk by chunk into one JS-owned buffer, so Wasm memory never holds a second full copy.
    let buffer = Uint8Array::new_with_length(chunks.iter().map(Vec::len).sum::<usize>() as u32);
    let mut offset = 0;
    while let Some(chunk) = chunks.pop_front() {
        preparation_checkpoint(&mut group_started).await?;
        buffer.subarray(offset, offset + chunk.len() as u32).copy_from(&chunk);
        offset += chunk.len() as u32;
    }
    let translated = js_sys::Date::now();
    let dispatcher = prepare_dispatcher(&buffer, regions.len()).await?;
    let ready = js_sys::Date::now();
    stat("module", f64::from(module));
    stat("regions", regions.len() as f64);
    stat("bytes", f64::from(buffer.length()));
    stat("translate_ms", translated - started);
    stat("compile_warm_ms", ready - translated);
    Ok((CompiledArtifact { regions }, dispatcher))
}

fn yield_to_main_thread() -> Promise {
    // Message tasks yield the main thread without the nested-timer clamp.
    Promise::new(&mut |resolve, _| {
        if let Ok(channel) = web_sys::MessageChannel::new() {
            channel.port1().set_onmessage(Some(&resolve));
            let _ = channel.port2().post_message(&JsValue::NULL);
        }
    })
}

async fn preparation_checkpoint(group_started: &mut f64) -> Result<(), JsValue> {
    if js_sys::Date::now() - *group_started >= 4.0 {
        JsFuture::from(yield_to_main_thread()).await?;
        *group_started = js_sys::Date::now();
    }
    Ok(())
}

async fn prepare_dispatcher(bytes: &Uint8Array, region_count: usize) -> Result<Function, JsValue> {
    let mut warmup = Box::new(RunFrame {
        cpsr: 0x1f,
        end: 0x1000,
        ..RunFrame::default()
    });
    warmup.regs[15] = 0x1000;
    let imports = execution_imports()?;
    let compile_started = js_sys::Date::now();
    let module = JsFuture::from(WebAssembly::compile(bytes)).await?;
    let instance: WebAssembly::Instance = JsFuture::from(WebAssembly::instantiate_module(module.unchecked_ref(), &imports)).await?.dyn_into()?;
    stat("wasm_compile_ms", js_sys::Date::now() - compile_started);
    let dispatcher: Function = Reflect::get(&instance.exports(), &"dispatch".into())?.dyn_into()?;
    let frame = &mut *warmup as *mut RunFrame as u32;
    let mut group_started = js_sys::Date::now();
    for slot in 0..region_count.max(1) as u32 {
        // The boxed host frame has PC and return address 0x1000: no guest context is needed.
        let exit = dispatcher.call3(&JsValue::NULL, &frame.into(), &0.into(), &slot.into())?;
        if exit.as_f64() != Some(3.0) {
            return Err(JsValue::from_str(&format!("compiled region {slot} failed return-boundary warmup")));
        }
        preparation_checkpoint(&mut group_started).await?;
    }
    Ok(dispatcher)
}

fn execution_imports() -> Result<Object, JsValue> {
    let exports = wasm_bindgen::exports();
    let wie = Object::new();
    Reflect::set(&wie, &"memory".into(), &wasm_bindgen::memory())?;
    for (import, export) in [
        ("pages", "wie_aot_pages"),
        ("word_range", "wie_aot_word_range"),
        ("resolve", "wie_aot_resolve"),
    ] {
        Reflect::set(&wie, &import.into(), &Reflect::get(&exports, &export.into())?)?;
    }
    let imports = Object::new();
    Reflect::set(&imports, &"wie".into(), &wie)?;
    Ok(imports)
}

struct ExecutionContext<'a> {
    access: &'a mut dyn ExecutionAccess,
    frame: *mut RunFrame,
    module: u32,
}

// Only generated code calls these raw exports, synchronously within execute().
// The thin pointer addresses a borrowed context, never the trait object's data.
#[unsafe(no_mangle)]
unsafe extern "C" fn wie_aot_pages(access: u32) -> u32 {
    let context = unsafe { &mut *(access as *mut ExecutionContext<'_>) };
    context.access.pages().as_mut_ptr() as u32
}

const _: () = {
    assert!(core::mem::size_of::<wie_core_arm_aot::MemoryPage>() == 4);
    assert!(core::mem::offset_of!(wie_core_arm_aot::MemoryPage, bytes) == 0);
};

#[unsafe(no_mangle)]
unsafe extern "C" fn wie_aot_resolve(access: u32, pc: u32, cpsr: u32) -> u32 {
    let context = unsafe { &*(access as *const ExecutionContext<'_>) };
    // Other modules resume through the engine's entry map, never this module's local table.
    context
        .access
        .resolve(pc, cpsr)
        .filter(|handle| handle.module == context.module)
        .map_or(u32::MAX, |handle| handle.slot)
}

#[unsafe(no_mangle)]
unsafe extern "C" fn wie_aot_word_range(access: u32, address: u32, words: u32) -> u64 {
    let context = unsafe { &mut *(access as *mut ExecutionContext<'_>) };
    let Some((first, second)) = context.access.word_range(address, words) else {
        return 0;
    };
    // ExecutionAccess is a safe, public trait: validate its spans before exposing unchecked Wasm accesses.
    if first.is_empty() || !first.len().is_multiple_of(4) || first.len().checked_add(second.len()) != Some(words as usize * 4) {
        return 0;
    }
    // Generated code consumes these borrowed spans before calling another helper.
    unsafe { (*context.frame).scratch = first.len() as u32 };
    u64::from(first.as_mut_ptr() as u32) | (u64::from(second.as_mut_ptr() as u32) << 32)
}
