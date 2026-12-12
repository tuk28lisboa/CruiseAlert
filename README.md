# Cruise Alert

Android app for Tuk 28: every evening it checks which cruise ships dock in Lisbon the next day and sends a notification with each ship's docking time and passenger count.

- Cruise schedule: cruisedig.com (times + passengers) merged with cruisemapper.com (second source).
- Caravela Vera Cruz (MMSI 263804290): no published schedule, so its live position is checked every 3 hours on myshiptracking.com; you get a notification when it arrives in Lisbon. Known dates can be added by hand in the app.
- Runs entirely on the phone, no account or server needed. Android 5.0+.

Every push to `main` builds the APK on GitHub Actions and publishes it under **Releases** as `CruiseAlert.apk`.
