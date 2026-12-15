# JX Live Reader — v1.3.0

## Live mode
This Android app can ask the user for:
- Android MediaProjection permission to capture the currently shared screen.
- RECORD_AUDIO runtime permission, required by Android playback-audio capture.
- Display over other apps permission for the draggable one-line overlay.

After Android's capture confirmation, open Chrome and display KonjoBet JetX. The app processes captured frames locally with bundled Google ML Kit Latin OCR and looks for visible multiplier strings. It automatically stores a detected round value when the visible multiplier disappears or resets. It does not ask the user to type results.

The wide floating panel shows the empirical 10th–90th percentile range calculated from the last 200 automatically observed rounds, plus the count of saved rounds. At least 30 completed rounds are required before the range appears. The panel is a historical statistical summary, not a forecast or betting signal.

Version 1.2.0 narrows OCR to the central JetX flight area to reduce false matches from the recent-history chips and the floating panel. OCR checks frames at up to 4 times per second when processing is fast enough; actual latency depends on the phone and ML Kit processing time.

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


## v1.3.0 validation and accuracy changes
- Narrows portrait OCR to the central JetX flight-number region so recent-history chips and betting controls are outside the OCR crop.
- Removes audio transients as evidence for completing/saving a round. Audio is diagnostic only; a round is saved only from screen-visible progress/reset or an explicit crash label.
- Adds unit tests for multiplier parsing and OCR-region filtering. CI runs unit tests before assembling the debug APK.
- The displayed interval remains a historical 10th–90th percentile summary, not a validated next-round prediction. JetX's hidden RNG is not observable from screen OCR.


## Install compatibility
v1.3.0 uses a new application ID (`com.antenehe.jetxcompanion.v130`) so it can be installed alongside older debug builds signed by different temporary CI debug keys. This avoids requiring removal of the older app and preserves its locally stored history. The v1.3.0 installation starts with a fresh local history.
