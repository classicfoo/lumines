# Audio assets

The background track, `D Minor Focus`, was supplied by the project owner. Its Opus-in-MP4 source is bundled as AAC-LC MP4 for Android playback. It loops during the title and active game, starting at 1× speed for 108 BPM and speeding up proportionally with gameplay BPM. It uses the independent music toggle and volume control in Settings.

The eight short effects in `app/src/main/res/raw/` are original procedural tones generated for this project with the Python standard library. They are mono 22.05 kHz PCM WAV files and can be recreated with `python3 tools/generate_sfx.py`.

The in-game Sound Effects toggle controls all effects. The volume slider stores a linear value and applies a squared gain curve so useful volume changes remain audible across the slider.
