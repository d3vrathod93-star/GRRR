# DSRxGuerilla v2.0 — Android Companion App for Tripper Dash

Kotlin + Jetpack Compose (Material 3) Android app for the **Guerrilla 450 & Tripper Dash**, now featuring **Full-Screen Google Maps** and **Automatic Tripper Wi-Fi Direct Pairing**.

## Setup Google Maps API Key
Before building the APK, add your Google Maps Android SDK API key:
- **GitHub Actions:** Go to your repo **Settings → Secrets and variables → Actions → New repository secret**, name it `MAPS_API_KEY`, and paste your Google Maps API key.
- **Android Studio (Local):** Replace `YOUR_GOOGLE_MAPS_API_KEY` in `app/build.gradle.kts` with your key.

## Build the APK
1. Upload the `DSRxGuerilla` folder contents to GitHub.
2. Go to **Actions → Build DSRxGuerilla v2.0 APK → Run workflow**.
3. Download `DSRxGuerilla-v2.0-APK` from Artifacts and install on your Android phone.
