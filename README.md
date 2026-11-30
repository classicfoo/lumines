# Lumines

A small, native Kotlin puzzle game for Android, inspired by the reference project. It keeps the falling 2×2 color blocks, matching squares, and left-to-right scan line in a focused landscape-only game. It has no accounts, network access, or keyboard controls. Background music and original short sound effects can be toggled and tuned independently in Settings.

## Play

- Tap **Play** on the title screen to begin. Settings includes a separate touch-controls tutorial.
- Drag left or right anywhere in the play area to move the falling block.
- Tap the left or right half of the screen to turn that way, swipe up to turn clockwise, or swipe down to hard drop.
- Tap with two fingers to swap the block's colors.
- Tap the gear to open Settings, or the pause icon to pause or resume.
- In Settings, turn effects on or off, set their volume, and reduce motion.
- Restarting from the pause menu asks for confirmation.

Build same-color 2×2 squares in the 16×10 field. Marked squares now have a bright gold frame and target marker, so it's easier to tell which blocks the scan will clear. A square clears when the scan line crosses it. Matches made behind the line wait for its next pass. Clear four 2×2 matches to reach the next level; the target rises gradually to eight matches. The scan tempo and block fall rate trend upward with small random variation, within bounds of 105–140 BPM and 420–790 ms per fall. Clear four or more 2×2 matches in one sweep to start a combo streak; do it again on the next sweep to extend it. Your best score is saved on the device.

Making squares just behind the scan gives you time to add matches before it reaches them. Checkerboard stacks are harder to clear, so look for matching pairs when placing blocks.

## Build

Open this project in Android Studio or run `./gradlew assembleDebug`. The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Sound assets can be regenerated with `python3 tools/generate_sfx.py`.

The app uses package `com.classicfoo.lumines`. Public debug APK releases are installable and trackable by Obtainium.
