# Lumines

A small, native Kotlin puzzle game for Android, inspired by the reference project. It keeps the falling 2×2 color blocks, matching squares, and left-to-right scan line in a focused landscape-only game. It has no music, sound effects, accounts, network access, or keyboard controls.

## Play

- Drag left or right anywhere in the play area to move the falling block.
- Tap the left or right half of the screen to turn the block that way, or swipe up to turn it clockwise.
- Swipe down to drop it immediately.
- Tap with two fingers to swap the block's colors.
- Tap the pause icon at the top right to pause.

Build same-color 2×2 squares in the 16×10 field. A square clears when the scan line crosses it. Matches made behind the line wait for its next pass. The tempo rises every three sweeps. Clear four or more 2×2 matches in one sweep to start a combo streak; do it again on the next sweep to extend it. Your best score is saved on the device.

Making squares just behind the scan gives you time to add matches before it reaches them. Checkerboard stacks are harder to clear, so look for matching pairs when placing blocks.

## Build

Open this project in Android Studio or run `./gradlew assembleDebug`. The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

The app uses package `com.classicfoo.lumines`. Public debug APK releases are installable and trackable by Obtainium.
