#!/usr/bin/env python3
"""Generate the game's short original PCM sound effects using only Python's standard library."""

from __future__ import annotations

import math
import random
import struct
import wave
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
OUTPUT = ROOT / "app/src/main/res/raw"
SAMPLE_RATE = 22_050
random.seed(42)


def envelope(t: float, duration: float, attack: float = 0.004, curve: float = 1.6) -> float:
    fade_in = min(1.0, t / attack)
    fade_out = max(0.0, 1.0 - t / duration) ** curve
    return fade_in * fade_out


def gliding_tone(t: float, duration: float, start: float, end: float, harmonic: float = 0.12) -> float:
    phase = 2.0 * math.pi * (start * t + (end - start) * t * t / (2.0 * duration))
    return math.sin(phase) + harmonic * math.sin(phase * 2.01 + 0.3)


def save(name: str, duration: float, sample) -> None:
    frames = []
    peak = 0.0
    for i in range(round(SAMPLE_RATE * duration)):
        t = i / SAMPLE_RATE
        value = sample(t, duration)
        frames.append(value)
        peak = max(peak, abs(value))
    gain = 0.68 / max(peak, 1e-6)
    output_path = OUTPUT / f"{name}.wav"
    with wave.open(str(output_path), "wb") as wav:
        wav.setnchannels(1)
        wav.setsampwidth(2)
        wav.setframerate(SAMPLE_RATE)
        wav.writeframes(b"".join(struct.pack("<h", int(max(-0.98, min(0.98, value * gain)) * 32767)) for value in frames))


def make_sounds() -> None:
    OUTPUT.mkdir(parents=True, exist_ok=True)

    save("sfx_ui", 0.075, lambda t, d: envelope(t, d, 0.003, 2.0) * gliding_tone(t, d, 560, 860, 0.2))
    save("sfx_move", 0.052, lambda t, d: envelope(t, d, 0.002, 3.0) * math.sin(2 * math.pi * 430 * t))
    save("sfx_turn", 0.105, lambda t, d: envelope(t, d, 0.004, 1.8) * gliding_tone(t, d, 440, 760, 0.14))

    def swap(t: float, d: float) -> float:
        env = envelope(t, d, 0.004, 1.7)
        return env * (0.58 * math.sin(2 * math.pi * 560 * t) + 0.42 * math.sin(2 * math.pi * 840 * t))

    save("sfx_swap", 0.13, swap)

    def land(t: float, d: float) -> float:
        env = envelope(t, d, 0.001, 3.2)
        click = (random.random() * 2.0 - 1.0) * math.exp(-t * 95.0) * 0.34
        body = math.sin(2 * math.pi * (145 - 38 * t / d) * t) * math.exp(-t * 18.0)
        return env * body + click

    save("sfx_land", 0.12, land)
    save("sfx_clear", 0.22, lambda t, d: envelope(t, d, 0.004, 1.5) * gliding_tone(t, d, 620, 1_240, 0.25))

    def combo(t: float, d: float) -> float:
        env = envelope(t, d, 0.006, 1.2)
        notes = ((610, 0.0), (770, 0.085), (980, 0.17))
        value = 0.0
        for frequency, onset in notes:
            local = t - onset
            if local >= 0:
                value += math.sin(2 * math.pi * frequency * local) * math.exp(-local * 8.5)
        return value * env

    save("sfx_combo", 0.34, combo)
    save("sfx_game_over", 0.34, lambda t, d: envelope(t, d, 0.006, 1.3) * gliding_tone(t, d, 650, 260, 0.18))


if __name__ == "__main__":
    make_sounds()
