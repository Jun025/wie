use alloc::{
    boxed::Box,
    collections::{BTreeMap, BTreeSet},
    sync::{Arc, Weak},
    vec,
    vec::Vec,
};

use smaf_player::{SmafEvent, parse_smaf};

use super::audio_formats;
use crate::{AudioCommand, AudioEventData, AudioHandle, AudioSequence, AudioSink, TimedAudioEvent};

#[derive(Debug)]
pub enum AudioError {
    InvalidHandle,
}

pub struct Audio {
    sink: Box<dyn AudioSink>,
    files: BTreeMap<AudioHandle, Arc<AudioSequence>>,
    playing: BTreeSet<AudioHandle>,
    last_audio_handle: AudioHandle,
    /// Volume the game set on a handle (0.0..=1.0); absent = 1.0.
    volumes: BTreeMap<AudioHandle, f32>,
    /// Volume the game set for all its sound (0.0..=1.0) — multiplies every handle's.
    master_volume: f32,
    /// What is decoded and still held, by the bytes it was decoded from — `[load, load_smaf]`, which
    /// read a MIDI file differently. A title loads the same clip again for every play (a new
    /// `Clip` or `Player` each time, never closed): each load decoded it again and kept another copy
    /// for the session. Now such loads share one decoded sequence, and a handle the game leaks costs
    /// a map entry. The key is the bytes themselves, not a hash of them — nothing to collide.
    /// ponytail: held only while a handle (or the sink) holds the sequence — a clip closed before
    /// it is loaded again is decoded again (20 µs for a typical clip); a small strong LRU if that costs.
    decoded: [BTreeMap<Box<[u8]>, Weak<AudioSequence>>; 2],
}

impl Audio {
    pub fn new(sink: Box<dyn AudioSink>) -> Self {
        Self {
            sink,
            files: BTreeMap::new(),
            playing: BTreeSet::new(),
            last_audio_handle: 0,
            volumes: BTreeMap::new(),
            master_volume: 1.0,
            decoded: [BTreeMap::new(), BTreeMap::new()],
        }
    }

    pub fn load_smaf(&mut self, data: &[u8]) -> Result<AudioHandle, AudioError> {
        Ok(self.load_decoded(1, data, |data| convert_smaf_events(parse_smaf_in(data))))
    }

    /// A clip whose format is told by its first bytes: Standard MIDI File, PCM WAV, else SMAF —
    /// what MIDP's `Manager.createPlayer` gets, where the declared type is often wrong or null.
    pub fn load(&mut self, data: &[u8]) -> Result<AudioHandle, AudioError> {
        // PCM is not shared: decoding it is little more than a copy, and the bytes kept as the key
        // would be half as much again as the samples (measured: +50% held by 835acd535a5f's two WAVs).
        if let Some(sequence) = audio_formats::parse_wav(data) {
            return Ok(self.load_sequence(sequence));
        }

        Ok(self.load_decoded(0, data, |data| {
            audio_formats::parse_midi(data).unwrap_or_else(|| convert_smaf_events(parse_smaf_in(data)))
        }))
    }

    fn load_decoded(&mut self, reader: usize, data: &[u8], decode: impl FnOnce(&[u8]) -> AudioSequence) -> AudioHandle {
        let decoded = &mut self.decoded[reader];
        let sequence = decoded.get(data).and_then(Weak::upgrade).unwrap_or_else(|| {
            let sequence = Arc::new(decode(data));
            decoded.retain(|_, held| held.strong_count() > 0);
            decoded.insert(data.into(), Arc::downgrade(&sequence));
            sequence
        });

        self.load_shared(sequence)
    }

    pub fn load_sequence(&mut self, sequence: AudioSequence) -> AudioHandle {
        self.load_shared(Arc::new(sequence))
    }

    fn load_shared(&mut self, sequence: Arc<AudioSequence>) -> AudioHandle {
        let audio_handle = self.last_audio_handle;

        self.last_audio_handle += 1;
        self.files.insert(audio_handle, sequence);

        audio_handle
    }

    /// Replaces what `audio_handle` plays (a tone player given a new `ToneControl` sequence).
    pub fn replace(&mut self, audio_handle: AudioHandle, sequence: AudioSequence) -> Result<(), AudioError> {
        let file = self.files.get_mut(&audio_handle).ok_or(AudioError::InvalidHandle)?;
        *file = Arc::new(sequence);

        Ok(())
    }

    pub fn play(&mut self, audio_handle: AudioHandle, repeat: bool) -> Result<u64, AudioError> {
        let sequence = self.files.get(&audio_handle).cloned().ok_or(AudioError::InvalidHandle)?;
        let duration = sequence.duration;

        self.stop(audio_handle);
        self.playing.insert(audio_handle);
        self.sink.set_gain(audio_handle, self.gain(audio_handle));
        self.sink.send(AudioCommand::Play {
            handle: audio_handle,
            sequence,
            repeat,
        });

        Ok(duration)
    }

    /// Milliseconds from the start of the sequence to its last event.
    pub fn duration(&self, audio_handle: AudioHandle) -> Option<u64> {
        self.files.get(&audio_handle).map(|sequence| sequence.duration)
    }

    pub fn stop(&mut self, audio_handle: AudioHandle) {
        if self.playing.remove(&audio_handle) {
            self.sink.send(AudioCommand::Stop { handle: audio_handle });
        }
    }

    pub fn close(&mut self, audio_handle: AudioHandle) -> Result<(), AudioError> {
        self.stop(audio_handle);

        self.volumes.remove(&audio_handle);
        if self.files.remove(&audio_handle).is_none() {
            return Err(AudioError::InvalidHandle);
        }

        Ok(())
    }

    /// Drops what `audio_handle` holds without stopping it — for a clip that is given new data
    /// while its last play may still sound. The sink holds its own reference to a playing sequence,
    /// so that sound runs to its end as it always did; the handle just cannot be played again.
    /// Until 2026-12-01 nothing dropped it: a WIPI-C title puts its data again before every play,
    /// each put is a new handle, and every one stayed loaded for the session (docs/report/0619).
    /// A handle still in `playing` keeps its volume: a one-shot never leaves that set, and a master
    /// volume change must reach it with the gain it had.
    pub fn release(&mut self, audio_handle: AudioHandle) {
        self.files.remove(&audio_handle);
        if !self.playing.contains(&audio_handle) {
            self.volumes.remove(&audio_handle);
        }
    }

    /// The game's volume for one handle, `0.0..=1.0`. Takes effect at once if it is playing.
    pub fn set_volume(&mut self, audio_handle: AudioHandle, volume: f32) -> Result<(), AudioError> {
        if !self.files.contains_key(&audio_handle) {
            return Err(AudioError::InvalidHandle);
        }

        self.volumes.insert(audio_handle, volume.clamp(0.0, 1.0));
        if self.playing.contains(&audio_handle) {
            self.sink.set_gain(audio_handle, self.gain(audio_handle));
        }

        Ok(())
    }

    pub fn volume(&self, audio_handle: AudioHandle) -> f32 {
        self.volumes.get(&audio_handle).copied().unwrap_or(1.0)
    }

    /// The game's volume for all its sound, `0.0..=1.0`, on top of each handle's own.
    pub fn set_master_volume(&mut self, volume: f32) {
        self.master_volume = volume.clamp(0.0, 1.0);
        for &audio_handle in &self.playing {
            self.sink.set_gain(audio_handle, self.gain(audio_handle));
        }
    }

    pub fn master_volume(&self) -> f32 {
        self.master_volume
    }

    fn gain(&self, audio_handle: AudioHandle) -> f32 {
        self.master_volume * self.volume(audio_handle)
    }
}

// A KTF title hands `MC_mdaClipPutData` a 13,000-byte buffer holding a 10,201-byte SMAF file;
// `Smaf::parse` reads chunks up to the end of the slice and needs exactly the CRC after the last
// one, so the padding failed the whole parse and every play was an empty sequence. When the whole
// buffer yields nothing, parse it again cut at the length the `MMMD` header declares.
// Since smaf 0.1.4 (2026-11-23 upstream merge) the parser itself stops at that length, so a header
// that understates it no longer parses whole: a declared 0 is an empty sequence. Of 6,692 SMAF
// entries in the local corpus 172 understate their length and none declares 0 (docs/report/0586).
// The declared length is a u32 straight from the file: `saturating_add`, or a broken header near
// u32::MAX overflows (a debug panic on wasm32, where usize is 32 bits).
fn parse_smaf_in(data: &[u8]) -> Vec<(usize, SmafEvent)> {
    let events = parse_smaf(data);
    match data {
        [b'M', b'M', b'M', b'D', a, b, c, d, ..] if events.is_empty() => {
            parse_smaf(&data[..data.len().min(u32::from_be_bytes([*a, *b, *c, *d]).saturating_add(8) as usize)])
        }
        _ => events,
    }
}

// `duration` runs to the end of the longest PCM sample when that is past the last event — as WAV's
// does, and as the featurephone worklet already measures it (`audio_worklet.js` `load`). Ending at
// the last event, the KTF/LGT clip END_OF_DATA arrived while the sample still played: 863b8ab6a21d's
// sync clip (one wave at 2.7 s) ended before its 3 s measurement and the sync screen never closed.
fn convert_smaf_events(events: Vec<(usize, SmafEvent)>) -> AudioSequence {
    let duration = events
        .iter()
        .map(|(time, event)| {
            let tail = match event {
                SmafEvent::Wave {
                    channel,
                    sampling_rate,
                    data,
                } if *sampling_rate > 0 => (data.len() as u64 / (*channel).max(1) as u64) * 1000 / *sampling_rate as u64,
                _ => 0,
            };
            *time as u64 + tail
        })
        .max()
        .unwrap_or(0);
    let events = events
        .into_iter()
        .filter_map(|(time, event)| {
            let data = match event {
                SmafEvent::Wave {
                    channel,
                    sampling_rate,
                    data,
                } => AudioEventData::Wave {
                    channels: channel,
                    sampling_rate,
                    samples: data,
                },
                SmafEvent::MidiNoteOn { channel, note, velocity } => AudioEventData::Midi(vec![0x90 | channel, note, velocity]),
                SmafEvent::MidiNoteOff { channel, note, velocity } => AudioEventData::Midi(vec![0x80 | channel, note, velocity]),
                SmafEvent::MidiProgramChange { channel, program } => AudioEventData::Midi(vec![0xc0 | channel, program]),
                SmafEvent::MidiControlChange { channel, control, value } => AudioEventData::Midi(vec![0xb0 | channel, control, value]),
                SmafEvent::MidiPitchBend { channel, value } => {
                    AudioEventData::Midi(vec![0xe0 | channel, (value & 0x7f) as u8, ((value >> 7) & 0x7f) as u8])
                }
                SmafEvent::MidiSysEx(data) => AudioEventData::Midi(data),
                SmafEvent::End => return None,
            };

            Some(TimedAudioEvent { time: time as u64, data })
        })
        .collect();

    AudioSequence { duration, events }
}

#[cfg(test)]
mod tests {
    extern crate std;

    use alloc::{boxed::Box, collections::BTreeMap, sync::Arc, vec, vec::Vec};
    use std::sync::Mutex;

    use smaf_player::SmafEvent;

    use super::{Audio, convert_smaf_events};
    use crate::{AudioCommand, AudioEventData, AudioSequence, AudioSink, TimedAudioEvent};

    struct RecordingSink(Arc<Mutex<Vec<AudioCommand>>>);

    impl AudioSink for RecordingSink {
        fn send(&self, command: AudioCommand) {
            self.0.lock().unwrap().push(command);
        }
    }

    // 8000 stereo frames at 8 kHz = 1000 ms from 100 ms: the clip lasts to 1100, past its last event.
    #[test]
    fn smaf_duration_covers_the_longest_pcm_tail() {
        let wave = SmafEvent::Wave {
            channel: 2,
            sampling_rate: 8000,
            data: vec![0; 16000],
        };
        let sequence = convert_smaf_events(vec![(100, wave), (900, SmafEvent::End)]);

        assert_eq!(sequence.duration, 1100);
    }

    #[test]
    fn converts_smaf_events_to_timed_transport() {
        let sequence = convert_smaf_events(vec![
            (5, SmafEvent::MidiProgramChange { channel: 2, program: 7 }),
            (10, SmafEvent::MidiPitchBend { channel: 3, value: 0x1234 }),
            (15, SmafEvent::End),
        ]);

        assert_eq!(
            sequence,
            AudioSequence {
                duration: 15,
                events: vec![
                    TimedAudioEvent {
                        time: 5,
                        data: AudioEventData::Midi(vec![0xc2, 7]),
                    },
                    TimedAudioEvent {
                        time: 10,
                        data: AudioEventData::Midi(vec![0xe3, 0x34, 0x24]),
                    },
                ],
            }
        );
    }

    // One note in a format-2 score track, then a buffer padded past the file. Padding is only fatal
    // for some lengths (here 6 or 7 mod 8 — the measured title's 2,799 is one of them).
    #[test]
    fn smaf_in_a_padded_buffer_still_plays_its_notes() {
        let seq = [0x00, 0x90, 0x3c, 0x40, 0x10, 0x00, 0xff, 0x2f, 0x00];
        let mut mtr = vec![0x02, 0x00, 0x02, 0x02];
        mtr.extend([0; 16]);
        mtr.extend(b"Mtsq");
        mtr.extend((seq.len() as u32).to_be_bytes());
        mtr.extend(seq);
        let mut file = b"MMMD".to_vec();
        file.extend((8 + mtr.len() as u32 + 2).to_be_bytes());
        file.extend(b"MTR\x05");
        file.extend((mtr.len() as u32).to_be_bytes());
        file.extend(mtr);
        file.extend([0, 0]);
        file.extend([0; 6]);

        let mut audio = Audio::new(Box::new(RecordingSink(Arc::new(Mutex::new(Vec::new())))));
        let handle = audio.load_smaf(&file).unwrap();

        assert!(!audio.files[&handle].events.is_empty());
    }

    // A broken file whose header declares a length near u32::MAX: no panic, just nothing to play.
    #[test]
    fn smaf_declaring_a_length_near_u32_max_loads_empty() {
        let mut file = b"MMMD".to_vec();
        file.extend(u32::MAX.to_be_bytes());
        file.extend(b"MTR\x05garbage");

        assert!(super::parse_smaf_in(&file).is_empty());
    }

    #[test]
    fn replay_stops_previous_playback_before_starting_again() {
        let commands = Arc::new(Mutex::new(Vec::new()));
        let mut audio = Audio::new(Box::new(RecordingSink(commands.clone())));
        let handle = audio.load_smaf(&[]).unwrap();

        audio.play(handle, false).unwrap();
        audio.play(handle, true).unwrap();

        let commands = commands.lock().unwrap();
        let AudioCommand::Play {
            sequence: first_sequence,
            repeat: false,
            ..
        } = &commands[0]
        else {
            panic!("expected initial play command");
        };
        assert_eq!(commands[1], AudioCommand::Stop { handle });
        let AudioCommand::Play {
            sequence: second_sequence,
            repeat: true,
            ..
        } = &commands[2]
        else {
            panic!("expected replay command");
        };
        assert!(Arc::ptr_eq(first_sequence, second_sequence));
    }

    #[test]
    fn close_stops_playback_and_removes_the_handle() {
        let commands = Arc::new(Mutex::new(Vec::new()));
        let mut audio = Audio::new(Box::new(RecordingSink(commands.clone())));
        let handle = audio.load_smaf(&[]).unwrap();

        audio.play(handle, false).unwrap();
        audio.close(handle).unwrap();

        assert_eq!(commands.lock().unwrap()[1], AudioCommand::Stop { handle });
        assert!(audio.play(handle, false).is_err());
    }

    struct GainSink(Arc<Mutex<Vec<(&'static str, u32, f32)>>>);

    impl AudioSink for GainSink {
        fn send(&self, command: AudioCommand) {
            let entry = match command {
                AudioCommand::Play { handle, .. } => ("play", handle, 0.0),
                AudioCommand::Stop { handle } => ("stop", handle, 0.0),
            };
            self.0.lock().unwrap().push(entry);
        }

        fn set_gain(&self, handle: u32, gain: f32) {
            self.0.lock().unwrap().push(("gain", handle, gain));
        }
    }

    // Every play is preceded by its gain, so a sink never keeps one past the next play; a change
    // reaches the sink only for a playing handle; master multiplies; close forgets the volume.
    #[test]
    fn volume_reaches_the_sink_before_every_play_and_while_playing() {
        let log = Arc::new(Mutex::new(Vec::new()));
        let mut audio = Audio::new(Box::new(GainSink(log.clone())));
        let a = audio.load_smaf(&[]).unwrap();
        let b = audio.load_smaf(&[]).unwrap();

        audio.set_volume(a, 0.5).unwrap();
        audio.play(a, true).unwrap();
        audio.set_master_volume(0.4);
        audio.set_volume(b, 1.5).unwrap();
        audio.play(b, false).unwrap();
        audio.set_volume(a, 0.25).unwrap();

        assert_eq!(
            *log.lock().unwrap(),
            vec![
                ("gain", a, 0.5),
                ("play", a, 0.0),
                ("gain", a, 0.2),
                ("gain", b, 0.4),
                ("play", b, 0.0),
                ("gain", a, 0.1),
            ]
        );
        assert!(audio.set_volume(99, 0.5).is_err());
        audio.close(a).unwrap();
        assert_eq!(audio.volume(a), 1.0);
    }

    // A released handle is gone for the game — no play, no length — but its last play is not cut,
    // and the master volume still reaches that play with the handle's own volume.
    #[test]
    fn release_drops_the_sequence_without_stopping_its_play() {
        let log = Arc::new(Mutex::new(Vec::new()));
        let mut audio = Audio::new(Box::new(GainSink(log.clone())));
        let played = audio.load_smaf(&[]).unwrap();
        let idle = audio.load_smaf(&[]).unwrap();
        audio.set_volume(played, 0.5).unwrap();
        audio.set_volume(idle, 0.5).unwrap();

        audio.play(played, false).unwrap();
        audio.release(played);
        audio.release(idle);
        audio.set_master_volume(0.4);

        assert_eq!(
            *log.lock().unwrap(),
            vec![("gain", played, 0.5), ("play", played, 0.0), ("gain", played, 0.2)]
        );
        assert!(audio.play(played, false).is_err());
        assert_eq!((audio.duration(played), audio.duration(idle)), (None, None));
        assert_eq!((audio.volume(played), audio.volume(idle)), (0.5, 1.0));
    }

    fn note_clip(note: u8) -> Vec<u8> {
        let seq = [0x00, 0x90, note, 0x40, 0x10, 0x00, 0xff, 0x2f, 0x00];
        let mut mtr = vec![0x02, 0x00, 0x02, 0x02];
        mtr.extend([0; 16]);
        mtr.extend(b"Mtsq");
        mtr.extend((seq.len() as u32).to_be_bytes());
        mtr.extend(seq);
        let mut file = b"MMMD".to_vec();
        file.extend((8 + mtr.len() as u32 + 2).to_be_bytes());
        file.extend(b"MTR\x05");
        file.extend((mtr.len() as u32).to_be_bytes());
        file.extend(mtr);
        file.extend([0, 0]);
        file
    }

    // The same bytes loaded again get their own handle and the one decoded sequence; other bytes,
    // and the same bytes read by the other loader, do not share it; once every handle is gone so is
    // the sequence.
    #[test]
    fn loading_the_same_clip_again_shares_what_was_decoded() {
        let mut audio = Audio::new(Box::new(RecordingSink(Arc::new(Mutex::new(Vec::new())))));
        let (clip, other) = (note_clip(0x3c), note_clip(0x3e));
        let first = audio.load_smaf(&clip).unwrap();
        let again = audio.load_smaf(&clip).unwrap();
        let different = audio.load_smaf(&other).unwrap();
        let by_content = audio.load(&clip).unwrap();

        assert_ne!(first, again);
        assert!(!audio.files[&first].events.is_empty());
        assert!(Arc::ptr_eq(&audio.files[&first], &audio.files[&again]));
        assert!(!Arc::ptr_eq(&audio.files[&first], &audio.files[&different]));
        assert!(!Arc::ptr_eq(&audio.files[&first], &audio.files[&by_content]));
        assert_eq!(audio.files[&first], audio.files[&by_content]);

        let held = Arc::downgrade(&audio.files[&first]);
        audio.close(first).unwrap();
        assert!(held.upgrade().is_some());
        audio.release(again);
        assert!(held.upgrade().is_none());
        // the entry of the dropped sequence goes at the next load that decodes
        audio.load_smaf(&note_clip(0x40)).unwrap();
        assert_eq!(audio.decoded[1].len(), 2);
    }

    // PCM is decoded for every load and its bytes are not kept as a key (the comment in `load`:
    // the key would be half as much again as the samples). One WAV loaded twice is two sequences
    // with the same content, and nothing is left in the tables of shared ones.
    #[test]
    fn a_wav_loaded_again_is_not_shared() {
        let mut wav = b"RIFF\0\0\0\0WAVEfmt \x10\0\0\0\x01\0\x01\0".to_vec();
        wav.extend([8000u32.to_le_bytes(), 8000u32.to_le_bytes(), [1, 0, 8, 0]].concat());
        wav.extend(b"data\x03\0\0\0");
        wav.extend([128, 255, 0]);

        let mut audio = Audio::new(Box::new(RecordingSink(Arc::new(Mutex::new(Vec::new())))));
        let first = audio.load(&wav).unwrap();
        let again = audio.load(&wav).unwrap();

        assert!(matches!(audio.files[&first].events[0].data, AudioEventData::Wave { .. }));
        assert_eq!(audio.files[&first], audio.files[&again]);
        assert!(!Arc::ptr_eq(&audio.files[&first], &audio.files[&again]));
        assert!(audio.decoded.iter().all(BTreeMap::is_empty));
    }
}
