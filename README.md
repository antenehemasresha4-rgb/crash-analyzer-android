# JX Live Reader — v1.5.1

## Live mode
This Android app asks the user for Android MediaProjection permission to capture the currently shared screen, RECORD_AUDIO permission for Android playback-audio capture, and Display over other apps permission for the draggable floating overlay.

After Android's capture confirmation, open Chrome and display KonjoBet JetX. The app processes captured frames locally with bundled Google ML Kit Latin OCR and looks for visible multiplier strings. It stores a detected round value when the visible multiplier disappears or resets. It does not ask the user to type results.

## v1.5.1 calibrated historical interval
The compact floating panel is capped at 320 dp wide and displays an interval as "ከ X እስከ Y". The range uses a finite-sample conformal order-statistic correction over up to the latest 200 OCR-recorded rounds. At least 40 valid rounds are required. The default nominal coverage is 80%; the finite-sample correction uses order statistics rather than interpolated percentiles.

A chronological walk-forward backtest evaluates each observed round using only earlier rounds. The panel shows observed historical coverage and the number of test rounds. This is a calibration diagnostic, not a guarantee that the next outcome will fall in the interval. The panel is a historical statistical summary, not a verified next-round forecast. The coverage interpretation relies on exchangeability; a changing process, OCR errors, selection effects, or dependence between observations can invalidate that assumption.

## Audio limitations
The audio monitor uses Android AudioPlaybackCaptureConfiguration for GAME, MEDIA and UNKNOWN usages. Android only exposes another app's playback when its player usage and capture policy allow it; Chrome or the game may block capture or the stream may be silent. Audio transients are supporting diagnostics only; they do not independently confirm a completed round.

## Honest model limits
The app cannot access or read JetX's hidden random number generator. It cannot reliably know the next multiplier in advance. The interval is a historical statistical summary, not a verified next-round prediction, probability guarantee, or betting signal. The app does not place bets, alter the game, or bypass licensing or location restrictions.

## Privacy
Screen frames and sampled playback audio are processed on-device and are not uploaded to a server. The session runs only after the user approves Android's capture prompt and can be stopped from the floating panel or the app.

## Build
GitHub Actions workflow: `.github/workflows/android.yml`
- JDK 17
- Gradle 8.9
- Android compile SDK 35, min SDK 23, target SDK 32
- Bundled ML Kit Text Recognition `com.google.mlkit:text-recognition:16.0.1`

The bundled Latin OCR model works offline after installation. Android OS playback-audio capture is available from Android 10 (API 29) and depends on source-app capture policy.
