# Audio assets

The eight short effects in `app/src/main/res/raw/` are original procedural tones generated for this project with the Python standard library. They are mono 22.05 kHz PCM WAV files and can be recreated with `python3 tools/generate_sfx.py`. There is no music or third-party audio in the game.

The in-game Sound Effects toggle controls all effects. The volume slider stores a linear value and applies a squared gain curve so useful volume changes remain audible across the slider.
