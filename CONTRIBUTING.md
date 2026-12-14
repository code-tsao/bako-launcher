# Contributing to Bako Launcher

Describe the TV or emulator, Android version, language and remote keys needed to reproduce a problem. Include the expected result and what happened instead. Crop personal information out of screenshots and logs.

## Local checks

Follow the [build instructions](README.md#build-from-source) and run the same checks as CI.

```sh
./gradlew testDebugUnitTest lintDebug assembleDebug
```

The Java sources live in `app/src/main/java/dev/bako/launcher`. Start with `Nav` for directional behavior, `FocusPalette` for highlight colors and `WallpaperPolicy` for image sizing and contrast. Each has JVM tests under `app/src/test`. Keep decoding and disk access off the UI thread.

Debug builds use `dev.bako.launcher.debug`. To remove one, switch back to the stock launcher and run `adb uninstall dev.bako.launcher.debug`. This deletes the debug app’s data.

For a release build, run `./gradlew assembleRelease`. The APK at `app/build/outputs/apk/release/app-release-unsigned.apk` uses `dev.bako.launcher`. Sign it before installing or distributing it.

## Remote checklist

Try your change on an Android TV emulator or a spare device before changing the default Home app.

- Navigate both rows, All apps and Settings using only arrows, OK and Back. Check where focus returns when a menu closes.
- Hold OK and move a shortcut across rows. Back should restore the original order. Repeat with OK to drop, then reopen Bako and check the saved order.
- Check new labels in English and Simplified Chinese. Verify the focused tile is recognizable with motion off.
- For background changes, test light and dark images, portrait crops, picker cancellation and a missing picker. Confirm that removing a photo leaves its original intact.

## Pull requests

Keep each change focused. Explain the user-visible effect, the checks you ran and any device-specific limitations. Use original or redistributable artwork and document its license. Leave signing material, APKs, local SDK settings and personal media out of Git.

Contributions are accepted under the [Apache License 2.0](LICENSE).
