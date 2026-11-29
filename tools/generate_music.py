#!/usr/bin/env python3
"""Generate Lumines' original 16-bar, 108 BPM electronic loop (stdlib only)."""

from array import array
import math
from pathlib import Path
import random
import wave


RATE = 22_050
BPM = 108
BEATS_PER_BAR = 4
BARS = 16
BEAT = 60.0 / BPM
BAR = BEATS_PER_BAR * BEAT
SECONDS = BARS * BAR
FRAMES = round(SECONDS * RATE)
OUTPUT = Path(__file__).resolve().parents[1] / "app/src/main/res/raw/lumines_music.wav"

left = array("f", [0.0]) * FRAMES
right = array("f", [0.0]) * FRAMES
rng = random.Random(821)


def pan_gains(pan: float) -> tuple[float, float]:
    angle = (max(-1.0, min(1.0, pan)) + 1.0) * math.pi / 4.0
    return math.cos(angle), math.sin(angle)


def mix_voice(start: float, duration: float, gain: float, pan: float, sample_fn) -> None:
    begin = max(0, round(start * RATE))
    count = min(round(duration * RATE), FRAMES - begin)
    if count <= 0:
        return
    left_gain, right_gain = pan_gains(pan)
    for offset in range(count):
        sample = sample_fn(offset / RATE) * gain
        index = begin + offset
        left[index] += sample * left_gain
        right[index] += sample * right_gain


def hz(midi: int) -> float:
    return 440.0 * (2.0 ** ((midi - 69) / 12.0))


def add_pad(note: int, start: float, duration: float, pan: float) -> None:
    frequency = hz(note)
    omega = math.tau * frequency

    def voice(t: float) -> float:
        attack = min(1.0, t / 0.18)
        release = min(1.0, max(0.0, (duration - t) / 0.22))
        wobble = 0.92 + 0.08 * math.sin(math.tau * 0.42 * t)
        body = (
            0.58 * math.sin(omega * t)
            + 0.21 * math.sin(omega * 2.0 * t)
            + 0.10 * math.sin(omega * 3.0 * t)
            + 0.10 * math.sin(omega * 1.003 * t)
        )
        return body * attack * release * wobble

    mix_voice(start, duration, 0.050, pan, voice)


def add_pluck(note: int, start: float, pan: float) -> None:
    frequency = hz(note)
    omega = math.tau * frequency

    def voice(t: float) -> float:
        envelope = (1.0 - math.exp(-t * 180.0)) * math.exp(-t * 8.2)
        tone = math.sin(omega * t) + 0.28 * math.sin(omega * 2.0 * t) + 0.08 * math.sin(omega * 3.0 * t)
        return envelope * tone

    mix_voice(start, 0.235, 0.145, pan, voice)


def add_bass(note: int, start: float) -> None:
    frequency = hz(note)
    omega = math.tau * frequency

    def voice(t: float) -> float:
        envelope = (1.0 - math.exp(-t * 100.0)) * math.exp(-t * 4.1)
        tone = math.sin(omega * t) + 0.25 * math.sin(omega * 2.0 * t) + 0.06 * math.sin(omega * 3.0 * t)
        return envelope * tone

    mix_voice(start, 0.42, 0.20, 0.0, voice)


def add_kick(start: float, accent: float) -> None:
    def voice(t: float) -> float:
        phase = math.tau * (43.0 * t + 39.0 * (1.0 - math.exp(-18.0 * t)) / 18.0)
        body = math.sin(phase) * math.exp(-t * 16.0)
        click = (rng.random() * 2.0 - 1.0) * math.exp(-t * 95.0)
        return (body * 0.90 + click * 0.10) * accent

    mix_voice(start, 0.19, 0.42, 0.0, voice)


def add_snare(start: float, accent: float) -> None:
    def voice(t: float) -> float:
        noise = rng.random() * 2.0 - 1.0
        snap = math.sin(math.tau * 185.0 * t) * 0.24
        return (noise * 0.76 + snap) * math.exp(-t * 24.0) * accent

    mix_voice(start, 0.19, 0.20, 0.0, voice)


def add_hat(start: float, accent: float) -> None:
    previous = [0.0]

    def voice(t: float) -> float:
        noise = rng.random() * 2.0 - 1.0
        high_pass = noise - previous[0]
        previous[0] = noise
        return high_pass * math.exp(-t * 78.0) * accent

    mix_voice(start, 0.075, 0.078, rng.choice((-0.72, 0.72)), voice)


# D minor / Bb / F / C: warm electronic harmony, with an eight-step pluck motif per bar.
chords = (
    (38, (50, 57, 60, 64)),  # Dm9
    (34, (50, 53, 57, 62)),  # Bbmaj7
    (41, (53, 57, 60, 64)),  # Fmaj9
    (36, (48, 55, 60, 62)),  # Cadd9
)
arp_notes = (
    (62, 65, 69, 72, 76, 72, 69, 65),
    (62, 65, 70, 74, 77, 74, 70, 65),
    (65, 69, 72, 76, 79, 76, 72, 69),
    (60, 64, 67, 74, 76, 74, 67, 64),
)

for bar_index in range(BARS):
    bar_start = bar_index * BAR
    chord_index = bar_index % len(chords)
    bass_root, chord = chords[chord_index]

    for voice_index, note in enumerate(chord):
        add_pad(note, bar_start, BAR + 0.04, (-0.50, 0.32, -0.18, 0.52)[voice_index])

    # A consistent kick and backbeat keep the sweep readable; hats add motion without crowding.
    for beat_index in range(BEATS_PER_BAR):
        accent = 1.0 if beat_index == 0 else (0.82 if beat_index == 2 else 0.68)
        add_kick(bar_start + beat_index * BEAT, accent)
    add_snare(bar_start + BEAT, 0.88)
    add_snare(bar_start + 3 * BEAT, 0.96)

    for eighth in range(8):
        step_start = bar_start + eighth * BEAT / 2.0
        add_hat(step_start, 0.38 if eighth % 2 == 0 else 0.75)
        note = arp_notes[chord_index][eighth]
        add_pluck(note, step_start, (-0.42, 0.18, 0.46, -0.16)[eighth % 4])

    for beat_index, note_offset in ((0.0, 0), (1.5, 12), (2.0, 0), (3.5, 7)):
        add_bass(bass_root + note_offset, bar_start + beat_index * BEAT)

# Quiet, beat-spaced stereo echoes add atmosphere without a costly reverb effect at runtime.
dry_left = left
dry_right = right
delay = round(RATE * BEAT / 4.0)
late_delay = delay * 2
for index in range(FRAMES):
    if index >= delay:
        left[index] += dry_right[index - delay] * 0.105
        right[index] += dry_left[index - delay] * 0.105
    if index >= late_delay:
        left[index] += dry_left[index - late_delay] * 0.045
        right[index] += dry_right[index - late_delay] * 0.045

peak = max(max(abs(sample) for sample in left), max(abs(sample) for sample in right))
normalizer = 0.82 / max(peak, 1e-6)
pcm = array("h")
fade_frames = round(RATE * 0.018)
fade_in_frames = round(RATE * 0.004)
for index, (left_sample, right_sample) in enumerate(zip(left, right)):
    fade = min(1.0, (FRAMES - 1 - index) / max(fade_frames, 1))
    fade *= min(1.0, index / max(fade_in_frames, 1))
    l = math.tanh(left_sample * normalizer) * 0.88 * fade
    r = math.tanh(right_sample * normalizer) * 0.88 * fade
    pcm.append(round(max(-1.0, min(1.0, l)) * 32767))
    pcm.append(round(max(-1.0, min(1.0, r)) * 32767))

if pcm.itemsize != 2:
    raise RuntimeError("The host's signed-short array is not 16-bit")
if pcm[:2] != array("h", [0, 0]):
    raise RuntimeError("The generated loop must start at zero amplitude")

OUTPUT.parent.mkdir(parents=True, exist_ok=True)
with wave.open(str(OUTPUT), "wb") as out:
    out.setnchannels(2)
    out.setsampwidth(2)
    out.setframerate(RATE)
    out.writeframes(pcm.tobytes())

print(f"Wrote {OUTPUT} | {BARS} bars | {BPM} BPM | {SECONDS:.3f}s | {OUTPUT.stat().st_size / 1_000_000:.2f} MB")
