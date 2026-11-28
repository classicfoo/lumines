# Lumines

A small, native Kotlin puzzle game for Android, inspired by the reference project. It keeps the falling 2×2 color blocks, matching squares, and left-to-right scan line in a focused landscape-only game. It has no music, sound effects, accounts, network access, or keyboard controls.

## Play

- Swipe left or right to move the falling block.
- Swipe up or tap to rotate it.
- Swipe down to drop it immediately.
- Hold a touch on the board to soft drop.
- Tap with two fingers to swap the block's colors.
- Tap the pause icon at the top right to pause.

Build same-color 2×2 squares in the 16×10 field. A square clears when the scan line crosses it. Matches made behind the line wait for its next pass. The tempo rises every three sweeps, and larger clears earn a combo bonus. Your best score is saved on the device.

## Build

Open this project in Android Studio or run `./gradlew assembleDebug`. The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

The app uses package `com.classicfoo.lumines`. Public debug APK releases are installable and trackable by Obtainium.
