//! Null-argument guards that the RustJava pin does not carry.
//!
//! The engine used to depend on `Jun025/RustJava`, a fork whose whole reason for existing
//! was turning host-process panics into Java exceptions for KTF titles. P1 (2026-09-04)
//! dropped that fork and pinned `dlunch/RustJava@5b84dd1` instead — see
//! `docs/upstream-realign-verdict.md` §8-6 for why. Most of the fork's hardening exists
//! upstream at that rev; six axes do not, and three of those are the ones that matter:
//! passing `null` where a spec says "throw NullPointerException" makes the upstream code
//! dereference a null `ClassInstanceRef`, which **panics the emulator process**. A missing
//! *method* raises a catchable Java error; a missing *null guard* kills the host.
//!
//! Re-adding them does not need a fork. `JvmRuntime::find_rustjar_class` obtains the
//! `RuntimeClassProto` from `java_runtime` and hands it to the JVM itself, so wie can
//! wrap a method body on the way past. That is all this module does.
//!
//! It used to also re-add two *absent methods* — `Timer.schedule` (소울카드마스터2 hit it) and
//! `StringBuffer.insert` (미니고치) — both named in the old fork's commit log as
//! "trace-specified as method-not-found". **Slice D (2026-09-16) dropped both wie-side copies,
//! and this module now re-adds nothing**: measured against the pin's own source
//! (`rustjava-runtime-0.1.1`), `java/util/Timer` declares all **four** `schedule` forms plus
//! `cancel` (`timer.rs:23`) and `java/lang/StringBuffer` declares **twelve** `insert` overloads
//! (`string_buffer.rs:116`) — more than the **nine** in the WIPI platform library games compile
//! against (`docs/reference/AromaWIPI_classes.zip`). So the method axis is **5 of 5** and
//! **9 of 9**, closed by the pin rather than by us. The `add()` helper below is kept with no
//! caller on purpose, because the next absent overload is a `add()` call and not a redesign.
//! **Resume condition, as a number rather than "later": one (1) observed guest failure naming a
//! missing overload.** `wie_validate` reports it as a resolution error carrying the descriptor,
//! so a single trace is enough to pick the next one.
//!
//! What remains here is the null guards — the half that panics the host — one replaced
//! body, `InputStreamReader.read` (`InputStreamReaderRead`, below), swapped the same way, and
//! one null the pin refuses that a handset takes (`NullTimeZoneIsDefault`).
//!
//! Deliberately NOT covered (measured, not overlooked):
//! - Pending-thread GC roots need no port at all. The 13-row probe that produced the "six
//!   axes" list greps for `pending` — the *fork's identifier* — not for the protection, and
//!   the pin closes the same window under another name: `Thread.start` holds a
//!   `GlobalRef<Thread>` for the whole spawn callback and the collector walks
//!   `global_references` as roots. (Corrected 2026-09-04; the first version of this comment
//!   called it "impossible without a fork", which reported a risk that does not exist.)

use alloc::{boxed::Box, format, sync::Arc, vec, vec::Vec};

use encoding_rs::{EUC_KR, UTF_8};
use jvm::{
    Array, ArrayRawBuffer, ClassInstance, ClassInstanceRef, JavaChar, JavaError, JavaValue, Jvm,
    runtime::{JavaLangClass, JavaLangClassLoader, JavaLangString},
};
use jvm_class_proto::{JavaMethodProto, MethodBody};
use rustjava_runtime::{Runtime, RuntimeClassProto};
use spin::Mutex;

use wie_backend::ZipDirectory;

/// Wraps a method body so a null in any of `args` raises NPE instead of reaching code
/// that unwraps it.
struct NullArgGuard {
    inner: Box<dyn MethodBody<JavaError, dyn Runtime>>,
    args: &'static [usize],
    message: &'static str,
}

#[async_trait::async_trait]
impl MethodBody<JavaError, dyn Runtime> for NullArgGuard {
    async fn call(&self, jvm: &Jvm, context: &mut (dyn Runtime + 'static), args: Box<[JavaValue]>) -> Result<JavaValue, JavaError> {
        for &index in self.args {
            if matches!(args.get(index), Some(JavaValue::Object(None))) {
                return Err(jvm.exception("java/lang/NullPointerException", self.message).await);
            }
        }

        self.inner.call(jvm, context, args).await
    }
}

/// `Calendar.getInstance(TimeZone)` with a null zone answers the default zone's calendar — what
/// `getInstance()` returns — where the pin throws `NullPointerException: timeZone`.
/// 33f3e7669599 (KTF) passes null there from its key handler (no `TimeZone` call precedes it in
/// the trace), so every key threw and its title screen never moved. It plays on a handset, so the
/// handset's library takes the null.
/// ponytail: the default zone (GMT here) is assumed for null — a title that needs a different
/// zone would show a shifted clock, not an exception.
struct NullTimeZoneIsDefault {
    inner: Box<dyn MethodBody<JavaError, dyn Runtime>>,
}

#[async_trait::async_trait]
impl MethodBody<JavaError, dyn Runtime> for NullTimeZoneIsDefault {
    async fn call(&self, jvm: &Jvm, context: &mut (dyn Runtime + 'static), mut args: Box<[JavaValue]>) -> Result<JavaValue, JavaError> {
        if matches!(args.first(), Some(JavaValue::Object(None))) {
            let zone: jvm::ClassInstanceRef<()> = jvm
                .invoke_static("java/util/TimeZone", "getDefault", "()Ljava/util/TimeZone;", ())
                .await?;
            args[0] = zone.instance.into();
        }

        self.inner.call(jvm, context, args).await
    }
}

fn default_null_time_zone(proto: &mut RuntimeClassProto) -> bool {
    let Some(index) = proto
        .methods
        .iter()
        .position(|x| x.name == "getInstance" && x.descriptor == "(Ljava/util/TimeZone;)Ljava/util/Calendar;")
    else {
        tracing::error!("hardening: {}::getInstance(TimeZone) not found — null zone NOT defaulted", proto.name);
        return false;
    };
    let old = proto.methods.remove(index);
    proto.methods.insert(
        index,
        JavaMethodProto {
            name: old.name,
            descriptor: old.descriptor,
            access_flags: old.access_flags,
            body: Box::new(NullTimeZoneIsDefault { inner: old.body }),
        },
    );

    true
}

/// `args` are indices into the *call frame*, so an instance method's `this` is 0.
fn guard(proto: &mut RuntimeClassProto, name: &str, descriptor: &str, args: &'static [usize], message: &'static str) -> bool {
    let Some(index) = proto.methods.iter().position(|x| x.name == name && x.descriptor == descriptor) else {
        // The pin moved and the method we meant to guard is gone or renamed. Say so:
        // a guard that silently stops applying is exactly how this hardening was lost
        // the first time.
        tracing::error!("hardening: {}::{name}{descriptor} not found — null guard NOT applied", proto.name);
        return false;
    };

    let old = proto.methods.remove(index);
    proto.methods.insert(
        index,
        JavaMethodProto {
            name: old.name,
            descriptor: old.descriptor,
            access_flags: old.access_flags,
            body: Box::new(NullArgGuard {
                inner: old.body,
                args,
                message,
            }),
        },
    );

    true
}

/// `InputStreamReader.read(char[], off, len)`, replacing the pin's body — which has two defects
/// that together break reading a text resource:
///
/// 1. **A short read every time.** It decodes one 10-byte chunk and returns (`BUF_SIZE = 10`,
///    `break` once anything is decoded): a 759-byte resource read into a 759-char buffer comes
///    back as **6** chars. The spec allows short reads, but titles read a whole text file with
///    ONE call and scan it for delimiters: 1b107b96bf4e (LGT) found none, built
///    `new String(chars, 2, -2)`, and every key on its menu threw from then on — «게임시작»
///    never started (measured 2026-09-30 by the progress census).
/// 2. **EUC-KR split across two chunks is garbled.** It holds back the last byte whenever it is
///    `>= 0x81`, which is also every TRAIL byte (0xA1..0xFE) of a complete character; the lead
///    then ends the buffer, a fresh decoder consumes it, and the character comes out as U+FFFD.
///
/// So this reads until `len` chars or until more would block (`available() == 0` once something
/// is read — the JDK's own `StreamDecoder` rule, so a live stream still returns what it has),
/// and holds back only a genuinely incomplete trailing character. It keeps the pin's fields
/// (`readBuf`/`writeBuf` carry the bytes and chars left over), so `ready()` and `close()` —
/// still the pin's — see the same state.
struct InputStreamReaderRead;

/// Length of the prefix of `bytes` that ends on a character boundary. `bytes` always starts on
/// one (only whole characters are ever consumed), so EUC-KR can be walked from the front.
fn complete_prefix(charset: &str, bytes: &[u8]) -> usize {
    if charset == "UTF-8" {
        let Some(mut lead) = bytes.len().checked_sub(1) else { return 0 };
        while lead > 0 && bytes[lead] & 0xc0 == 0x80 {
            lead -= 1;
        }
        let need = match bytes[lead] {
            0xc0..=0xdf => 2,
            0xe0..=0xef => 3,
            0xf0..=0xf7 => 4,
            _ => 1,
        };
        if bytes.len() - lead < need { lead } else { bytes.len() }
    } else {
        let mut i = 0;
        while i < bytes.len() {
            let width = if bytes[i] >= 0x81 { 2 } else { 1 };
            if i + width > bytes.len() {
                break;
            }
            i += width;
        }
        i
    }
}

#[async_trait::async_trait]
impl MethodBody<JavaError, dyn Runtime> for InputStreamReaderRead {
    async fn call(&self, jvm: &Jvm, _: &mut (dyn Runtime + 'static), args: Box<[JavaValue]>) -> Result<JavaValue, JavaError> {
        let [
            JavaValue::Object(Some(this)),
            JavaValue::Object(buf),
            JavaValue::Int(offset),
            JavaValue::Int(length),
        ] = &*args
        else {
            unreachable!("read([CII)I is called with (this, char[], int, int)");
        };
        let (mut this, offset, length) = (this.clone(), *offset, *length);
        let Some(mut buf) = buf.clone() else {
            return Err(jvm.exception("java/lang/NullPointerException", "buffer is null").await);
        };
        if offset < 0 || length < 0 || offset > jvm.array_length(&buf).await? as i32 - length {
            return Err(jvm.exception("java/lang/IndexOutOfBoundsException", "Invalid offset or length").await);
        }
        if length == 0 {
            return Ok(JavaValue::Int(0));
        }

        let charset: Box<dyn ClassInstance> = jvm.get_field(&this, "java/io/InputStreamReader", "charset", "Ljava/lang/String;").await?;
        let charset = JavaLangString::to_rust_string(jvm, &charset).await?;
        let input: Box<dyn ClassInstance> = jvm.get_field(&this, "java/io/InputStreamReader", "in", "Ljava/io/InputStream;").await?;
        let mut write_buf: Box<dyn ClassInstance> = jvm.get_field(&this, "java/io/InputStreamReader", "writeBuf", "[C").await?;
        let pending: i32 = jvm.get_field(&this, "java/io/InputStreamReader", "writeBufSize", "I").await?;
        let mut chars: Vec<JavaChar> = jvm.load_array(&write_buf, 0, pending as usize).await?;
        let mut read_buf: Box<dyn ClassInstance> = jvm.get_field(&this, "java/io/InputStreamReader", "readBuf", "[B").await?;
        let carried: i32 = jvm.get_field(&this, "java/io/InputStreamReader", "readBufSize", "I").await?;
        let mut bytes: Vec<u8> = jvm
            .load_array::<i8>(&read_buf, 0, carried as usize)
            .await?
            .into_iter()
            .map(|b| b as u8)
            .collect();
        let mut end_of_input: bool = jvm.get_field(&this, "java/io/InputStreamReader", "endOfInput", "Z").await?;

        while (chars.len() as i32) < length && !end_of_input {
            if !chars.is_empty()
                && jvm
                    .invoke_virtual::<_, i32>(&input, "java/io/InputStream", "available", "()I", ())
                    .await?
                    <= 0
            {
                break;
            }
            // A character is at least one byte, so asking for the chars still wanted never
            // decodes past `len` by more than the one character a carried lead completes.
            let want = (length as usize - chars.len()).max(1);
            let temp = jvm.instantiate_array("B", want).await?;
            let read: i32 = jvm
                .invoke_virtual(&input, "java/io/InputStream", "read", "([BII)I", (temp.clone(), 0, want as i32))
                .await?;
            if read < 0 {
                end_of_input = true;
            } else {
                bytes.extend(jvm.load_array::<i8>(&temp, 0, read as usize).await?.into_iter().map(|b| b as u8));
            }
            let complete = if end_of_input { bytes.len() } else { complete_prefix(&charset, &bytes) };
            let mut decoder = if charset == "UTF-8" { UTF_8 } else { EUC_KR }.new_decoder_without_bom_handling();
            let mut decoded = vec![0u16; decoder.max_utf16_buffer_length(complete).unwrap_or(complete * 2)];
            let (_, _, wrote, _) = decoder.decode_to_utf16(&bytes[..complete], &mut decoded, true);
            chars.extend_from_slice(&decoded[..wrote]);
            bytes.drain(..complete);
            if read == 0 {
                break;
            }
        }

        if chars.is_empty() && end_of_input {
            return Ok(JavaValue::Int(-1));
        }
        let out = chars.len().min(length as usize);
        jvm.store_array(&mut buf, offset as usize, chars[..out].to_vec()).await?;

        let rest = &chars[out..];
        if rest.len() > jvm.array_length(&write_buf).await? {
            write_buf = jvm.instantiate_array("C", rest.len()).await?;
            jvm.put_field(&mut this, "java/io/InputStreamReader", "writeBuf", "[C", write_buf.clone())
                .await?;
        }
        jvm.store_array(&mut write_buf, 0, rest.to_vec()).await?;
        jvm.put_field(&mut this, "java/io/InputStreamReader", "writeBufSize", "I", rest.len() as i32)
            .await?;
        if bytes.len() > jvm.array_length(&read_buf).await? {
            read_buf = jvm.instantiate_array("B", bytes.len()).await?;
            jvm.put_field(&mut this, "java/io/InputStreamReader", "readBuf", "[B", read_buf.clone())
                .await?;
        }
        jvm.store_array(&mut read_buf, 0, bytes.iter().map(|&b| b as i8).collect::<Vec<_>>())
            .await?;
        jvm.put_field(&mut this, "java/io/InputStreamReader", "readBufSize", "I", bytes.len() as i32)
            .await?;
        jvm.put_field(&mut this, "java/io/InputStreamReader", "endOfInput", "Z", end_of_input)
            .await?;

        Ok(JavaValue::Int(out as i32))
    }
}

fn replace_reader_read(proto: &mut RuntimeClassProto) -> bool {
    let Some(method) = proto.methods.iter_mut().find(|x| x.name == "read" && x.descriptor == "([CII)I") else {
        tracing::error!("hardening: {}::read([CII)I not found — reader read NOT replaced", proto.name);
        return false;
    };
    method.body = Box::new(InputStreamReaderRead);

    true
}

/// `new InputStreamReader(in, "US-ASCII")` reads as UTF-8 — an exact superset for every byte ASCII
/// defines. The pin knows only UTF-8 and EUC-KR and throws `UnsupportedEncodingException` for the
/// rest; CLDC handsets take US-ASCII, and j2me-2048 reads its English locale file with it, caught the
/// exception as an `IOException` and called `notifyDestroyed` on the first key (2026-10-08).
/// ponytail: only the ASCII names — ISO-8859-1 differs from both decoders above 0x7F, so it still throws.
struct AsciiReadsAsUtf8 {
    inner: Box<dyn MethodBody<JavaError, dyn Runtime>>,
}

#[async_trait::async_trait]
impl MethodBody<JavaError, dyn Runtime> for AsciiReadsAsUtf8 {
    async fn call(&self, jvm: &Jvm, context: &mut (dyn Runtime + 'static), mut args: Box<[JavaValue]>) -> Result<JavaValue, JavaError> {
        if let Some(JavaValue::Object(Some(charset))) = args.get(2) {
            let name = JavaLangString::to_rust_string(jvm, charset).await?;
            if ["US-ASCII", "ASCII", "US_ASCII"].iter().any(|x| name.eq_ignore_ascii_case(x)) {
                args[2] = JavaValue::Object(Some(JavaLangString::from_rust_string(jvm, "UTF-8").await?));
            }
        }

        self.inner.call(jvm, context, args).await
    }
}

fn ascii_reads_as_utf8(proto: &mut RuntimeClassProto) -> bool {
    let Some(index) = proto
        .methods
        .iter()
        .position(|x| x.name == "<init>" && x.descriptor == "(Ljava/io/InputStream;Ljava/lang/String;)V")
    else {
        tracing::error!("hardening: {}::<init>(InputStream, String) not found — ASCII NOT mapped", proto.name);
        return false;
    };
    let old = proto.methods.remove(index);
    proto.methods.insert(
        index,
        JavaMethodProto {
            name: old.name,
            descriptor: old.descriptor,
            access_flags: old.access_flags,
            body: Box::new(AsciiReadsAsUtf8 { inner: old.body }),
        },
    );

    true
}

/// `Class.getResourceAsStream` falls back to the system class loader — the MIDlet jar — when the
/// class's own loader finds nothing. The pin asks the class's loader only, and a platform class's
/// loader is the bootstrap one, which has no jar resources: `Image.class.getResourceAsStream("/x.png")`
/// — the idiom of Nokia's example `ImageHelper`, copied into open-source MIDP games — came back null
/// and the game died in `Image.createImage(null)` before its first paint (j2me-lines, 2026-10-08).
/// On a handset every class reads the one jar, so the fallback is what the guest expects.
///
/// A name without a leading `/` is relative to the class's package (`Class.getResourceAsStream`'s
/// contract). The pin's body resolves it there since 0.6.2; before, it passed the name to the loader
/// as is, and this fork keeps that — `rustjava.class.resource.mode` is `root` on every carrier
/// (`JvmSupport::new_jvm`) — so the name is looked up at the jar root first. Two KTF
/// titles keep their sounds beside their sound class and ask by the bare name — `"title.mmf"` from
/// `ghostcity/Sound` for `ghostcity/title.mmf`, `"sound/ting.mmf"` from `sook/Utils/CSound` — and
/// each request came back null, so the class gave up before making a clip: no sound at all
/// (a7d1f26af3e1 · 51011b242bb5, docs/report/0517). The package-relative name is tried only after
/// the name as given found nothing, so every resource found before is found the same way.
struct ResourceFromMidletJar {
    inner: Box<dyn MethodBody<JavaError, dyn Runtime>>,
}

#[async_trait::async_trait]
impl MethodBody<JavaError, dyn Runtime> for ResourceFromMidletJar {
    async fn call(&self, jvm: &Jvm, context: &mut (dyn Runtime + 'static), args: Box<[JavaValue]>) -> Result<JavaValue, JavaError> {
        let (Some(JavaValue::Object(Some(this))), Some(JavaValue::Object(Some(name)))) = (args.first().cloned(), args.get(1).cloned()) else {
            return self.inner.call(jvm, context, args).await;
        };
        let found = self.inner.call(jvm, context, args).await?;
        if !matches!(found, JavaValue::Object(None)) {
            return Ok(found);
        }
        let relative = JavaLangString::to_rust_string(jvm, &name).await?;
        if let Some(stream) = system_resource(jvm, &relative).await? {
            return Ok(JavaValue::Object(Some(stream)));
        }

        let class_name = JavaLangClass::name(jvm, &this).await?;
        let (false, Some((package, _))) = (relative.starts_with('/'), class_name.rsplit_once('/')) else {
            return Ok(JavaValue::Object(None));
        };
        let resolved_name = format!("{package}/{relative}");
        tracing::debug!("Class.getResourceAsStream({relative}) also tries {resolved_name}");
        let resolved = JavaLangString::from_rust_string(jvm, &resolved_name).await?;

        let found = self
            .inner
            .call(jvm, context, Box::new([JavaValue::Object(Some(this)), JavaValue::Object(Some(resolved))]))
            .await?;
        if !matches!(found, JavaValue::Object(None)) {
            return Ok(found);
        }

        Ok(JavaValue::Object(system_resource(jvm, &resolved_name).await?))
    }
}

// A class loader's names carry no leading '/': at this pin one that does never matches, where the
// last pin's `URLClassLoader` dropped it.
async fn system_resource(jvm: &Jvm, name: &str) -> Result<Option<Box<dyn ClassInstance>>, JavaError> {
    let loader = JavaLangClassLoader::get_system_class_loader(jvm).await?;
    JavaLangClassLoader::get_resource_as_stream(jvm, &loader, name.trim_start_matches('/')).await
}

fn resource_from_midlet_jar(proto: &mut RuntimeClassProto) -> bool {
    let Some(index) = proto
        .methods
        .iter()
        .position(|x| x.name == "getResourceAsStream" && x.descriptor == "(Ljava/lang/String;)Ljava/io/InputStream;")
    else {
        tracing::error!("hardening: {}::getResourceAsStream not found — jar fallback NOT applied", proto.name);
        return false;
    };
    let old = proto.methods.remove(index);
    proto.methods.insert(
        index,
        JavaMethodProto {
            name: old.name,
            descriptor: old.descriptor,
            access_flags: old.access_flags,
            body: Box::new(ResourceFromMidletJar { inner: old.body }),
        },
    );

    true
}

/// `ZipFile.getEntry` and `getInputStream` over a central directory read once per `ZipFile`. The pin
/// parses it at every call (`get_zip_archive`) and `getResourceAsStream` makes three calls a resource:
/// an LGT title whose jar holds 915 to 2,761 entries spent 12 to 30% of its CPU to the first frame
/// reading that directory again (docs/report/0636). The two bodies below are the pin's own with the
/// parse taken out. Where there is no directory to use — an archive that does not parse, a null
/// argument — the pin's body runs and raises what it raises.
///
/// One table per JVM (`harden` runs once per class definition), keyed by the `ZipFile`'s identity.
/// An identity comes back only for a new object, and a new `ZipFile` passes `<init>`, which forgets
/// the key first — so a directory never answers for another archive. `zipData` is private and
/// `<init>` alone writes it.
#[derive(Clone, Default)]
struct ZipDirectories(Arc<Mutex<Vec<KeptZipDirectory>>>);

/// A `ZipFile`'s identity and its archive's directory.
type KeptZipDirectory = (usize, Arc<ZipDirectory>);
/// A directory and the bytes of the archive it is of.
type OpenZip = (Arc<ZipDirectory>, Box<dyn ArrayRawBuffer>);

// ponytail: the last four `ZipFile`s only. A title reads its jar through the one `JarFile` the pin
// caches; one that keeps more open at once parses the directory of those pushed out, as before.
const ZIP_DIRECTORIES_KEPT: usize = 4;

impl ZipDirectories {
    fn forget(&self, zip_file: &dyn ClassInstance) {
        let key = zip_file.identity();
        self.0.lock().retain(|(kept, _)| *kept != key);
    }

    /// The directory of `zip_file`'s archive and the archive's bytes; `None` where the pin's body must answer.
    async fn of(&self, jvm: &Jvm, zip_file: Box<dyn ClassInstance>) -> Result<Option<OpenZip>, JavaError> {
        let zip_data: ClassInstanceRef<Array<i8>> = jvm.get_field(&zip_file, "java/util/zip/ZipFile", "zipData", "[B").await?;
        if zip_data.is_null() {
            return Ok(None);
        }
        let len = jvm.array_length(&zip_data).await? as u64;
        let bytes = jvm.array_raw_buffer(&zip_data).await?;

        let key = zip_file.identity();
        let kept = self
            .0
            .lock()
            .iter()
            .find(|(kept, _)| *kept == key)
            .map(|(_, directory)| directory.clone());
        if let Some(directory) = kept.filter(|directory| directory.archive_len() == len) {
            return Ok(Some((directory, bytes)));
        }
        let Some(directory) = ZipDirectory::new(len, &|offset, out| bytes.read(offset, out).is_ok()) else {
            return Ok(None);
        };
        let directory = Arc::new(directory);
        let mut all = self.0.lock();
        all.retain(|(kept, _)| *kept != key);
        if all.len() == ZIP_DIRECTORIES_KEPT {
            all.remove(0);
        }
        all.push((key, directory.clone()));

        Ok(Some((directory, bytes)))
    }
}

struct ZipFileInit {
    inner: Box<dyn MethodBody<JavaError, dyn Runtime>>,
    directories: ZipDirectories,
}

#[async_trait::async_trait]
impl MethodBody<JavaError, dyn Runtime> for ZipFileInit {
    async fn call(&self, jvm: &Jvm, context: &mut (dyn Runtime + 'static), args: Box<[JavaValue]>) -> Result<JavaValue, JavaError> {
        if let Some(JavaValue::Object(Some(this))) = args.first() {
            self.directories.forget(&**this);
        }

        self.inner.call(jvm, context, args).await
    }
}

struct ZipFileGetEntry {
    inner: Box<dyn MethodBody<JavaError, dyn Runtime>>,
    directories: ZipDirectories,
}

#[async_trait::async_trait]
impl MethodBody<JavaError, dyn Runtime> for ZipFileGetEntry {
    async fn call(&self, jvm: &Jvm, context: &mut (dyn Runtime + 'static), args: Box<[JavaValue]>) -> Result<JavaValue, JavaError> {
        let (Some(JavaValue::Object(Some(this))), Some(JavaValue::Object(Some(name)))) = (args.first().cloned(), args.get(1).cloned()) else {
            return self.inner.call(jvm, context, args).await;
        };
        // In the pin's order: the entry and the name first, then the archive.
        let entry = jvm.new_class("java/util/zip/ZipEntry", "(Ljava/lang/String;)V", (name.clone(),)).await?;
        let name = JavaLangString::to_rust_string(jvm, &name).await?;
        let Some((directory, bytes)) = self.directories.of(jvm, this).await? else {
            return self.inner.call(jvm, context, args).await;
        };
        let Some(size) = directory.size(&name, &|offset, out| bytes.read(offset, out).is_ok()) else {
            return Ok(JavaValue::Object(None));
        };
        let _: () = jvm
            .invoke_virtual(&entry, "java/util/zip/ZipEntry", "setSize", "(J)V", (size as i64,))
            .await?;

        Ok(JavaValue::Object(Some(entry)))
    }
}

struct ZipFileGetInputStream {
    inner: Box<dyn MethodBody<JavaError, dyn Runtime>>,
    directories: ZipDirectories,
}

#[async_trait::async_trait]
impl MethodBody<JavaError, dyn Runtime> for ZipFileGetInputStream {
    async fn call(&self, jvm: &Jvm, context: &mut (dyn Runtime + 'static), args: Box<[JavaValue]>) -> Result<JavaValue, JavaError> {
        let (Some(JavaValue::Object(Some(this))), Some(JavaValue::Object(Some(entry)))) = (args.first().cloned(), args.get(1).cloned()) else {
            return self.inner.call(jvm, context, args).await;
        };
        let entry_name: Box<dyn ClassInstance> = jvm
            .invoke_virtual(&entry, "java/util/zip/ZipEntry", "getName", "()Ljava/lang/String;", ())
            .await?;
        let entry_name = JavaLangString::to_rust_string(jvm, &entry_name).await?;
        let Some((directory, bytes)) = self.directories.of(jvm, this).await? else {
            return self.inner.call(jvm, context, args).await;
        };
        let data = directory.read(&entry_name, &|offset, out| bytes.read(offset, out).is_ok());
        let data = match data {
            Some(Some(data)) => data,
            Some(None) => return Err(jvm.exception("java/util/zip/ZipException", "invalid entry data").await),
            // getInputStream returns null when the entry is not in this zip
            None => return Ok(JavaValue::Object(None)),
        };

        let mut java_buf = jvm.instantiate_array("B", data.len() as _).await?;
        jvm.array_raw_buffer_mut(&mut java_buf).await?.write(0, &data)?;
        let input_stream = jvm.new_class("java/io/ByteArrayInputStream", "([B)V", (java_buf,)).await?;

        Ok(JavaValue::Object(Some(input_stream)))
    }
}

type Body = Box<dyn MethodBody<JavaError, dyn Runtime>>;

fn rewrap(proto: &mut RuntimeClassProto, name: &str, descriptor: &str, wrap: impl FnOnce(Body) -> Body) -> bool {
    let Some(index) = proto.methods.iter().position(|x| x.name == name && x.descriptor == descriptor) else {
        tracing::error!("hardening: {}::{name}{descriptor} not found — NOT rewrapped", proto.name);
        return false;
    };
    let old = proto.methods.remove(index);
    proto.methods.insert(
        index,
        JavaMethodProto {
            name: old.name,
            descriptor: old.descriptor,
            access_flags: old.access_flags,
            body: wrap(old.body),
        },
    );

    true
}

fn keep_zip_directories(proto: &mut RuntimeClassProto) -> usize {
    let directories = ZipDirectories::default();
    let (init, get_entry, get_input_stream) = (directories.clone(), directories.clone(), directories);

    rewrap(proto, "<init>", "(Ljava/io/File;)V", |inner| {
        Box::new(ZipFileInit { inner, directories: init })
    }) as usize
        + rewrap(proto, "getEntry", "(Ljava/lang/String;)Ljava/util/zip/ZipEntry;", |inner| {
            Box::new(ZipFileGetEntry {
                inner,
                directories: get_entry,
            })
        }) as usize
        + rewrap(proto, "getInputStream", "(Ljava/util/zip/ZipEntry;)Ljava/io/InputStream;", |inner| {
            Box::new(ZipFileGetInputStream {
                inner,
                directories: get_input_stream,
            })
        }) as usize
}

/// Adds a method the pin does not define. Refuses to shadow an existing one: if the pin grows
/// the method later, we must drop ours rather than silently win the lookup.
#[allow(dead_code)] // slice D: wie 사본이 전부 upstream 으로 흡수돼 현재 호출자 0.
// 다음 핀 이동에서 다시 필요해지는 도구라 «지우지 않는다» — 그 판단을 여기 적는다.
fn add(proto: &mut RuntimeClassProto, method: JavaMethodProto<dyn Runtime>) -> bool {
    if proto.methods.iter().any(|x| x.name == method.name && x.descriptor == method.descriptor) {
        tracing::error!(
            "hardening: {}::{}{} now exists upstream — drop the wie-side copy",
            proto.name,
            method.name,
            method.descriptor
        );
        return false;
    }

    proto.methods.push(method);

    true
}

/// Applies every guard that belongs to `proto`. Returns how many were applied, so a test
/// can assert the count rather than trust that the lookups still match.
pub fn harden(proto: &mut RuntimeClassProto) -> usize {
    match proto.name {
        // Spec: arraycopy throws NPE if src or dest is null. Upstream calls
        // `jvm.load_array(&src, ..)` straight away, and a null `ClassInstanceRef` panics
        // on deref.
        "java/lang/System" => guard(
            proto,
            "arraycopy",
            "(Ljava/lang/Object;ILjava/lang/Object;II)V",
            &[0, 2],
            "src or dest is null",
        ) as usize,

        // `new ByteArrayInputStream(null)` — the ctor immediately asks for the array
        // length.
        "java/io/ByteArrayInputStream" => guard(proto, "<init>", "([B)V", &[1], "byte array is null") as usize,

        // `sb.append((char[]) null, 0, 0)` — same shape, `load_array` on a null ref.
        // `insert` is absent from the pin entirely (미니고치 hit it) — added, not wrapped.
        // slice D (2026-09-16): the wie-side `insert(I,String)` copy was DROPPED here.
        // Upstream's rustjava-runtime now declares it itself, and `add()` says so out
        // loud ("now exists upstream — drop the wie-side copy"). The null guard on
        // `append([CII)` still attaches and is still the reachable half.
        "java/lang/StringBuffer" => guard(proto, "append", "([CII)Ljava/lang/StringBuffer;", &[1], "str is null") as usize,

        // `new String((char[]) null)` — `([C)V`/`([B)V` ask for the array length first, the
        // partial and charset forms `load_array` straight away; either derefs the null ref.
        // d552e095ddcf (KTF) panicked here 2 runs in 4 (`String::init_with_char_array`,
        // docs/report/0030 §10-6-b). All six array-taking constructors, not just the one seen.
        "java/lang/String" => [
            "([C)V",
            "([CII)V",
            "([B)V",
            "([BII)V",
            "([BLjava/lang/String;)V",
            "([BIILjava/lang/String;)V",
        ]
        .into_iter()
        .filter(|descriptor| guard(proto, "<init>", descriptor, &[1], "array is null"))
        .count(),

        "java/io/InputStreamReader" => replace_reader_read(proto) as usize + ascii_reads_as_utf8(proto) as usize,

        "java/util/Calendar" => default_null_time_zone(proto) as usize,

        "java/lang/Class" => resource_from_midlet_jar(proto) as usize,

        "java/util/zip/ZipFile" => keep_zip_directories(proto),

        // No `java/util/Timer` arm any more: slice D removed it because the pin declares all
        // four `schedule` forms itself (see the module header). The comment that used to sit
        // here still claimed one-shot `schedule` was absent — the opposite of the measurement
        // that deleted the arm.
        _ => 0,
    }
}

#[cfg(test)]
mod tests {
    use alloc::{boxed::Box, string::String, vec, vec::Vec};

    use jvm::{Array, ClassInstanceRef, JavaError};
    use rustjava_runtime::get_runtime_class_proto;

    use test_utils::run_jvm_test;
    use wie_util::Result;

    use super::harden;

    /// Every guarded/extended class must still resolve — if the pin moves and a descriptor
    /// changes, this fails instead of the hardening quietly vanishing.
    #[test]
    fn every_guard_is_actually_applied() {
        // One wrapped guard per class, and no added methods at all — slice D dropped both
        // wie-side copies because the pin declares them (module header). This said
        // "StringBuffer carries two" while asserting 1 on the line below it.
        for (name, expected) in [
            ("java/lang/System", 1),
            ("java/io/ByteArrayInputStream", 1),
            ("java/lang/StringBuffer", 1),    // slice D: insert(I,String) now upstream
            ("java/lang/String", 6),          // every array-taking <init>
            ("java/io/InputStreamReader", 2), // read body + ASCII charset
            ("java/util/Calendar", 1),
            ("java/lang/Class", 1),
            ("java/util/zip/ZipFile", 3), // <init> forgets · getEntry and getInputStream read the kept directory
        ] {
            let mut proto = get_runtime_class_proto(name).unwrap();
            assert_eq!(harden(&mut proto), expected, "{name}: hardening not applied");
        }
    }

    fn exception_class(err: JavaError) -> String {
        let JavaError::JavaException(instance) = err;

        instance.class_definition().name().into_owned()
    }

    /// The three null arguments the dropped fork guarded, plus `String`'s array constructors
    /// (d552e095ddcf, 2026-09-28). Without the guard each of these
    /// unwraps a null `ClassInstanceRef` inside `java_runtime` and aborts the process, so
    /// "comes back as a Java exception at all" is the whole assertion.
    ///
    /// No game files are involved — `run_jvm_test` boots a bare JVM. That is deliberate:
    /// the corpus this hardening was originally validated against does not exist on this
    /// machine (docs/upstream-realign-verdict.md §8-1), so a test that needed it could
    /// never run here.
    #[test]
    fn null_arguments_raise_npe_instead_of_panicking() -> Result<()> {
        run_jvm_test(Box::new([]), |jvm| async move {
            // System.arraycopy(null, 0, null, 0, 0)
            let null: ClassInstanceRef<()> = None.into();
            let err = jvm
                .invoke_static(
                    "java/lang/System",
                    "arraycopy",
                    "(Ljava/lang/Object;ILjava/lang/Object;II)V",
                    (null.clone(), 0, null.clone(), 0, 0),
                )
                .await
                .map(|_: ()| ())
                .expect_err("arraycopy(null, .., null, ..) must throw");
            assert_eq!(exception_class(err), "java/lang/NullPointerException");

            // new ByteArrayInputStream(null)
            let null_bytes: ClassInstanceRef<Array<i8>> = None.into();
            let err = jvm
                .new_class("java/io/ByteArrayInputStream", "([B)V", (null_bytes,))
                .await
                .expect_err("new ByteArrayInputStream(null) must throw");
            assert_eq!(exception_class(err), "java/lang/NullPointerException");

            // new StringBuffer().append((char[]) null, 0, 0)
            let buffer = jvm.new_class("java/lang/StringBuffer", "()V", ()).await?;
            let null_chars: ClassInstanceRef<Array<u16>> = None.into();
            let err = jvm
                .invoke_virtual(
                    &buffer,
                    "java/lang/StringBuffer",
                    "append",
                    "([CII)Ljava/lang/StringBuffer;",
                    (null_chars, 0, 0),
                )
                .await
                .map(|_: ClassInstanceRef<()>| ())
                .expect_err("append((char[]) null, ..) must throw");
            assert_eq!(exception_class(err), "java/lang/NullPointerException");

            // new String((char[]) null) — d552e095ddcf's panic — and new String((byte[]) null)
            let err = jvm
                .new_class("java/lang/String", "([C)V", (None.into(),) as (ClassInstanceRef<Array<u16>>,))
                .await
                .expect_err("new String((char[]) null) must throw");
            assert_eq!(exception_class(err), "java/lang/NullPointerException");
            let null_bytes: ClassInstanceRef<Array<i8>> = None.into();
            let err = jvm
                .new_class("java/lang/String", "([B)V", (null_bytes,))
                .await
                .expect_err("new String((byte[]) null) must throw");
            assert_eq!(exception_class(err), "java/lang/NullPointerException");

            Ok(())
        })
    }

    /// 33f3e7669599 calls `Calendar.getInstance(null)` on every key; the pin threw NPE there.
    #[test]
    fn calendar_get_instance_with_a_null_zone_uses_the_default_zone() -> Result<()> {
        run_jvm_test(Box::new([]), |jvm| async move {
            let null: ClassInstanceRef<()> = None.into();
            let calendar: ClassInstanceRef<()> = jvm
                .invoke_static("java/util/Calendar", "getInstance", "(Ljava/util/TimeZone;)Ljava/util/Calendar;", (null,))
                .await?;
            let zone: ClassInstanceRef<()> = jvm
                .invoke_virtual(&calendar, "java/util/Calendar", "getTimeZone", "()Ljava/util/TimeZone;", ())
                .await?;
            assert!(!zone.is_null());

            Ok(())
        })
    }

    /// The guard must not change behaviour for non-null arguments.
    #[test]
    fn non_null_arguments_still_work() -> Result<()> {
        run_jvm_test(Box::new([]), |jvm| async move {
            let mut src = jvm.instantiate_array("I", 3).await?;
            jvm.store_array(&mut src, 0, vec![1i32, 2, 3]).await?;
            let mut dest = jvm.instantiate_array("I", 3).await?;

            let _: () = jvm
                .invoke_static(
                    "java/lang/System",
                    "arraycopy",
                    "(Ljava/lang/Object;ILjava/lang/Object;II)V",
                    (src, 0, dest.clone(), 0, 3),
                )
                .await?;

            let copied: Vec<i32> = jvm.load_array(&mut dest, 0, 3).await?;
            assert_eq!(copied, vec![1, 2, 3]);

            Ok(())
        })
    }
}

#[cfg(test)]
pub(crate) mod reader_read_tests {
    use alloc::{boxed::Box, vec, vec::Vec};

    use jvm::{Array, ClassInstanceRef, runtime::JavaLangString};

    use test_utils::run_jvm_test;
    use wie_util::Result;

    /// One `read(char[], 0, n)` over a whole resource returns the whole resource — the call
    /// 1b107b96bf4e (LGT) makes on a 759-byte text file. Upstream returns 6 of 759 and
    /// this fails with `left: 6`. The reader is then drained and says so with -1. (Its requests
    /// end on line boundaries, so no character is split here — that is the next test's job.)
    #[test]
    fn one_read_fills_the_buffer_from_a_resource_stream() -> Result<()> {
        run_jvm_test(Box::new([]), |jvm| async move {
            let mut text = Vec::new();
            for i in 0..60 {
                text.extend_from_slice(b"line ");
                text.extend_from_slice(&[0xb0, 0xa1, 0xb3, 0xaa]); // «가나» in EUC-KR
                text.push(b'0' + (i % 10) as u8);
                text.push(b'\n');
            }
            let expected = 60 * 9;

            let mut bytes = jvm.instantiate_array("B", text.len()).await?;
            jvm.store_array(&mut bytes, 0, text.iter().map(|&b| b as i8).collect::<Vec<_>>()).await?;
            let stream = jvm.new_class("java/io/ByteArrayInputStream", "([B)V", (bytes,)).await?;
            let charset = JavaLangString::from_rust_string(&jvm, "EUC-KR").await?;
            let reader = jvm
                .new_class(
                    "java/io/InputStreamReader",
                    "(Ljava/io/InputStream;Ljava/lang/String;)V",
                    (stream, charset),
                )
                .await?;

            let chars: ClassInstanceRef<Array<u16>> = jvm.instantiate_array("C", expected + 10).await?.into();
            let read: i32 = jvm
                .invoke_virtual(&reader, "java/io/Reader", "read", "([CII)I", (chars.clone(), 0, expected as i32 + 10))
                .await?;
            assert_eq!(read, expected as i32);

            let got: Vec<u16> = jvm.load_array(&chars, 0, expected).await?;
            let want: Vec<u16> = (0..60)
                .flat_map(|i| "line 가나".encode_utf16().chain([u16::from(b'0' + (i % 10) as u8), 10]))
                .collect();
            assert_eq!(got, want);

            let eof: i32 = jvm.invoke_virtual(&reader, "java/io/Reader", "read", "([CII)I", (chars, 0, 10)).await?;
            assert_eq!(eof, -1);

            Ok(())
        })
    }

    /// `new InputStreamReader(in, "US-ASCII")` opens and reads — the pin threw
    /// `UnsupportedEncodingException` and j2me-2048 quit on it.
    #[test]
    fn us_ascii_reader_opens_and_reads() -> Result<()> {
        run_jvm_test(Box::new([]), |jvm| async move {
            let mut bytes = jvm.instantiate_array("B", 2).await?;
            jvm.store_array(&mut bytes, 0, vec![b'h' as i8, b'i' as i8]).await?;
            let stream = jvm.new_class("java/io/ByteArrayInputStream", "([B)V", (bytes,)).await?;
            let charset = JavaLangString::from_rust_string(&jvm, "us-ascii").await?;
            let reader = jvm
                .new_class(
                    "java/io/InputStreamReader",
                    "(Ljava/io/InputStream;Ljava/lang/String;)V",
                    (stream, charset),
                )
                .await?;

            let chars: ClassInstanceRef<Array<u16>> = jvm.instantiate_array("C", 4).await?.into();
            let read: i32 = jvm
                .invoke_virtual(&reader, "java/io/Reader", "read", "([CII)I", (chars.clone(), 0, 4))
                .await?;
            assert_eq!(read, 2);
            assert_eq!(jvm.load_array::<u16>(&chars, 0, 2).await?, [b'h' as u16, b'i' as u16]);

            Ok(())
        })
    }

    /// A two-byte EUC-KR character split across two requests comes back whole. One ASCII byte in
    /// front puts every 2-char request's byte boundary INSIDE a Hangul syllable (x | B0 A1 | …),
    /// so the lead byte has to be carried to the next request. Without the carry
    /// (`complete_prefix` bypassed) the lead is decoded alone and this reads U+FFFD.
    #[test]
    fn a_character_split_across_requests_is_carried_whole() -> Result<()> {
        run_jvm_test(Box::new([]), |jvm| async move {
            let mut text = vec![b'x'];
            for _ in 0..8 {
                text.extend_from_slice(&[0xb0, 0xa1, 0xb3, 0xaa]); // «가나» in EUC-KR
            }

            let mut bytes = jvm.instantiate_array("B", text.len()).await?;
            jvm.store_array(&mut bytes, 0, text.iter().map(|&b| b as i8).collect::<Vec<_>>()).await?;
            let stream = jvm.new_class("java/io/ByteArrayInputStream", "([B)V", (bytes,)).await?;
            let charset = JavaLangString::from_rust_string(&jvm, "EUC-KR").await?;
            let reader = jvm
                .new_class(
                    "java/io/InputStreamReader",
                    "(Ljava/io/InputStream;Ljava/lang/String;)V",
                    (stream, charset),
                )
                .await?;

            let chars: ClassInstanceRef<Array<u16>> = jvm.instantiate_array("C", 2).await?.into();
            let mut got = Vec::new();
            loop {
                let read: i32 = jvm
                    .invoke_virtual(&reader, "java/io/Reader", "read", "([CII)I", (chars.clone(), 0, 2))
                    .await?;
                if read < 0 {
                    break;
                }
                assert!(read > 0, "a read of 2 chars returned 0 before the end");
                got.extend(jvm.load_array::<u16>(&chars, 0, read as usize).await?);
            }
            let want: Vec<u16> = "x가나가나가나가나가나가나가나가나".encode_utf16().collect();
            assert_eq!(
                alloc::string::String::from_utf16_lossy(&got),
                alloc::string::String::from_utf16_lossy(&want)
            );

            Ok(())
        })
    }

    /// A relative name is found beside the asking class, as `Class.getResourceAsStream` promises:
    /// `pkg/Snd` asks for `"snd/a.mmf"` and gets `pkg/snd/a.mmf` (a7d1f26af3e1 · 51011b242bb5 asked
    /// this way for every sound and got null — docs/report/0517). A name that exists at the root
    /// still wins, so nothing that was found before moves; an absolute name is not rewritten.
    #[test]
    fn a_relative_resource_name_is_found_beside_its_class() -> Result<()> {
        extern crate std;
        use core::sync::atomic::{AtomicBool, Ordering};
        use std::sync::Arc;

        use jvm::runtime::JavaIoInputStream;
        use jvm_types::ClassAccessFlags;
        use test_utils::TestPlatform;
        use wie_backend::{DefaultTaskRunner, System};

        use crate::{JvmSupport, RustJavaJvmImplementation, WieJavaClassProto};

        let jar = stored_zip(&[("pkg/snd/a.mmf", b"beside"), ("b.mmf", b"root"), ("pkg/b.mmf", b"beside b")]);
        let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
        system.filesystem().add_virtual("t.jar", jar);

        let done = Arc::new(AtomicBool::new(false));
        let done_clone = done.clone();
        let system_clone = system.clone();
        system.spawn(async move || {
            let proto = WieJavaClassProto {
                name: "pkg/Snd",
                parent_class: Some("java/lang/Object"),
                interfaces: vec![],
                methods: vec![],
                fields: vec![],
                access_flags: ClassAccessFlags::PUBLIC,
            };
            let jvm = JvmSupport::new_jvm(
                &system_clone,
                Some("t.jar"),
                Box::new([Box::new([proto]) as Box<[_]>]),
                &[],
                RustJavaJvmImplementation,
            )
            .await?;

            let class_name = JavaLangString::from_rust_string(&jvm, "pkg.Snd").await.unwrap();
            let class: Box<dyn jvm::ClassInstance> = jvm
                .invoke_static("java/lang/Class", "forName", "(Ljava/lang/String;)Ljava/lang/Class;", (class_name,))
                .await
                .unwrap();
            for (name, want) in [
                ("snd/a.mmf", Some(&b"beside"[..])),
                ("b.mmf", Some(b"root")),
                ("/snd/a.mmf", None),
                ("snd/none.mmf", None),
            ] {
                let name_string = JavaLangString::from_rust_string(&jvm, name).await.unwrap();
                let stream: Option<Box<dyn jvm::ClassInstance>> = jvm
                    .invoke_virtual(
                        &class,
                        "java/lang/Class",
                        "getResourceAsStream",
                        "(Ljava/lang/String;)Ljava/io/InputStream;",
                        (name_string,),
                    )
                    .await
                    .unwrap();
                let got = match stream {
                    Some(stream) => Some(JavaIoInputStream::read_until_end(&jvm, &stream).await.unwrap()),
                    None => None,
                };
                assert_eq!(got.as_deref(), want, "{name}");
            }

            done_clone.store(true, Ordering::Relaxed);
            Ok::<_, wie_util::WieError>(())
        });

        while !done.load(Ordering::Relaxed) {
            system.tick()?;
        }

        Ok(())
    }

    /// `getEntry` and `getInputStream` answer from the directory read at the first call: with the
    /// archive's central directory wiped afterwards (where the pin's bodies raise `ZipException`) both
    /// still answer. A `ZipFile` whose `<init>` runs again reads its new archive's directory — the two
    /// jars are the same length and layout, so only forgetting tells them apart.
    #[test]
    fn a_zip_file_reads_its_directory_once_and_a_new_one_reads_its_own() -> Result<()> {
        extern crate std;
        use core::sync::atomic::{AtomicBool, Ordering};
        use std::sync::Arc;

        use jvm::runtime::JavaIoInputStream;
        use test_utils::TestPlatform;
        use wie_backend::{DefaultTaskRunner, System};

        use crate::{JvmSupport, RustJavaJvmImplementation};

        let (jar_a, jar_b) = (
            stored_zip(&[("x", b"one"), ("only-a", b"a")]),
            stored_zip(&[("x", b"two"), ("only-b", b"b")]),
        );
        assert_eq!(jar_a.len(), jar_b.len());
        let central = jar_a.windows(4).position(|x| x == b"PK\x01\x02").unwrap();
        let mut system = System::new(Box::new(TestPlatform::new()), "", "", DefaultTaskRunner);
        system.filesystem().add_virtual("a.jar", jar_a.clone());
        system.filesystem().add_virtual("b.jar", jar_b);

        let done = Arc::new(AtomicBool::new(false));
        let done_clone = done.clone();
        let system_clone = system.clone();
        system.spawn(async move || {
            let jvm = JvmSupport::new_jvm(&system_clone, None, Box::new([]), &[], RustJavaJvmImplementation).await?;

            async fn file(jvm: &jvm::Jvm, name: &str) -> Box<dyn jvm::ClassInstance> {
                let name = JavaLangString::from_rust_string(jvm, name).await.unwrap();
                jvm.new_class("java/io/File", "(Ljava/lang/String;)V", (name,)).await.unwrap()
            }
            // (declared size, bytes) of an entry, as a guest gets them
            async fn entry(jvm: &jvm::Jvm, zip: &Box<dyn jvm::ClassInstance>, name: &str) -> Option<(i64, Vec<u8>)> {
                let name = JavaLangString::from_rust_string(jvm, name).await.unwrap();
                let entry: Option<Box<dyn jvm::ClassInstance>> = jvm
                    .invoke_virtual(
                        zip,
                        "java/util/zip/ZipFile",
                        "getEntry",
                        "(Ljava/lang/String;)Ljava/util/zip/ZipEntry;",
                        (name,),
                    )
                    .await
                    .unwrap();
                let entry = entry?;
                let size: i64 = jvm.invoke_virtual(&entry, "java/util/zip/ZipEntry", "getSize", "()J", ()).await.unwrap();
                let stream: Box<dyn jvm::ClassInstance> = jvm
                    .invoke_virtual(
                        zip,
                        "java/util/zip/ZipFile",
                        "getInputStream",
                        "(Ljava/util/zip/ZipEntry;)Ljava/io/InputStream;",
                        (entry,),
                    )
                    .await
                    .unwrap();
                Some((size, JavaIoInputStream::read_until_end(jvm, &stream).await.unwrap()))
            }

            let zip = jvm
                .new_class("java/util/zip/ZipFile", "(Ljava/io/File;)V", (file(&jvm, "a.jar").await,))
                .await
                .unwrap();
            assert_eq!(entry(&jvm, &zip, "x").await, Some((3, b"one".to_vec())));
            assert_eq!(entry(&jvm, &zip, "none").await, None);

            let mut zip_data: Box<dyn jvm::ClassInstance> = jvm.get_field(&zip, "java/util/zip/ZipFile", "zipData", "[B").await.unwrap();
            let wiped = vec![0; jar_a.len() - central];
            jvm.array_raw_buffer_mut(&mut zip_data).await.unwrap().write(central, &wiped).unwrap();
            assert_eq!(entry(&jvm, &zip, "x").await, Some((3, b"one".to_vec())));
            assert_eq!(entry(&jvm, &zip, "only-a").await, Some((1, b"a".to_vec())));
            assert_eq!(entry(&jvm, &zip, "none").await, None);

            let _: () = jvm
                .invoke_special(&zip, "java/util/zip/ZipFile", "<init>", "(Ljava/io/File;)V", (file(&jvm, "b.jar").await,))
                .await
                .unwrap();
            assert_eq!(entry(&jvm, &zip, "x").await, Some((3, b"two".to_vec())));
            assert_eq!(entry(&jvm, &zip, "only-b").await, Some((1, b"b".to_vec())));
            assert_eq!(entry(&jvm, &zip, "only-a").await, None);

            done_clone.store(true, Ordering::Relaxed);
            Ok::<_, wie_util::WieError>(())
        });

        while !done.load(Ordering::Relaxed) {
            system.tick()?;
        }

        Ok(())
    }

    /// A jar of stored entries — the CRC is real because the zip reader checks it.
    pub(crate) fn stored_zip(entries: &[(&str, &[u8])]) -> Vec<u8> {
        fn crc32(data: &[u8]) -> u32 {
            !data.iter().fold(!0u32, |c, &b| {
                (0..8).fold(c ^ b as u32, |c, _| if c & 1 == 1 { (c >> 1) ^ 0xedb8_8320 } else { c >> 1 })
            })
        }
        let (mut out, mut central) = (Vec::new(), Vec::new());
        for (name, data) in entries {
            let offset = out.len() as u32;
            let head = |sig: u32| {
                let mut h = sig.to_le_bytes().to_vec();
                h.extend([20, 0, 0, 0, 0, 0, 0, 0, 0, 0]); // version, flags, stored, time, date
                h.extend(crc32(data).to_le_bytes());
                h.extend((data.len() as u32).to_le_bytes());
                h.extend((data.len() as u32).to_le_bytes());
                h.extend((name.len() as u16).to_le_bytes());
                h.extend([0, 0]); // extra length
                h
            };
            out.extend(head(0x0403_4b50));
            out.extend(name.as_bytes());
            out.extend(*data);
            let mut c = 0x0201_4b50u32.to_le_bytes().to_vec();
            c.extend([20, 0]); // made by
            c.extend(&head(0)[4..]);
            c.extend([0; 10]); // comment length, disk, internal, external attributes
            c.extend(offset.to_le_bytes());
            c.extend(name.as_bytes());
            central.extend(c);
        }
        let (at, size, count) = (out.len() as u32, central.len() as u32, entries.len() as u16);
        out.extend(central);
        out.extend(0x0605_4b50u32.to_le_bytes());
        out.extend([0, 0, 0, 0]);
        out.extend(count.to_le_bytes());
        out.extend(count.to_le_bytes());
        out.extend(size.to_le_bytes());
        out.extend(at.to_le_bytes());
        out.extend([0, 0]);
        out
    }
}
