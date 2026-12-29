#!/usr/bin/env python3
"""
Synthesize offline PCM WAV audio cues for FormoTouch:
  1. app/src/main/res/raw/beep_radar.wav  - Clean short radar proximity beep (~90 ms, 880 Hz)
  2. app/src/main/res/raw/ding_lock.wav   - Crisp harmonic lock confirmation chime (~480 ms, C6 + G6)
"""
import math
import os
import struct
import wave

SAMPLE_RATE = 44100


def write_wav(path: str, samples: list[float]) -> None:
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with wave.open(path, "w") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)  # 16-bit PCM
        wf.setframerate(SAMPLE_RATE)
        frames = bytearray()
        for s in samples:
            clamped = max(-1.0, min(1.0, s))
            frames.extend(struct.pack("<h", int(clamped * 32767)))
        wf.writeframes(bytes(frames))


def generate_beep_radar() -> list[float]:
    duration = 0.085  # 85 ms crisp radar pulse
    n = int(SAMPLE_RATE * duration)
    freq = 880.0  # A5, modulated by SoundPool playbackRate (0.85x..1.45x)
    samples = []
    for i in range(n):
        t = i / SAMPLE_RATE
        # Smooth 6 ms attack & 18 ms release to prevent speaker clicks
        attack = min(1.0, t / 0.006)
        release = min(1.0, max(0.0, (duration - t) / 0.018))
        env = attack * release
        # Fundamental + subtle 2nd harmonic for clear phone speaker audibility
        val = (0.82 * math.sin(2.0 * math.pi * freq * t)
               + 0.18 * math.sin(2.0 * math.pi * (freq * 2.0) * t))
        samples.append(0.85 * env * val)
    return samples


def generate_ding_lock() -> list[float]:
    duration = 0.48  # 480 ms crisp resonant bell chime ("叮！")
    n = int(SAMPLE_RATE * duration)
    f1 = 1046.50  # C6
    f2 = 1567.98  # G6
    f3 = 2093.00  # C7
    samples = []
    for i in range(n):
        t = i / SAMPLE_RATE
        attack = min(1.0, t / 0.004)
        decay1 = math.exp(-5.5 * t)
        decay2 = math.exp(-7.5 * t)
        decay3 = math.exp(-10.0 * t)
        val = (0.58 * decay1 * math.sin(2.0 * math.pi * f1 * t)
               + 0.28 * decay2 * math.sin(2.0 * math.pi * f2 * t)
               + 0.14 * decay3 * math.sin(2.0 * math.pi * f3 * t))
        samples.append(0.92 * attack * val)
    return samples


def main() -> None:
    root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    raw_dir = os.path.join(root, "app", "src", "main", "res", "raw")
    beep_path = os.path.join(raw_dir, "beep_radar.wav")
    ding_path = os.path.join(raw_dir, "ding_lock.wav")

    write_wav(beep_path, generate_beep_radar())
    write_wav(ding_path, generate_ding_lock())
    print(f"Generated: {beep_path}")
    print(f"Generated: {ding_path}")


if __name__ == "__main__":
    main()
