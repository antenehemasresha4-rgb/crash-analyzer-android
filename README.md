# JX Live Reader — on-device screen OCR and audio monitor

## Live mode
This Android app can ask the user for:
- Android MediaProjection permission to capture the currently shared screen.
- RECORD_AUDIO runtime permission, required by Android playback-audio capture.
- Display over other apps permission for the draggable one-line overlay.

After Android's capture confirmation, open Chrome and display KonjoBet JetX. The app processes captured frames locally with bundled Google ML Kit Latin OCR and looks for visible multiplier strings. It automatically stores a detected round value when the visible multiplier disappears or resets. It does not ask the user to type results.

The single-line overlay shows the visible multiplier, the empirical range calculated from the last 200 automatically observed rounds, and the audio-capture status. At least 30 completed rounds are required before the range appears.

## Audio limitations
The audio monitor uses Android AudioPlaybackCaptureConfiguration for GAME, MEDIA and UNKNOWN usages. Android only exposes another app's playback when its player usage and capture policy allow it; Chrome or the game may block capture or the stream may be silent. In that case screen OCR continues and the overlay reports audio as unavailable or silent. Audio transients are supporting cues only; they are not an independent crash detector.

## Honest model limits
A range derived from past outcomes is not a verified forecast of the next result. JetX's hidden random generator is not accessible through this app. The tool does not place bets, alter the game, bypass licensing or location restrictions, or claim a betting advantage.

## Privacy
Screen frames and sampled playback audio are processed on-device and are not uploaded to a server. The session runs only after the user approves Android's capture prompt and can be stopped from the floating strip's close control or the app.

## Build
GitHub Actions workflow: `.github/workflows/android.yml`
- JDK 17
- Gradle 8.9
- Android compile SDK 35, min SDK 23, target SDK 32
- Bundled ML Kit Text Recognition `com.google.mlkit:text-recognition:16.0.1`

The bundled Latin OCR model works offline after installation. Android OS playback-audio capture is available from Android 10 (API 29) and depends on source-app capture policy.
