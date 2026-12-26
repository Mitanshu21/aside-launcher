# Aside Launcher

A calm, minimal Android launcher built around one idea: **anything on your mind goes either to
your AI assistant or aside into a note**, straight from the home screen.

- **Zero dependencies**: framework-only Kotlin, release APK is about 85 KB.
- **Fast**: the app list is loaded once off the main thread and cached in memory. It refreshes
  only when a package or profile changes, and no icons are loaded.

<p align="center">
  <img src="docs/screenshots/1-home.png" width="200" alt="Home screen with clock, latest note, favourite apps and capture bar">
  <img src="docs/screenshots/2-capture.png" width="200" alt="Capture bar with text, offering Save note or Ask">
  <img src="docs/screenshots/3-notes.png" width="200" alt="Notes panel">
  <img src="docs/screenshots/4-search.png" width="200" alt="App search offering Ask AI, Save as note or Search the web">
</p>

## Home screen

- **Capture bar** (bottom, in thumb reach): *"✦ Ask Claude or jot…"*. Type or speak, then
  - **Ask**: your text is sent straight into your assistant (Gemini, ChatGPT, Claude,
    Perplexity, Copilot, device assistant, or any app). With an empty box it just opens the assistant.
  - **Save note**: keeps it as a note.
- **Aside**: your latest note, always visible. Tap it to open Notes.
- **Time left today**: a thin progress line under the clock.
- Up to 8 favourite apps, aligned left, center or right.

## Gestures

| Gesture | Action |
|---|---|
| Swipe up | App drawer |
| Swipe right | Notes |
| Swipe left | App you choose in settings |
| Swipe down | Notification shade |
| Long-press empty space | Settings |
| Long-press a home app | Change / remove / app info |
| Long-press capture bar | Choose assistant |
| Tap clock / date | Alarms / calendar |

## App drawer

- **Frequent**: your most-opened apps on top (counted on-device only).
- A–Z sections, search by name, word start or initials (`ym` → YouTube Music).
- Auto-opens when only one app matches.
- Type something that isn't an app to get **Ask AI**, **Save as note** or **Search the web**.
- Long-press an app to see app info, hide it, or uninstall it.

## Notes

- Opens with the cursor ready. Type and swipe away, and it's saved automatically.
- 🎤 **Speak to type**: live speech-to-text.
- 🔴 **Voice note**: records audio (AAC, ~0.5 MB/min). Any typed text becomes its caption.
- Tap a note to edit it; long-press to delete. Everything stays on the device (SQLite).
- **Export / Import** (Settings → Notes): saves all notes and recordings as one `.zip` wherever
  you choose (Downloads, Google Drive…). Uninstalling deletes app data, so export first.
  Import merges and skips duplicates.

## Build & install

```bash
./gradlew assembleRelease          # app/build/outputs/apk/release/app-release.apk
adb install -r app/build/outputs/apk/release/app-release.apk
```

Then press Home and pick **Aside Launcher**, or use Settings → *Default launcher*.

The release build is signed with the debug key for convenience. Set up your own keystore
in `app/build.gradle.kts` before publishing.

## Code map

```
app/src/main/java/app/aside/
  LauncherApp.kt, BaseActivity.kt   app singletons, swipe/mic/back plumbing
  data/   AppRepository (app cache + usage), Prefs, NotesDb (SQLite)
  ui/     HomeActivity, CaptureActivity, AppDrawerActivity, NotesActivity,
          NoteEditorActivity, SettingsActivity
  util/   AiAssistants (open / ask / web search), DictationController,
          VoiceRecorder/AudioPlayer, gestures & insets
```
