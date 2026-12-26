# Aside Launcher

A minimal, text-only Android launcher with an AI assistant button and built-in quick notes
(typed, dictated, or recorded voice). Inspired by the ideas in
[Olauncher](https://github.com/tanujnotes/olauncher), written from scratch.

- **Zero dependencies**: framework-only Kotlin, release APK is about 75 KB.
- **Fast**: the app list is loaded once off the main thread and cached in memory. It refreshes
  only when a package or profile changes. No icons are loaded and the drawer does no work when it opens.

## Gestures (home screen)

| Gesture | Action |
|---|---|
| Swipe up | App drawer (search-first, keyboard opens) |
| **Swipe right** | **Notes** |
| Swipe left | App you choose in settings |
| Swipe down | Notification shade |
| Long-press empty space | Settings |
| Long-press a home app | Change / remove / app info |
| **Tap AI button** | **Opens your assistant** (Gemini, ChatGPT, Claude, Perplexity, Copilot, device assistant, or any app) |
| Long-press AI button | Choose assistant |
| Tap clock / date | Alarms / calendar |

## Notes

- Opens with the cursor already in the box. Type and swipe away, and it's saved automatically.
- 🎤 **Speak to type**: live speech-to-text into the note.
- 🔴 **Voice note**: records audio (AAC, ~0.5 MB/min). Any typed text becomes its caption. Play it back from the list.
- Tap a note to edit (with dictation); long-press to delete.
- Stored locally in SQLite. Recordings are in the app's private storage.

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
  data/   AppRepository (app cache via LauncherApps), Prefs, NotesDb (SQLite)
  ui/     HomeActivity, AppDrawerActivity, NotesActivity, NoteEditorActivity, SettingsActivity
  util/   AiAssistants, DictationController, VoiceRecorder/AudioPlayer, gestures & insets
```
