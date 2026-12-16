# JX Live Reader — v1.5.5

## v1.5.5 platform modernization
- Android Gradle Plugin 9.4.1 and Kotlin 2.5.0, built with Gradle 9.8.1 on JDK 17.
- Compile and target SDK 36 (Android 16), with Android 15+ system-bar inset handling and a custom launcher icon.
- Minimum Android version remains API 23; the existing application ID is unchanged so package identity is preserved.
- No Internet permission is requested. Remote access cannot expose the game's hidden RNG; OCR and history remain local by design.

## Live mode
This Android app asks for Android MediaProjection screen-capture consent and Display over other apps permission for the floating overlay. Android may label the system consent dialog recording or casting; the app reads frames in memory and does not save a video. It does not request microphone or audio-recording permission.

After Android's capture confirmation, open Chrome and display KonjoBet JetX. The app processes captured frames locally with bundled Google ML Kit Latin OCR and looks for visible multiplier strings. It stores a detected round value when the visible multiplier disappears or resets. It does not ask the user to type results.

## v1.5.5 calibrated historical interval
The compact floating panel is capped at 320 dp wide and displays an interval as "ከ X እስከ Y". The range uses a finite-sample conformal order-statistic correction over up to the latest 200 OCR-recorded rounds. At least 40 valid rounds are required. The default nominal coverage is 80%; the finite-sample correction uses order statistics rather than interpolated percentiles.

A chronological walk-forward backtest evaluates each observed round using only earlier rounds. The panel shows observed historical coverage and the number of test rounds. This is a calibration diagnostic, not a guarantee that the next outcome will fall in the interval. The panel is a historical statistical summary, not a verified next-round forecast. The coverage interpretation relies on exchangeability; a changing process, OCR errors, selection effects, or dependence between observations can invalidate that assumption.

## Honest model limits
The app cannot access or read JetX's hidden random number generator. It cannot reliably know the next multiplier in advance. The interval is a historical statistical summary, not a verified next-round prediction, probability guarantee, or betting signal. The app does not place bets, alter the game, or bypass licensing or location restrictions.

## Privacy
Screen frames are processed on-device in memory and are not uploaded to a server or saved as a video. The session runs only after the user approves Android's capture prompt and can be stopped from the floating panel or the app.

## Build
GitHub Actions workflow: `.github/workflows/android.yml`
- JDK 17
- Gradle 9.8.1
- Android compile SDK 35, min SDK 23, target SDK 32
- Bundled ML Kit Text Recognition `com.google.mlkit:text-recognition:16.0.1`

The bundled Latin OCR model works offline after installation. No microphone or audio-recording permission is requested. Screen reading continues only while the user-approved MediaProjection session remains active.


## v1.5.5 latency improvements
- MediaProjection mirror output is downscaled to 75% width and height before OCR, reducing frame pixel processing by about 44% while preserving the central multiplier crop.
- OCR sampling may begin every 180 ms when the previous frame has completed; busy frames are discarded rather than queued.
- A flight is finalized after 1.35 seconds without a fresh multiplier read (with at least two samples), reducing the old 2.85-second round transition delay. This trades some tolerance for dropped OCR frames for faster round updates.
- No network or microphone permission is added. Screen frames remain on-device and in memory. Android's MediaProjection consent may still say recording/casting; the app cannot rename that OS dialog and does not save video.
