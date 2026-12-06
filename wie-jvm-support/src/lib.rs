#![no_std]
extern crate alloc;

mod class_patches;
mod context;
pub mod gc_clock;
pub mod guest_roots;
mod hardening;
mod jvm_implementation;
pub mod native;
mod runtime;

use alloc::{borrow::ToOwned, boxed::Box, format, sync::Arc, vec::Vec};

use jvm::{
    ClassInstance, JavaError, JavaValue, Jvm, Result as JvmResult,
    runtime::{JavaIoInputStream, JavaLangClassLoader, JavaLangString},
};
use rustjava_runtime::Runtime;

use wie_backend::System;
use wie_util::{Result, WieError};

pub use context::{WieJavaClassProto, WieJvmContext};
pub use jvm_implementation::{JvmImplementation, RustJavaJvmImplementation};
use runtime::{DefinedClasses, JvmRuntime};

// The JVM must be the vendored `patches/jvm` (a frame's root list drops its repeats), not the registry
// crate. A `[patch.crates-io]` entry whose version no longer satisfies the workspace's exact `jvm` pin is
// dropped — with no warning while that directory is a workspace member — and the build stays green on
// the registry crate. Only the patched crate exports this marker, so that fallback is a compile error
// here. What to do: patches/jvm/README.md.
const _: () = jvm::WIE_PATCH;

pub static WIE_RUSTJAR: &str = "wie.rustjar";

/// Separator for `java.class.path`.
///
/// `ClassLoader.getSystemClassLoader` splits that property with `java.io.File.pathSeparator`,
/// which RustJava defines as `;` on Windows and `:` everywhere else. Hardcoding `:` makes the
/// whole class path parse as ONE entry on Windows: no element ends in `.rustjar`, so
/// `RustJarClassLoader` finds nothing and the first runtime class lookup unwraps a null.
/// That failure is invisible on macOS/Linux — `path_separator_matches_the_runtime` keeps the
/// two definitions in sync from any host.
const PATH_SEPARATOR: &str = path_separator(cfg!(windows));

const fn path_separator(windows: bool) -> &'static str {
    if windows { ";" } else { ":" }
}

struct SeverOnDrop(DefinedClasses);

impl Drop for SeverOnDrop {
    fn drop(&mut self) {
        self.0.sever();
    }
}

pub struct JvmSupport;

impl JvmSupport {
    pub async fn new_jvm<T>(
        system: &System,
        jar_name: Option<&str>,
        protos: Box<[Box<[WieJavaClassProto]>]>,
        properties: &[(&str, &str)],
        implementation: T,
    ) -> Result<Jvm>
    where
        T: JvmImplementation + Sync + Send + 'static,
    {
        let external_roots = implementation.external_roots();
        let runtime = JvmRuntime::new(system.clone(), implementation, protos);

        // fork: `rt.rustjar` is not on the class path. Every class it holds is the bootstrap loader's
        // (below), and `ClassLoader.loadClass` asks that one first — so the entry only made
        // `RustJarClassLoader` ask `find_rustjar_class` a second time for each class the bootstrap had
        // just missed. At the 0.5.1 pin one ask built all 271 runtime class protos to find none:
        // 44 of an SKT boot's 151 asks, 10 to 16% of its CPU to the first paint (docs/report/0627).
        // Since 0.6.0 an ask is a lookup by name, and the second one is still nothing to pay for.
        let class_path = if let Some(x) = jar_name {
            // The jar host code reads resources out of directly (`System::jar_resource`).
            system.set_class_path_jar(x);
            format!("{WIE_RUSTJAR}{PATH_SEPARATOR}{x}")
        } else {
            WIE_RUSTJAR.into()
        };

        let properties = [
            ("file.encoding", "EUC-KR"),
            ("java.class.path", &class_path),
            // fork: `Class.getResourceAsStream` takes a relative name from the jar root first on every
            // carrier — the order `hardening::resource_from_midlet_jar` has always given, which retries
            // from the class's package itself. Without this the pin's own body starts at the package
            // (upstream sets it for SKT alone).
            ("rustjava.class.resource.mode", "root"),
            //("rustjava.disable_explicit_gc", "true"),
        ]
        .iter()
        .chain(properties.iter())
        .copied()
        .collect();
        // Owned by the JVM alone, so it drops with it — see `DefinedClasses`.
        let sever = SeverOnDrop(runtime.classes.clone());
        let jvm = Jvm::new(
            rustjava_runtime::get_bootstrap_class_loader(Box::new(runtime.clone())),
            move || {
                let _ = &sever;
                runtime.current_task_id()
            },
            properties,
            external_roots,
        )
        .await
        .map_err(|x| WieError::FatalError(format!("Failed to create JVM: {x}")))?;

        Ok(jvm)
    }

    /// The system class loader's resource `name`, read out of the jar once per game instance.
    ///
    /// A lookup is not cheap: the loader builds a `URL` and a `JarURLConnection` in the interpreter
    /// and `ZipFile` parses the jar's central directory again for the entry and again for its stream.
    /// A KTF title that calls `Image.createImage(name)` 633 times a minute for 97 names spent 29 to
    /// 34% of its engine work there. The class path is the jar the instance was started from and
    /// nothing else, and the runtime reads that file once and keeps it (`JarURLConnection.openedFiles`),
    /// so a name means the same bytes for as long as the instance lives. A name that is not found is
    /// asked again every time.
    ///
    /// The first read of a name does not go through the loader either (`jar_resource`).
    ///
    /// ponytail: no cap — it holds what the title has asked for by name, at most the jar unpacked.
    pub async fn read_resource(jvm: &Jvm, system: &System, name: &str) -> JvmResult<Option<Arc<[u8]>>> {
        if let Some(data) = system.resources().get(name) {
            return Ok(Some(data.clone()));
        }

        let Some(data) = Self::jar_resource(jvm, system, name).await? else {
            return Ok(None);
        };
        let data: Arc<[u8]> = data.into();
        system.resources().insert(name.to_owned(), data.clone());

        Ok(Some(data))
    }

    /// The entry of the class path's jar a platform API means by `name` — from the jar root, with or
    /// without a leading '/' (a class loader's names carry none, and at this pin one that does never
    /// matches). Read from the jar itself; the system class loader is asked only where
    /// `System::jar_resource` cannot say what it would.
    pub async fn jar_resource(jvm: &Jvm, system: &System, name: &str) -> JvmResult<Option<Vec<u8>>> {
        let name = name.trim_start_matches('/');
        if let Some(data) = system.jar_resource(name).await {
            return Ok(data);
        }

        let class_loader = JavaLangClassLoader::get_system_class_loader(jvm).await?;
        let Some(stream) = JavaLangClassLoader::get_resource_as_stream(jvm, &class_loader, name).await? else {
            return Ok(None);
        };

        Ok(Some(JavaIoInputStream::read_until_end(jvm, &stream).await?))
    }

    /// Ends a launch that ran on the startup thread `Jvm::new` attached: an error becomes a
    /// `WieError`, success detaches that thread — the event loop dispatches from now on. Left
    /// attached it counted forever: `Thread.activeCount()` read 2 in play where a handset (one
    /// system thread running `callSerially`) reads 1, and 66959afab216 starts its music only at 1.
    pub async fn finish_launch(jvm: &Jvm, result: core::result::Result<(), JavaError>) -> Result<()> {
        if let Err(err) = result {
            return Err(Self::to_wie_err(jvm, err).await);
        }
        jvm.detach_thread().map_err(|_| WieError::FatalError("detach startup thread".into()))
    }

    pub async fn to_wie_err(jvm: &Jvm, err: JavaError) -> WieError {
        let JavaError::JavaException(x) = err;
        // upstream #1542: the exception is only on the Rust stack here — root it while the trace allocates.
        let _frame = jvm.push_native_frame(&[JavaValue::Object(Some(x.clone()))]);
        // Formatting the trace allocates, so it fails where the heap is exhausted — an exception
        // that reached the host must still become an error there, not a panic.
        let trace = async {
            let string_writer = jvm.new_class("java/io/StringWriter", "()V", ()).await?;
            let print_writer = jvm
                .new_class("java/io/PrintWriter", "(Ljava/io/Writer;)V", (string_writer.clone(),))
                .await?;
            let _: () = jvm
                .invoke_virtual(&x, "java/lang/Throwable", "printStackTrace", "(Ljava/io/PrintWriter;)V", (print_writer,))
                .await?;
            let trace: Box<dyn ClassInstance> = jvm
                .invoke_virtual(&string_writer, "java/io/StringWriter", "toString", "()Ljava/lang/String;", [])
                .await?;
            JavaLangString::to_rust_string(jvm, &trace).await
        }
        .await;

        match trace {
            Ok(trace) => WieError::FatalError(format!("\n{trace}")),
            Err(error) => WieError::FatalError(format!("Java exception {x:?}; formatting its stack trace failed: {error}")),
        }
    }
}

#[cfg(test)]
mod tests {
    use alloc::{boxed::Box, string::String};

    use jvm::{ClassInstanceRef, runtime::JavaLangString};

    use test_utils::run_jvm_test;
    use wie_util::Result;

    use crate::{PATH_SEPARATOR, path_separator};

    /// Host-independent: the mapping itself. The runtime check below can only ever compare the
    /// *host's* separator, so on macOS/Linux it is `":" == ":"` and would not have caught the
    /// Windows-only regression this test pair exists for.
    #[test]
    fn path_separator_mapping() {
        assert_eq!(path_separator(true), ";");
        assert_eq!(path_separator(false), ":");
    }

    #[test]
    fn a_finished_launch_leaves_no_startup_thread_counted() -> Result<()> {
        run_jvm_test(Box::new([]), |jvm| async move {
            let before: i32 = jvm.invoke_static("java/lang/Thread", "activeCount", "()I", ()).await?;
            assert!(crate::JvmSupport::finish_launch(&jvm, Ok(())).await.is_ok());

            assert_eq!((before, jvm.active_thread_count()), (1, 0));

            Ok(())
        })
    }

    /// The test above locks what `finish_launch` does; this one locks that every carrier's launch
    /// ends through it. Their start functions need a whole guest to run, and only J2ME has one in
    /// `cargo test`, so this reads the source: put a launch back to `Ok(())` and it goes red.
    #[test]
    fn every_carrier_launch_ends_through_finish_launch() {
        for (carrier, source) in [
            ("skt", include_str!("../../wie-skt/src/emulator.rs")),
            ("j2me", include_str!("../../wie-j2me/src/emulator.rs")),
            ("ktf", include_str!("../../wie-ktf/src/emulator.rs")),
            ("lgt", include_str!("../../wie-lgt/src/emulator.rs")),
        ] {
            assert_eq!(source.matches("JvmSupport::finish_launch(&jvm, ").count(), 1, "{carrier}");
        }
    }

    /// The class path names no `rt.rustjar`, and a runtime class still loads through the system
    /// loader — the way a guest class's own references resolve — because the bootstrap loader
    /// answers for it. Put the entry back and every class the bootstrap misses is asked for twice.
    #[test]
    fn runtime_classes_load_with_no_rt_rustjar_on_the_class_path() -> Result<()> {
        run_jvm_test(Box::new([]), |jvm| async move {
            let key = JavaLangString::from_rust_string(&jvm, "java.class.path").await?;
            let class_path: ClassInstanceRef<String> = jvm
                .invoke_static("java/lang/System", "getProperty", "(Ljava/lang/String;)Ljava/lang/String;", (key,))
                .await?;
            assert_eq!(JavaLangString::to_rust_string(&jvm, &class_path).await?, crate::WIE_RUSTJAR);

            let loader: ClassInstanceRef<()> = jvm
                .invoke_static("java/lang/ClassLoader", "getSystemClassLoader", "()Ljava/lang/ClassLoader;", ())
                .await?;
            let name = JavaLangString::from_rust_string(&jvm, "java.util.Vector").await?;
            let class: ClassInstanceRef<()> = jvm
                .invoke_virtual(
                    &loader,
                    "java/lang/ClassLoader",
                    "loadClass",
                    "(Ljava/lang/String;)Ljava/lang/Class;",
                    (name,),
                )
                .await?;
            assert!(!class.is_null());

            Ok(())
        })
    }

    /// Two games open in one process ask for the same name: each gets its own jar's bytes, first
    /// time and after. And a name read once is not looked up again — the second read is the first
    /// one's allocation, where a lookup would have read the entry into a new one.
    #[test]
    fn a_resource_is_read_once_and_from_its_own_games_jar() -> Result<()> {
        use core::sync::atomic::{AtomicUsize, Ordering};

        use test_utils::TestPlatform;
        use wie_backend::{DefaultTaskRunner, System};

        use crate::{JvmSupport, RustJavaJvmImplementation, hardening::reader_read_tests::stored_zip};

        let done = alloc::sync::Arc::new(AtomicUsize::new(0));
        let mut games: alloc::vec::Vec<System> = [&b"first game"[..], b"second game"]
            .into_iter()
            .map(|own| {
                let system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
                system.filesystem().add_virtual("t.jar", stored_zip(&[("a.png", own)]));

                let (done, game) = (done.clone(), system.clone());
                system.spawn(async move || {
                    let jvm = JvmSupport::new_jvm(&game, Some("t.jar"), Box::new([]), &[], RustJavaJvmImplementation).await?;
                    let read = async |name| JvmSupport::read_resource(&jvm, &game, name).await.unwrap();

                    let first = read("a.png").await.unwrap();
                    assert_eq!(&*first, own);
                    // A platform API's leading '/' names the same entry.
                    assert_eq!(&*read("/a.png").await.unwrap(), own);
                    assert!(alloc::sync::Arc::ptr_eq(&first, &read("a.png").await.unwrap()));
                    // Only what was found is kept.
                    assert_eq!(read("none.png").await, None);
                    assert!(!game.resources().contains_key("none.png"));

                    done.fetch_add(1, Ordering::Relaxed);
                    Ok::<_, wie_util::WieError>(())
                });
                system
            })
            .collect();

        while done.load(Ordering::Relaxed) < games.len() {
            for game in &mut games {
                game.tick()?;
            }
        }

        Ok(())
    }

    /// A jar entry read directly is the system class loader's `getResourceAsStream` read to the end, name
    /// by name — names a URL would have to escape and names it finds nothing under included — and
    /// `read_resource` gets it without the loader.
    #[test]
    fn a_jar_entry_read_directly_is_what_the_class_loader_reads() -> Result<()> {
        use alloc::vec::Vec;

        use jvm::runtime::{JavaIoInputStream, JavaLangClassLoader};
        use test_utils::TestPlatform;
        use wie_backend::{DefaultTaskRunner, System};

        use crate::{JvmSupport, RustJavaJvmImplementation, hardening::reader_read_tests::stored_zip};

        let done = alloc::sync::Arc::new(core::sync::atomic::AtomicBool::new(false));
        let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
        let jar = stored_zip(&[
            ("a.png", b"image"),
            ("dir/b c#%!?.bin", b"odd name"),
            ("dir/", b""),
            ("empty", b""),
            ("\u{d55c}\u{ae00}.txt", b"hangul"),
            ("/led.png", b"led"),
        ]);
        system.filesystem().add_virtual("t.jar", jar);

        let (finished, game) = (done.clone(), system.clone());
        system.spawn(async move || {
            let jvm = JvmSupport::new_jvm(&game, Some("t.jar"), Box::new([]), &[], RustJavaJvmImplementation).await?;

            // The JVM's class path does not hold this jar, so its loader finds nothing in it.
            game.filesystem().add_virtual("other.jar", stored_zip(&[("only-here.png", b"other")]));
            game.set_class_path_jar("other.jar");
            let read = JvmSupport::read_resource(&jvm, &game, "/only-here.png").await.unwrap();
            assert_eq!(read.as_deref(), Some(&b"other"[..]), "read_resource asked the class loader");
            game.set_class_path_jar("t.jar");

            let loader = JavaLangClassLoader::get_system_class_loader(&jvm).await.unwrap();
            for name in [
                "a.png",
                "dir/b c#%!?.bin",
                "dir/",
                "dir",
                "empty",
                "\u{d55c}\u{ae00}.txt",
                "none.png",
                "A.PNG",
                "/a.png",
                "/led.png",
                "led.png",
                "",
                "./a.png",
                "dir/../a.png",
                "a.png/",
                "a.png#x",
                "a.png?x",
                "a%2Epng",
                "dir\\b c#%!?.bin",
                "t.jar!/a.png",
            ] {
                let stream = JavaLangClassLoader::get_resource_as_stream(&jvm, &loader, name).await.unwrap();
                let read: Option<Vec<u8>> = match stream {
                    Some(stream) => Some(JavaIoInputStream::read_until_end(&jvm, &stream).await.unwrap()),
                    None => None,
                };
                let direct = game.jar_resource(name).await.expect("the shipped jar answers");
                assert_eq!(direct, read, "{name:?}");
                assert_eq!(game.jar_resource_size(name).await, Some(read.map(|data| data.len())), "{name:?}");
            }

            finished.store(true, core::sync::atomic::Ordering::Relaxed);
            Ok::<_, wie_util::WieError>(())
        });
        while !done.load(core::sync::atomic::Ordering::Relaxed) {
            system.tick()?;
        }

        Ok(())
    }

    /// What `Class.getResourceAsStream` answers, name by name: from the jar root first, then from the
    /// class's package (`hardening::resource_from_midlet_jar`). The table held at the last pin, whose
    /// own body passed the name through; this pin's resolves it first, and from the package unless
    /// told otherwise.
    #[test]
    fn class_resources_resolve_from_the_root_then_the_package() -> Result<()> {
        use test_utils::TestPlatform;
        use wie_backend::{DefaultTaskRunner, System};

        use crate::{JvmSupport, RustJavaJvmImplementation, hardening::reader_read_tests::stored_zip};

        let done = alloc::sync::Arc::new(core::sync::atomic::AtomicBool::new(false));
        let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
        let jar = stored_zip(&[
            ("root.txt", b"root"),
            ("java/lang/pkg.txt", b"package"),
            ("both.txt", b"root's"),
            ("java/lang/both.txt", b"package's"),
        ]);
        system.filesystem().add_virtual("t.jar", jar);

        let (finished, game) = (done.clone(), system.clone());
        system.spawn(async move || {
            let jvm = JvmSupport::new_jvm(&game, Some("t.jar"), Box::new([]), &[], RustJavaJvmImplementation).await?;
            // `java.lang.String`'s class: its package is `java/lang` and its loader the system one.
            let receiver = JavaLangString::from_rust_string(&jvm, "").await.unwrap();
            let class: Box<dyn jvm::ClassInstance> = jvm
                .invoke_virtual(&receiver, "java/lang/Object", "getClass", "()Ljava/lang/Class;", ())
                .await
                .unwrap();
            for (name, expected) in [
                ("root.txt", Some(&b"root"[..])),
                ("/root.txt", Some(b"root")),
                ("pkg.txt", Some(b"package")),
                ("java/lang/pkg.txt", Some(b"package")),
                ("/java/lang/pkg.txt", Some(b"package")),
                ("both.txt", Some(b"root's")),
                ("/both.txt", Some(b"root's")),
                // An absolute name is not retried from the package.
                ("/pkg.txt", None),
                ("none.txt", None),
            ] {
                let java_name = JavaLangString::from_rust_string(&jvm, name).await.unwrap();
                let stream: ClassInstanceRef<()> = jvm
                    .invoke_virtual(
                        &class,
                        "java/lang/Class",
                        "getResourceAsStream",
                        "(Ljava/lang/String;)Ljava/io/InputStream;",
                        (java_name,),
                    )
                    .await
                    .unwrap();
                let found = if stream.is_null() {
                    None
                } else {
                    Some(jvm::runtime::JavaIoInputStream::read_until_end(&jvm, &stream).await.unwrap())
                };
                assert_eq!(found.as_deref(), expected, "{name}");
            }

            finished.store(true, core::sync::atomic::Ordering::Relaxed);
            Ok::<_, wie_util::WieError>(())
        });
        while !done.load(core::sync::atomic::Ordering::Relaxed) {
            system.tick()?;
        }

        Ok(())
    }

    /// `java.class.path` is split by `java.io.File.pathSeparator`, so the constant we build it
    /// with has to be the one the runtime splits with. Getting this wrong breaks class loading
    /// **only on the platform whose separator differs**, which is exactly the kind of bug a
    /// three-platform CI catches days later — assert it here so any host catches it.
    #[test]
    fn path_separator_matches_the_runtime() -> Result<()> {
        run_jvm_test(Box::new([]), |jvm| async move {
            let separator: ClassInstanceRef<String> = jvm.get_static_field("java/io/File", "pathSeparator", "Ljava/lang/String;").await?;
            let separator = JavaLangString::to_rust_string(&jvm, &separator).await?;

            assert_eq!(separator, PATH_SEPARATOR);

            Ok(())
        })
    }
}
