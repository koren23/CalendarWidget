# Upcoming Tasks Widget

A home screen widget for Android that shows a scrollable list of upcoming
calendar events (from your device's Calendar — which is synced from your
Google Calendar account), with the date/time shown next to each item.

No Google API keys or OAuth setup needed — it reads directly from Android's
built-in Calendar Provider, the same data source the stock Calendar app uses.

## What's included

- Full Android Studio (Kotlin) project
- `TaskWidgetProvider` — the widget itself
- `CalendarWidgetService` — queries `CalendarContract.Instances` for the next
  30 days of events (up to 15 shown), sorted by start time
- Tapping the widget's "Upcoming Tasks" header reloads the list and opens
  Google Calendar. A repeating event is listed only once, at its closest date.
- In the app, check or uncheck each Google account to choose whose events
  the widget lists.
- Tasks are grouped under Today, Tomorrow, This Week, Next Week and so on, up
  to 5 years ahead. Pick one of 7 widget themes in the app.
- `MainActivity` — a minimal screen to grant the Calendar permission
  (Android requires the user to grant this once via the app before the
  widget can read events)

## How to build and install

1. **Install Android Studio** (free): https://developer.android.com/studio

2. **Open the project**
   - Launch Android Studio → "Open" → select the `CalendarWidget` folder
     (unzip it first)
   - Let Gradle sync (it will download the wrapper automatically the first
     time — this needs an internet connection)

3. **Connect your Redmi Note 13 via USB-C**
   - On the phone: Settings → About phone → tap "MIUI/HyperOS version" 7
     times to enable Developer Options
   - Settings → Additional settings → Developer options → enable
     **USB debugging**
   - Plug in the USB-C cable, and tap "Allow" on the phone when prompted
     for USB debugging access

4. **Run it**
   - In Android Studio, select your phone from the device dropdown (top
     toolbar) and click the green ▶ Run button
   - This builds the APK and installs it directly onto your phone over USB

5. **Grant calendar permission**
   - The app will open on your phone — tap "Grant Calendar Permission" and
     allow access

6. **Add the widget to your home screen**
   - Long-press an empty area of your home screen → **Widgets**
   - Find **"Upcoming Tasks"** in the list → drag it onto your home screen
   - Resize it as you like

## Customizing

- **Number of days / events shown**: edit `daysAhead` and `maxEvents` in
  `CalendarWidgetService.kt`
- **Refresh frequency**: edit `android:updatePeriodMillis` in
  `res/xml/widget_info.xml` (currently 30 minutes; Android enforces a
  minimum of ~30 min for battery reasons — the widget also refreshes
  whenever you reopen the app). The app also schedules a WorkManager job
  that refreshes the widget every 15 minutes in the background, which is
  more reliable than `updatePeriodMillis` alone. On the home screen, tap
  "Allow background refresh (disable battery optimization)" in the app to
  exempt it from Android's battery optimization — MIUI/HyperOS in
  particular will otherwise throttle background refresh. Even with that
  exemption granted, MIUI may still restrict it further; if refresh is
  still unreliable, also check Security app → Permissions → Autostart
  (enable it for this app) and Settings → Apps → Upcoming Tasks →
  Battery saver → set to "No restrictions". Those two MIUI-specific
  toggles are outside anything the app's code can control.
- **Colors/styling**: edit `res/values/colors.xml` and the layout files in
  `res/layout/`
- **Filter to a specific calendar** (e.g. only "Work" or only tasks with
  reminders): this needs a small addition to the query in
  `CalendarWidgetService.kt` — ask if you'd like this added

## Notes

- If you use Google Tasks (not Calendar events) and want those included
  too, that requires the Google Tasks API (separate from Calendar) with
  its own OAuth setup — let me know if you'd like that added as well.
- Events must appear in the device's Calendar app to show up here. If
  your Google Calendar isn't syncing to the device, check
  Settings → Accounts → Google → your account → make sure Calendar sync
  is on.
