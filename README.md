# RailPulse — Native Android Train Ticket Tracker

**100% Free** native Android app (Kotlin + Jetpack Compose + Material 3) for Indian Railways seat availability tracking, smart nearby-date recommendations, haptic feedback, and daily background notifications.

## Features
- **All-Train Seat Availability**: Search any origin/destination pair for your desired date and see class-wise availability (`SL`, `3E`, `3A`, `2A`, `1A`, `CC`, `EC`, `2S`) sorted with confirmed vacant seats first.
- **Smart Nearby-Date Recommendations**: Automatically checks ±3 days around your desired date and surfaces dates before or after that have vacant seats—tap any recommendation card to jump straight to that date.
- **Haptic Feedback on Crucial Steps**: Tactile `VibrationEffect` pulses when triggering searches, finding vacant seats, hitting waitlists, and saving tracked routes (toggleable in Settings).
- **Daily Vacant-Ticket Notifications**: Uses Android `WorkManager` to check all your tracked routes every day at your chosen time and send an expandable notification listing every available train and nearby-date option.
- **Pluggable 100% Free Data Layer**:
  - **Demo Mode (Default)**: Works offline and unlimited out of the box with realistic Indian Railways schedules and availability.
  - **Live IRCTC Mode**: Plug in your own free-tier RapidAPI `IRCTC1` key in **Settings**.

## How to Build & Install on Your Phone (No Android Studio Needed!)

### Option 1: Free Cloud APK Build via GitHub Actions (Recommended)
1. Push this folder (`c:\train tracker`) to a GitHub repository (`main` or `master` branch).
2. Open your repository on GitHub and click the **Actions** tab.
3. Click the **Build RailPulse Android APK** workflow run.
4. Once it finishes, scroll down to **Artifacts** and download **`RailPulse-debug-apk`**.
5. Unzip it to get `app-debug.apk`, transfer/download it onto your Android phone, and tap it to install (allow "Install unknown apps" when prompted).
6. Open **RailPulse**, go to **Tracked** or **Settings**, grant notification permission, and tap **Send Test Notification Now**.

### Option 2: Android Studio (Local)
1. Open `c:\train tracker` in **Android Studio**.
2. Let Gradle sync, then click **Run** on any Android 8.0+ (API 26+) phone or emulator.
