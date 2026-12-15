# JX Companion: historical range and Android floating strip

This branch contains the local-only Android overlay app and the Cloudflare Workers web companion.

## Honest model description
JetX crash outcomes are designed to be unpredictable. Past outcomes do not expose the next random result. This project does not claim to predict the next crash point or beat human judgement. The app displays a next-round estimated interval using the 10th–90th percentile of the latest 200 user-recorded outcomes. It is phrased as a possible range for the next flight, not a guaranteed prediction. The chronological 70/30 holdout is a retrospective calibration check, not proof of future accuracy or a betting edge.

## Android floating strip
The Android app displays a single-line next-flight estimated range over Chrome or another app using Android's Display over other apps permission and a foreground service. It stores rounds locally. Enter comma-separated values or import a JSON backup from the web companion. It does not read the game screen, use OCR, inspect hidden RNG, or place bets.

1. Build the debug APK from the GitHub Actions workflow named Android APK.
2. Install the APK on Android.
3. Import a web companion JSON backup or enter at least 30 observed multipliers.
4. Grant Display over other apps permission and start the floating strip.
5. Open the game. The strip remains visible until stopped.

Minimum Android API: 23. Tested build target: API 35, target behavior API 32.

## Cloudflare web companion
The Worker serves the mobile web app and local offline history. Its mini strip floats only inside its own browser page. Cross-app floating is provided by the native Android app, not by a browser page. The web app keeps the existing jxcompanion-v3 localStorage key so data on the same origin is preserved. Export a JSON backup before clearing browser storage.

## Build
The workflow installs JDK 17 and Gradle 8.9, then runs gradle -p android assembleDebug. No API key, paid service, remote database, or third-party runtime library is required.
