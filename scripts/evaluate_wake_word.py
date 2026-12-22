#!/usr/bin/env python3
"""Scores the wake phrases on synthetic voices, with the same model and settings as the app.

    pip install "sherpa-onnx==1.12.40" numpy      # this version still bundles the speech generator
    scripts/prepare_wake_model.sh
    curl -L https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-en_US-libritts_r-medium.tar.bz2 | tar xj
    python3 scripts/evaluate_wake_word.py vits-piper-en_US-libritts_r-medium

Synthetic voices compare phrases fairly, but they do not replace testing on the phone.
"""
import sys
from collections import Counter
from pathlib import Path

import numpy as np
import sherpa_onnx

ROOT = Path(__file__).resolve().parent.parent / "app/src/main/assets/wakeword"
MODEL = ROOT / "model"
RATE = 16000
# file, how it is said, trailing blanks (keep in step with WakePhrase in WakeWordDetector.kt)
PHRASES = [
    ("hi_peter", "Hi Peter", 1),
    ("hello_peter", "Hello Peter", 1),
    ("hey_peter", "Hey Peter", 1),
    ("hey_peter_muya", "Hey Peter Mooya", 1),
    ("hey_p", "Hey P", 4),
]
SCORE, THRESHOLD = 2.0, 0.10  # WakeSensitivity.BALANCED
LOOKALIKES = [
    "Peter is coming later.", "My friend Peter called me.", "Hey Pete, wait.", "Hey, repeat that please.",
    "Hey, pay the meter.", "Hey, people, listen.", "He is a better person.", "It's a matter of time.",
    "Hello, please come in.", "Happy birthday to you.",
]
ORDINARY = [
    "Hey, see you at eight.", "The weather in Nairobi is lovely this morning.", "Restart my phone.",
    "Did you hear what they said on the news today about fuel prices?", "He played the piano while the people danced.",
    "The company will pay the employees on Friday.", "Open WhatsApp and send a message to Peter.",
]


def main():
    voice = Path(sys.argv[1])
    tts = sherpa_onnx.OfflineTts(sherpa_onnx.OfflineTtsConfig(model=sherpa_onnx.OfflineTtsModelConfig(
        vits=sherpa_onnx.OfflineTtsVitsModelConfig(
            model=str(next(voice.glob("*.onnx"))), tokens=str(voice / "tokens.txt"), data_dir=str(voice / "espeak-ng-data")),
        num_threads=2)))
    rng = np.random.default_rng(0)
    speakers = rng.choice(904, 40, replace=False)

    def say(text, speaker, speed=1.0):
        audio = tts.generate(text, sid=int(speaker), speed=float(speed))
        x = np.array(audio.samples)
        n = int(len(x) * RATE / audio.sample_rate)
        return np.interp(np.arange(n) * audio.sample_rate / RATE, np.arange(len(x)), x).astype("float32")

    def noisy(x, snr_db=15):
        power = np.mean(x ** 2) / 10 ** (snr_db / 10)
        return (x + rng.normal(0, np.sqrt(power), len(x))).astype("float32")

    near = [(t, say(t, s)) for t in LOOKALIKES for s in speakers[:20]]
    ordinary = [(t, say(t, s)) for t in ORDINARY for s in speakers]
    print(f"{'phrase':16}{'clean':>7}{'noisy':>7}{'lookalikes':>13}{'ordinary':>11}")
    for name, spoken, blanks in PHRASES:
        spotter = sherpa_onnx.KeywordSpotter(
            tokens=str(MODEL / "tokens.txt"), encoder=str(MODEL / "encoder.onnx"),
            decoder=str(MODEL / "decoder.onnx"), joiner=str(MODEL / "joiner.onnx"),
            num_threads=2, max_active_paths=8, num_trailing_blanks=blanks, keywords_file=str(ROOT / f"{name}.txt"),
            keywords_score=SCORE, keywords_threshold=THRESHOLD)

        def hears(x):
            stream = spotter.create_stream()
            stream.accept_waveform(RATE, np.concatenate([np.zeros(8000, "float32"), x, np.zeros(12800, "float32")]))
            while spotter.is_ready(stream):
                spotter.decode_stream(stream)
                if spotter.get_result(stream):
                    return True
            return False

        clips = [say(spoken + end, s, rng.uniform(0.88, 1.12))
                 for s in speakers for end in (".", ", restart my phone.", ", open WhatsApp.")]
        clean = np.mean([hears(x) for x in clips])
        rough = np.mean([hears(noisy(x)) for x in clips])
        false = Counter(t for t, x in near if hears(x))
        wrong = sum(hears(x) for _, x in ordinary)
        print(f"{name:16}{clean:7.0%}{rough:7.0%}{sum(false.values()):7}/{len(near)}{wrong:7}/{len(ordinary)}  {dict(false)}", flush=True)


if __name__ == "__main__":
    main()
