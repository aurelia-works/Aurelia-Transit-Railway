#!/usr/bin/env python3
"""Makes the announcer's recorded phrases, one set per line style, with the same Kokoro voices the Sound tab downloads.

Run once on a developer machine; nothing here runs in game. The clips, their sound events and one voice pack per style
are written into the ATA resources:

  assets/aurelia_transit_architecture/sounds/voice/<style>/phrase_<name>.ogg
  assets/aurelia_transit_architecture/sounds.json             (events voice.<style>.phrase.<name>)
  assets/aurelia_transit_architecture/aurelia_voice/builtin_<style>.json

A real recording can replace a clip later under the same file name; then set its duration_ms in builtin_<style>.json
(or ship a higher-priority pack, see docs/VOICE_PACKS.md).

Needs ffmpeg with libvorbis, the sherpa-onnx 1.13.8 engine and the kokoro-int8-multi-lang-v1_0 model, both pinned by
SHA-256 in org.mtr.aurelia.client.voice.VoiceCatalog. Usage:

  python3 tools/voice/make_announcer_clips.py --engine <sherpa-onnx folder> --model <kokoro folder>
"""

import argparse
import json
import os
import subprocess
import sys
import tempfile

RESOURCES = os.path.join(os.path.dirname(__file__), "..", "..", "fabric", "src", "main", "resources", "assets", "aurelia_transit_architecture")
NAMESPACE = "aurelia_transit_architecture"
PRIORITY = -90  # above the unstyled built-in pack (-100), below any pack a player adds
TARGET_LUFS = -16.0

# Line style -> Kokoro speaker and word list, as in VoiceCatalog (Isabella 22, Lewis 27, Michael 16).
VOICES = {
    "uk": (22, "lexicon-gb-en.txt"),
    "eu": (27, "lexicon-gb-en.txt"),
    "us": (16, "lexicon-us-en.txt"),
}

# What the on-train announcer says (AnnouncerLogic) and the doors-closing line (Announcer.doorsClosing, whose words are
# gui.aurelia.doors_closing.<style> in assets/aurelia/lang/en_us.json). Same words as the subtitles.
COMMON = {
    "next_station_is": "The next station is",
    "arriving_at": "Arriving at",
    "change_here_for": "Change here for",
    "this_train_continues_as": "This train continues as",
    "to": "to",
    "this_is_the_last_stop": "This is the last stop.",
    "take_belongings": "Please take all of your belongings with you.",
}
STYLE_ONLY = {
    "uk": {"doors_closing": "Doors closing. Please stand clear of the doors."},
    "eu": {"doors_closing": "Doors closing."},
    "us": {"stand_clear_closing_doors": "Stand clear of the closing doors, please."},
}

TRIM = "silenceremove=start_periods=1:start_threshold=-50dB:start_silence=0.03,areverse," \
       "silenceremove=start_periods=1:start_threshold=-50dB:start_silence=0.05,areverse"


def synthesize(engine, model, speaker, lexicon, text, wav):
    program = os.path.join(engine, "bin", "sherpa-onnx-offline-tts")
    env = dict(os.environ, LD_LIBRARY_PATH=os.path.join(engine, "lib"), DYLD_LIBRARY_PATH=os.path.join(engine, "lib"))
    subprocess.run([
        program,
        "--kokoro-model=" + os.path.join(model, "model.int8.onnx"),
        "--kokoro-voices=" + os.path.join(model, "voices.bin"),
        "--kokoro-tokens=" + os.path.join(model, "tokens.txt"),
        "--kokoro-data-dir=" + os.path.join(model, "espeak-ng-data"),
        "--kokoro-dict-dir=" + os.path.join(model, "dict"),
        "--kokoro-lexicon=" + os.path.join(model, lexicon),
        "--kokoro-length-scale=1.000",
        "--sid=%d" % speaker,
        "--num-threads=4",
        "--output-filename=" + wav,
        text,
    ], check=True, env=env, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)


def loudness(path):
    """Integrated loudness (LUFS) and true peak (dBTP) of a file."""
    out = subprocess.run(["ffmpeg", "-nostats", "-i", path, "-af", "ebur128=peak=true", "-f", "null", "-"], check=True, capture_output=True, text=True).stderr
    summary = out[out.rfind("Summary:"):]
    integrated = float(summary.split("I:")[1].split()[0])
    peak = float(summary.split("Peak:")[1].split()[0])
    return integrated, peak


def encode(wav, ogg):
    trimmed = wav[:-4] + "_trim.wav"
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", wav, "-af", TRIM, "-ac", "1", "-ar", "44100", trimmed], check=True)
    # Every clip at one loudness, so the three voices and their phrases match; a limiter keeps peaks under -1 dB.
    integrated, _ = loudness(trimmed)
    gain = TARGET_LUFS - integrated
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", trimmed, "-af", "volume=%.2fdB,alimiter=limit=0.891:attack=2:release=40:level=false" % gain,
                    "-c:a", "libvorbis", "-q:a", "4", ogg], check=True)
    out = subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", ogg], check=True, capture_output=True, text=True)
    return int(round(float(out.stdout.strip()) * 1000))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--engine", required=True)
    parser.add_argument("--model", required=True)
    args = parser.parse_args()

    sounds_path = os.path.join(RESOURCES, "sounds.json")
    with open(sounds_path, encoding="utf-8") as f:
        sounds = json.load(f)

    with tempfile.TemporaryDirectory() as tmp:
        for style, (speaker, lexicon) in VOICES.items():
            folder = os.path.join(RESOURCES, "sounds", "voice", style)
            os.makedirs(folder, exist_ok=True)
            fragments = {}
            lines = dict(COMMON, **STYLE_ONLY[style])
            for name, text in lines.items():
                wav = os.path.join(tmp, "%s_%s.wav" % (style, name))
                synthesize(args.engine, args.model, speaker, lexicon, text, wav)
                duration = encode(wav, os.path.join(folder, "phrase_%s.ogg" % name))
                event = "voice.%s.phrase.%s" % (style, name)
                sounds[event] = {"sounds": [{"name": "%s:voice/%s/phrase_%s" % (NAMESPACE, style, name), "stream": False}]}
                fragments["phrase." + name] = {"duration_ms": duration, "sound": "%s:%s" % (NAMESPACE, event)}
                print("%s %-26s %5d ms  %s" % (style, name, duration, text))
            pack = {"style": style, "priority": PRIORITY, "fragments": dict(sorted(fragments.items()))}
            with open(os.path.join(RESOURCES, "aurelia_voice", "builtin_%s.json" % style), "w", encoding="utf-8") as f:
                json.dump(pack, f, indent=1)
                f.write("\n")

    with open(sounds_path, "w", encoding="utf-8") as f:
        json.dump(sounds, f, indent=2)
        f.write("\n")
    return 0


if __name__ == "__main__":
    sys.exit(main())
