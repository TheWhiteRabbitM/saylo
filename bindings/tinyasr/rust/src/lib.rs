#![allow(non_snake_case)]

use jni::objects::{JClass, JString};
use jni::sys::{jshortArray, jstring};
use jni::JNIEnv;
use std::fs;
use std::panic::{catch_unwind, AssertUnwindSafe};
use std::ptr;
use tinyasr::{lid, Files, Models, Transcription, Word, DEFAULT_BEAM};

const MAX_THREADS: usize = 4;
const CHUNK_SAMPLES: usize = 16_000 * 10;

/// The language spoken in `pcm` (mono, 16 kHz) among `candidates`, or an empty string when nobody speaks.
fn detect(lid_path: &str, vad_path: &str, candidates: &str, pcm: &[i16]) -> Result<String, String> {
    let mut model = lid::Model::from_bytes(&read(lid_path)?).map_err(|e| e.to_string())?;
    model.set_vad(&read(vad_path)?).map_err(|e| e.to_string())?;

    let candidates: Vec<&str> = candidates.split(',').collect();
    Ok(model
        .detect(&to_float(pcm), &candidates)
        .map(|(lang, _)| lang.to_string())
        .unwrap_or_default())
}

/// The words spoken in `pcm` (mono, 16 kHz). The models live only as long as the call: they take about 120 MB.
fn transcribe(asr_path: &str, vad_path: &str, lang: &str, pcm: &[i16]) -> Result<String, String> {
    let (asr, vad) = (read(asr_path)?, read(vad_path)?);
    let mut models = Models::load(Files { asr: &asr, vad: &vad }).map_err(|e| e.to_string())?;
    drop(asr);
    models.set_threads(std::thread::available_parallelism().map_or(1, |n| (n.get() / 2).clamp(1, MAX_THREADS)));

    let mut spoken = String::new();
    let mut transcription = Transcription::new(&models, lang, DEFAULT_BEAM)?;
    for chunk in pcm.chunks(CHUNK_SAMPLES) {
        transcription.push(&to_float(chunk));
        transcription.by_ref().flatten().for_each(|word| append(&mut spoken, &word));
    }
    transcription.finish();
    transcription.by_ref().flatten().for_each(|word| append(&mut spoken, &word));

    Ok(spoken)
}

fn append(spoken: &mut String, word: &Word) {
    if !word.join && !spoken.is_empty() {
        spoken.push(' ');
    }
    spoken.push_str(&word.text);
}

fn read(path: &str) -> Result<Vec<u8>, String> {
    fs::read(path).map_err(|e| e.to_string())
}

fn to_float(pcm: &[i16]) -> Vec<f32> {
    pcm.iter().map(|&sample| f32::from(sample) / 32_768.0).collect()
}

fn text(env: &JNIEnv, value: JString) -> Result<String, String> {
    env.get_string(value).map(Into::into).map_err(|e| e.to_string())
}

fn samples(env: &JNIEnv, array: jshortArray) -> Result<Vec<i16>, String> {
    let length = env.get_array_length(array).map_err(|e| e.to_string())?;
    let mut pcm = vec![0i16; length as usize];
    env.get_short_array_region(array, 0, &mut pcm).map_err(|e| e.to_string())?;
    Ok(pcm)
}

/// Runs `work` and turns whatever goes wrong, panics included, into a Java exception.
fn answer(env: &JNIEnv, work: impl FnOnce() -> Result<String, String>) -> jstring {
    let result = catch_unwind(AssertUnwindSafe(work))
        .unwrap_or_else(|_| Err("the recognizer stopped".to_string()))
        .and_then(|text| env.new_string(text).map_err(|e| e.to_string()));

    match result {
        Ok(text) => text.into_inner(),
        Err(message) => {
            let _ = env.throw_new("java/lang/IllegalStateException", message);
            ptr::null_mut()
        }
    }
}

#[no_mangle]
pub extern "system" fn Java_io_paritytech_polkadotapp_tinyasr_TinyAsrNative_detect(
    env: JNIEnv,
    _class: JClass,
    lid_path: JString,
    vad_path: JString,
    candidates: JString,
    pcm: jshortArray,
) -> jstring {
    answer(&env, || {
        detect(&text(&env, lid_path)?, &text(&env, vad_path)?, &text(&env, candidates)?, &samples(&env, pcm)?)
    })
}

#[no_mangle]
pub extern "system" fn Java_io_paritytech_polkadotapp_tinyasr_TinyAsrNative_transcribe(
    env: JNIEnv,
    _class: JClass,
    asr_path: JString,
    vad_path: JString,
    lang: JString,
    pcm: jshortArray,
) -> jstring {
    answer(&env, || {
        transcribe(&text(&env, asr_path)?, &text(&env, vad_path)?, &text(&env, lang)?, &samples(&env, pcm)?)
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    /// Needs the model files: TINYASR_MODELS is a folder with them, uncompressed, and 16 kHz mono recordings named <language>*.wav.
    #[test]
    fn recognizes_the_recordings() {
        let Ok(folder) = std::env::var("TINYASR_MODELS") else { return };
        let path = |name: &str| format!("{folder}/{name}");

        for entry in fs::read_dir(&folder).unwrap() {
            let name = entry.unwrap().file_name().into_string().unwrap();
            if !name.ends_with(".wav") {
                continue;
            }
            let bytes = fs::read(path(&name)).unwrap();
            let pcm: Vec<i16> = bytes[44..].chunks_exact(2).map(|b| i16::from_le_bytes([b[0], b[1]])).collect();

            let lang = detect(&path("tinylid.bin"), &path("silero_vad.onnx"), "en,es,it,pt,fr,de", &pcm).unwrap();
            assert_eq!(name[..2], lang);

            let pack = if lang == "fr" || lang == "de" { "fr-de.tzf" } else { "en-es-it-pt.tzf" };
            let started = std::time::Instant::now();
            let words = transcribe(&path(pack), &path("silero_vad.onnx"), &lang, &pcm).unwrap();
            println!("{name}: {:.1}s of sound in {:.1}s: {words}", pcm.len() as f32 / 16_000.0, started.elapsed().as_secs_f32());
            assert!(!words.is_empty());
        }
    }

    #[test]
    fn a_missing_or_broken_model_is_an_error() {
        assert!(transcribe("/nowhere", "/nowhere", "it", &[0; 100]).is_err());

        let broken = std::env::temp_dir().join("tinyasr-broken.bin");
        fs::write(&broken, [7u8; 5000]).unwrap();
        let broken = broken.to_str().unwrap();
        assert!(transcribe(broken, broken, "it", &[0; 100]).is_err());
        assert!(detect(broken, broken, "it", &[0; 100]).is_err());
    }
}
