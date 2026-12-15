use alloc::{boxed::Box, vec};

use jvm::{Array, ClassInstance, ClassInstanceRef, Jvm, Result as JvmResult, runtime::JavaLangString};
use jvm_class_proto::{JavaFieldProto, JavaMethodProto};
use jvm_types::{ClassAccessFlags, FieldAccessFlags, MethodAccessFlags};
use rustjava_runtime::classes::java::lang::String;

use wie_jvm_support::{WieJavaClassProto, WieJvmContext};
use wie_midp::classes::javax::microedition::media::Player;

const CLASS: &str = "mmpp/media/MediaPlayer";
const PLAYER: &str = "javax/microedition/media/Player";
const PLAYER_FIELD: &str = "Ljavax/microedition/media/Player;";

/// The loudest level a title sets, as a string: `setVolumeLevel("5")`.
const MAX_VOLUME: i32 = 5;

// class mmpp.media.MediaPlayer
//
// One sound at a time: a title gives it the bytes of a clip (MMF on these handsets), says whether it loops, and
// starts it. A title may extend it. What sounds is the MIDP player (`Manager.createPlayer`), which tells MMF,
// MIDI and WAV apart by content.
pub struct MediaPlayer;

impl MediaPlayer {
    pub fn as_proto() -> WieJavaClassProto {
        WieJavaClassProto {
            name: CLASS,
            parent_class: Some("java/lang/Object"),
            interfaces: vec![],
            methods: vec![
                JavaMethodProto::new("<init>", "()V", Self::init, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new(
                    "setMediaLocation",
                    "(Ljava/lang/String;)V",
                    Self::set_media_location,
                    MethodAccessFlags::PUBLIC,
                ),
                JavaMethodProto::new("setMediaSource", "([B)V", Self::set_media_source, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("setMediaSource", "([BII)V", Self::set_media_source_range, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new(
                    "setVolumeLevel",
                    "(Ljava/lang/String;)V",
                    Self::set_volume_level,
                    MethodAccessFlags::PUBLIC,
                ),
                JavaMethodProto::new(
                    "getVolumeLevel",
                    "()Ljava/lang/String;",
                    Self::get_volume_level,
                    MethodAccessFlags::PUBLIC,
                ),
                JavaMethodProto::new("start", "()V", Self::start, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("pause", "()V", Self::stop, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("resume", "()V", Self::start, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("stop", "()V", Self::stop, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("setPlayBackLoop", "(Z)V", Self::set_play_back_loop, MethodAccessFlags::PUBLIC),
                // Both spellings: the emulator's class has `get…`, and a title's own call is to `is…`.
                JavaMethodProto::new("getPlayBackLoop", "()Z", Self::get_play_back_loop, MethodAccessFlags::PUBLIC),
                JavaMethodProto::new("isPlayBackLoop", "()Z", Self::get_play_back_loop, MethodAccessFlags::PUBLIC),
            ],
            fields: vec![
                JavaFieldProto::new("player", PLAYER_FIELD, FieldAccessFlags::PRIVATE),
                JavaFieldProto::new("loop", "Z", FieldAccessFlags::PRIVATE),
                JavaFieldProto::new("volume", "Ljava/lang/String;", FieldAccessFlags::PRIVATE),
            ],
            access_flags: ClassAccessFlags::PUBLIC,
        }
    }

    async fn init(jvm: &Jvm, _: &mut WieJvmContext, mut this: ClassInstanceRef<Self>) -> JvmResult<()> {
        tracing::debug!("mmpp.media.MediaPlayer::<init>({this:?})");

        let _: () = jvm.invoke_special(&this, "java/lang/Object", "<init>", "()V", ()).await?;
        let volume = JavaLangString::from_rust_string(jvm, "5").await?;
        jvm.put_field(&mut this, CLASS, "volume", "Ljava/lang/String;", volume).await
    }

    async fn set_media_location(jvm: &Jvm, _: &mut WieJvmContext, this: ClassInstanceRef<Self>, location: ClassInstanceRef<String>) -> JvmResult<()> {
        tracing::debug!("mmpp.media.MediaPlayer::setMediaLocation({this:?}, {location:?})");

        if location.is_null() {
            return Err(jvm.exception("java/lang/NullPointerException", "location is null").await);
        }
        // A name in the title's jar, as `Class.getResourceAsStream` reads one.
        let class: Box<dyn ClassInstance> = jvm
            .invoke_virtual(&location, "java/lang/String", "getClass", "()Ljava/lang/Class;", ())
            .await?;
        let stream: ClassInstanceRef<()> = jvm
            .invoke_virtual(
                &class,
                "java/lang/Class",
                "getResourceAsStream",
                "(Ljava/lang/String;)Ljava/io/InputStream;",
                (location.clone(),),
            )
            .await?;
        if stream.is_null() {
            tracing::warn!("mmpp.media.MediaPlayer::setMediaLocation: nothing at {location:?}");
            return Self::replace_player(jvm, this, None).await;
        }

        Self::replace_player(jvm, this, Some(stream.into())).await
    }

    async fn set_media_source(
        jvm: &Jvm,
        context: &mut WieJvmContext,
        this: ClassInstanceRef<Self>,
        data: ClassInstanceRef<Array<i8>>,
    ) -> JvmResult<()> {
        if data.is_null() {
            return Err(jvm.exception("java/lang/NullPointerException", "data is null").await);
        }
        let length = jvm.array_length(&data).await? as i32;

        Self::set_media_source_range(jvm, context, this, data, 0, length).await
    }

    async fn set_media_source_range(
        jvm: &Jvm,
        _: &mut WieJvmContext,
        this: ClassInstanceRef<Self>,
        data: ClassInstanceRef<Array<i8>>,
        offset: i32,
        length: i32,
    ) -> JvmResult<()> {
        tracing::debug!("mmpp.media.MediaPlayer::setMediaSource({this:?}, {data:?}, {offset}, {length})");

        if data.is_null() {
            return Err(jvm.exception("java/lang/NullPointerException", "data is null").await);
        }
        let stream = jvm.new_class("java/io/ByteArrayInputStream", "([BII)V", (data, offset, length)).await?;

        Self::replace_player(jvm, this, Some(stream)).await
    }

    /// The clip changes: the player of the one before is closed — it holds a sink handle a title that sets a
    /// source for every sound would otherwise pile up — and the new one takes the level set so far.
    async fn replace_player(jvm: &Jvm, mut this: ClassInstanceRef<Self>, stream: Option<Box<dyn ClassInstance>>) -> JvmResult<()> {
        let previous: ClassInstanceRef<Player> = jvm.get_field(&this, CLASS, "player", PLAYER_FIELD).await?;
        if !previous.is_null() {
            let _: () = jvm.invoke_virtual(&previous, PLAYER, "close", "()V", ()).await?;
        }
        let player: ClassInstanceRef<Player> = match stream {
            Some(stream) => {
                jvm.invoke_static(
                    "javax/microedition/media/Manager",
                    "createPlayer",
                    "(Ljava/io/InputStream;Ljava/lang/String;)Ljavax/microedition/media/Player;",
                    (stream, None),
                )
                .await?
            }
            None => None.into(),
        };
        jvm.put_field(&mut this, CLASS, "player", PLAYER_FIELD, player).await?;

        Self::apply_volume(jvm, &this).await
    }

    async fn set_volume_level(jvm: &Jvm, _: &mut WieJvmContext, mut this: ClassInstanceRef<Self>, level: ClassInstanceRef<String>) -> JvmResult<()> {
        tracing::debug!("mmpp.media.MediaPlayer::setVolumeLevel({this:?}, {level:?})");

        if level.is_null() {
            return Err(jvm.exception("java/lang/NullPointerException", "level is null").await);
        }
        jvm.put_field(&mut this, CLASS, "volume", "Ljava/lang/String;", level).await?;

        Self::apply_volume(jvm, &this).await
    }

    /// The level string as the share of the loudest, on the player there is. A string that is no number leaves
    /// the player as loud as it was.
    async fn apply_volume(jvm: &Jvm, this: &ClassInstanceRef<Self>) -> JvmResult<()> {
        let player: ClassInstanceRef<Player> = jvm.get_field(this, CLASS, "player", PLAYER_FIELD).await?;
        if player.is_null() {
            return Ok(());
        }
        let volume: ClassInstanceRef<String> = jvm.get_field(this, CLASS, "volume", "Ljava/lang/String;").await?;
        let Ok(level) = JavaLangString::to_rust_string(jvm, &volume).await?.trim().parse::<i32>() else {
            return Ok(());
        };
        let name = JavaLangString::from_rust_string(jvm, "VolumeControl").await?;
        let control: Box<dyn ClassInstance> = jvm
            .invoke_virtual(
                &player,
                PLAYER,
                "getControl",
                "(Ljava/lang/String;)Ljavax/microedition/media/Control;",
                (name,),
            )
            .await?;
        let _: i32 = jvm
            .invoke_virtual(
                &control,
                "javax/microedition/media/control/VolumeControl",
                "setLevel",
                "(I)I",
                (level.clamp(0, MAX_VOLUME) * 100 / MAX_VOLUME,),
            )
            .await?;

        Ok(())
    }

    async fn get_volume_level(jvm: &Jvm, _: &mut WieJvmContext, this: ClassInstanceRef<Self>) -> JvmResult<ClassInstanceRef<String>> {
        tracing::debug!("mmpp.media.MediaPlayer::getVolumeLevel({this:?})");

        jvm.get_field(&this, CLASS, "volume", "Ljava/lang/String;").await
    }

    // Also `resume`: the sink keeps no position, so a paused clip starts over.
    async fn start(jvm: &Jvm, _: &mut WieJvmContext, this: ClassInstanceRef<Self>) -> JvmResult<()> {
        tracing::debug!("mmpp.media.MediaPlayer::start({this:?})");

        let player: ClassInstanceRef<Player> = jvm.get_field(&this, CLASS, "player", PLAYER_FIELD).await?;
        if player.is_null() {
            return Ok(());
        }
        let repeat: bool = jvm.get_field(&this, CLASS, "loop", "Z").await?;
        let _: () = jvm
            .invoke_virtual(&player, PLAYER, "setLoopCount", "(I)V", (if repeat { -1 } else { 1 },))
            .await?;

        jvm.invoke_virtual(&player, PLAYER, "start", "()V", ()).await
    }

    // Also `pause`.
    async fn stop(jvm: &Jvm, _: &mut WieJvmContext, this: ClassInstanceRef<Self>) -> JvmResult<()> {
        tracing::debug!("mmpp.media.MediaPlayer::stop({this:?})");

        let player: ClassInstanceRef<Player> = jvm.get_field(&this, CLASS, "player", PLAYER_FIELD).await?;
        if player.is_null() {
            return Ok(());
        }

        jvm.invoke_virtual(&player, PLAYER, "stop", "()V", ()).await
    }

    async fn set_play_back_loop(jvm: &Jvm, _: &mut WieJvmContext, mut this: ClassInstanceRef<Self>, repeat: bool) -> JvmResult<()> {
        tracing::debug!("mmpp.media.MediaPlayer::setPlayBackLoop({this:?}, {repeat})");

        jvm.put_field(&mut this, CLASS, "loop", "Z", repeat).await
    }

    async fn get_play_back_loop(jvm: &Jvm, _: &mut WieJvmContext, this: ClassInstanceRef<Self>) -> JvmResult<bool> {
        tracing::debug!("mmpp.media.MediaPlayer::getPlayBackLoop({this:?})");

        jvm.get_field(&this, CLASS, "loop", "Z").await
    }
}

#[cfg(test)]
mod tests {
    use alloc::{boxed::Box, vec::Vec};

    use jvm::{ClassInstanceRef, runtime::JavaLangString};
    use rustjava_runtime::classes::java::lang::String;
    use test_utils::{TestPlatform, run_jvm_test_with_system};
    use wie_backend::AudioCommand;

    use super::CLASS;

    /// `Some(repeat)` for a play, `None` for a stop — what reached the sink, in order.
    fn sounded(log: &[AudioCommand]) -> Vec<Option<bool>> {
        log.iter()
            .map(|command| match command {
                AudioCommand::Play { repeat, .. } => Some(*repeat),
                AudioCommand::Stop { .. } => None,
            })
            .collect()
    }

    // The order a title uses it in: loop or not, the clip's bytes, start — and stop before the next clip. A
    // player with no clip yet is silent, not an error (a title stops it before it ever set one).
    #[test]
    fn a_clip_sounds_once_or_looped_as_it_was_told_before_start() -> wie_util::Result<()> {
        let platform = TestPlatform::new();
        let log = platform.audio_log();
        let seen = log.clone();

        run_jvm_test_with_system(
            Box::new([wie_midp::get_protos().into(), crate::get_protos().into()]),
            Box::new(platform),
            |jvm, _system| async move {
                let player = jvm.new_class(CLASS, "()V", ()).await?;
                let _: () = jvm.invoke_virtual(&player, CLASS, "stop", "()V", ()).await?;
                let _: () = jvm.invoke_virtual(&player, CLASS, "start", "()V", ()).await?;
                assert!(sounded(&seen.lock()).is_empty());

                let clip = jvm.instantiate_array("B", 0).await?;
                let _: () = jvm.invoke_virtual(&player, CLASS, "setPlayBackLoop", "(Z)V", (true,)).await?;
                let _: () = jvm.invoke_virtual(&player, CLASS, "setMediaSource", "([B)V", (clip.clone(),)).await?;
                let _: () = jvm.invoke_virtual(&player, CLASS, "start", "()V", ()).await?;
                assert!(jvm.invoke_virtual::<_, bool>(&player, CLASS, "isPlayBackLoop", "()Z", ()).await?);
                assert!(jvm.invoke_virtual::<_, bool>(&player, CLASS, "getPlayBackLoop", "()Z", ()).await?);
                let _: () = jvm.invoke_virtual(&player, CLASS, "stop", "()V", ()).await?;

                let _: () = jvm.invoke_virtual(&player, CLASS, "setPlayBackLoop", "(Z)V", (false,)).await?;
                let _: () = jvm.invoke_virtual(&player, CLASS, "setMediaSource", "([BII)V", (clip, 0, 0)).await?;
                let _: () = jvm.invoke_virtual(&player, CLASS, "start", "()V", ()).await?;
                assert_eq!(sounded(&seen.lock()), [Some(true), None, Some(false)]);

                // a level is kept as the title gave it, whether or not it is a number
                for level in ["3", "0", "loud"] {
                    let java_level = JavaLangString::from_rust_string(&jvm, level).await?;
                    let _: () = jvm
                        .invoke_virtual(&player, CLASS, "setVolumeLevel", "(Ljava/lang/String;)V", (java_level,))
                        .await?;
                    let kept: ClassInstanceRef<String> = jvm.invoke_virtual(&player, CLASS, "getVolumeLevel", "()Ljava/lang/String;", ()).await?;
                    assert_eq!(JavaLangString::to_rust_string(&jvm, &kept).await?, level);
                }

                Ok(())
            },
        )
    }
}
