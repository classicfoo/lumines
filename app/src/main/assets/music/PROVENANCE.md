# Music asset provenance

`res/raw/lumines_music.wav` is an original electronic loop generated for this game by
[`tools/generate_music.py`](../../../../../tools/generate_music.py). It is a 16-bar, 108 BPM
composition made from synthesized waveforms; it contains no third-party recordings, samples,
sample libraries, or generative music output. It is provided as a royalty-free integrated game
asset, with no separate music fee or attribution requirement.

The game uses Android `PlaybackParams` to follow its level BPM progression from 108 to 156 BPM
while preserving the loop's pitch. Music and sound effects have independent on/off and volume
controls. The generated loop is 22.05 kHz stereo PCM and is bundled locally, so playback needs no
network connection.
