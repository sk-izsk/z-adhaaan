# Z Adhaan — Android app plan

Status: implemented as an Android preview on `feat/android-prayer-companion`. Signed APK builds, 42 tests and release lint pass. Physical-device acceptance checks remain for the user's testing.

## Product

A native Android prayer-time app with saved places, swipe navigation, prayer and Ramadan calendars, forbidden-time information, interactive resizable widgets, and configurable advance reminders. Support both multiple API services and multiple calculation methods. All saved places retain independent settings.

The user's goal is to replace the buggy, advertisement-heavy Azan Time Pro app they currently follow. Z Adhaan must be ad-free, without advertising SDKs or paid ad-removal prompts. Setup must offer usable defaults without requiring knowledge of prayer calculation terminology.

## Current-app screenshot reference

The user supplied `Screenshot_20261204_173903_Azan Time Pro.jpg`. It visibly identifies the calculation method as Islamic Society of North America (ISNA), and shows a daily timeline with current-prayer emphasis and forbidden-time bands. Use ISNA as the initial editable calculation-method default. Westmount is displayed, but the screenshot alone does not uniquely identify its coordinates; do not silently preselect a location from its name.

The second screenshot, `Screenshot_20261204_174037_Azan Time Pro.jpg`, confirms ISNA, Standard Asr (Shafi/Hanbali/Maliki as labeled in the existing app), angle-based high-latitude calculation and six displayed precaution offsets set to zero. Use these as editable starting defaults; verify provider parameter mappings during implementation. The screenshots still do not establish the API provider, precise forbidden-time boundaries or fasting cutoff policy. Do not promise exact parity of times. They are feature references rather than requests to reproduce visual clutter, extra content feeds or advertising.

## Reference projects reviewed

- Alfred reference: `/Volumes/Mac Mini 1tb Ext/Projects/Alfred workflow/z-alfred-workflow/workflows/z-adhan-time/`. Use its Aladhan integration and calendar behavior as references: verified method IDs, Asr settings, city-local IANA timezones, next-day Fajr after Isha, explicitly stale caches, missing times remaining unknown, and complete Ramadan calendars selected by Gregorian year.
- Android build reference: `/Volumes/Mac Mini 1tb Ext/Projects/Misc/z-qr-alarm/`. Follow its project-local Gradle cache/temp layout, configurable SDK/JDK paths, debug/release build scripts, signature verification, and APK checksum output. Give this app its own package ID and signing key. Independently implement app features; copying GPL source would require a deliberate licensing decision.
- The destination folder was empty when reviewed.

## Design direction

Use Kotlin and Jetpack Compose with Material 3 foundations. Apply ui-ux-pro-max and Android Clean Architecture guidance, adapted to a native mobile app.

- Deep navy/teal background, restrained emerald highlights and warm amber for fasting events. Light and dark themes.
- Translucent cards with fine borders and soft background gradients. Add blur only where supported and performant; preserve readable opaque-enough surfaces throughout.
- Large tabular time numerals, restrained typography, clear 48dp touch targets, accessible text scaling and TalkBack semantics.
- Current state uses a text badge/icon as well as color. Reduce animation when requested by system accessibility settings.
- App navigation: Today, Ramadan, Qibla, Places; settings available from the toolbar. Each time/calendar screen keeps its place visible.

### Today

Place name, local clock/timezone, Gregorian and Hijri date, next-prayer countdown, daily prayer rows, forbidden-time panel, and a Ramadan shortcut.

Swipe horizontally between saved places; provide a tappable place picker and page indicators as alternatives. Keep date navigation in explicit date controls to avoid competing horizontal gestures.

Distinguish the currently applicable prayer interval from the next prayer. Do not assume every interval between consecutive rows is a valid prayer window. Sunrise is informational, excluded from next-prayer selection. Show forbidden periods independently. Exact interval definitions depend on the selected convention and available data.

### Places and settings

Add, rename, reorder and remove places. Support city search and explicit coordinates, with optional foreground location assistance. No background location is needed for saved cities.

Per place, store coordinates, country, IANA timezone, provider, provider-supported calculation method, Asr school, high-latitude settings where supported, documented time adjustments, Ramadan convention and reminder preferences. Keep API service selection separate from calculation method selection.

### Ramadan

Accessible from Today and each place. Select current/future Gregorian year and show the corresponding Hijri year(s). Handle a Gregorian year containing two Ramadan starts. Fetch complete 29/30-day tables where available.

Columns: Ramadan day, Gregorian date, Sehri cutoff/Fajr, Iftar/Maghrib; show provider Imsak separately when available. Clearly identify which time a Sehri reminder is tied to. Highlight today using the selected place's local date and provide a Jump to today action. Future calculated calendars must be labeled provisional; support a documented local date override without hiding the provider calendar.

### Qibla compass

Requested by the user: use the phone's magnetic compass sensors to indicate Qibla as the phone turns.

- Show a large compass with a Kaaba direction marker, numeric bearing from true north, turn-left/right guidance and an aligned state with optional haptic feedback. Present sensor status beside the direction, without claiming survey-level accuracy.
- Compute the initial great-circle bearing from the chosen origin coordinates to the Kaaba locally. Separate bearing calculation from sensor heading; Qibla bearing is independent of prayer-time API selection and works offline once coordinates are available.
- For physical compass guidance, use the user's current foreground location or an explicitly confirmed current origin. Do not silently use a distant saved timetable city as the user's physical position. A saved-place preview may show the bearing for that place, clearly labeled as a preview.
- Prefer a north-referenced rotation-vector sensor, with accelerometer/magnetometer fallback. Do not use the game rotation vector as an absolute north reference. Correct magnetic heading to true north using Android GeomagneticField declination at the origin and current date; remap sensor axes for screen rotation.
- Smooth circular angles correctly across 359/0 degrees. Respond to unreliable sensor accuracy with calibration guidance and an explanation of nearby magnetic interference. Offer hold-flat guidance as needed.
- Detect missing sensors and absent/stale location. Without a compass sensor, retain a numeric bearing referenced to true north; do not animate a misleading live compass. At singular/undefined bearing cases, explain unavailability.
- Register sensors only while the Qibla screen is active, unregister on pause, and request only foreground location when the user chooses current location. No continuous background tracking.
- Verify known geographic bearings, magnetic correction signs, wraparound, landscape/portrait, missing hardware, permission denial and lifecycle cleanup. Real-device rotation/calibration checks are required in addition to emulator/math tests.

Technical references: https://developer.android.com/develop/sensors-and-location/sensors/sensors_position and https://developer.android.com/reference/android/hardware/GeomagneticField.

## Providers and data integrity

- Begin with Aladhan, matching the reviewed workflow behavior.
- Select and validate a second independent API before calling multi-provider support complete. Compare coverage, calendar endpoints, future-year support, authentication, usage terms, rate limits and timezone metadata. MyQuran v2 is implemented as the second service, with Indonesian city coverage and fixed provider times; this limitation is visible in the UI.
- Use provider adapters and a capability model. Unsupported calculation methods/calendar years must be explained in the UI. Do not present multiple Aladhan methods as multiple API services.
- Store calendar data locally with Room, preferences with DataStore. Cache keys include place, provider, calculation settings and date/year.
- App screens, widgets and reminders read the same normalized data and settings.
- Show source and fetch timestamp; retain correctly dated cached data on refresh failure and label it stale. Missing dates/times remain unavailable. Never silently substitute a different provider or calculation method.

## Forbidden-time information

The user does not know the existing app's detailed convention. Do not make selecting a mosque or explaining religious settings a prerequisite for building or using this app. Research and document a defensible initial display convention during implementation, expose editable boundaries in advanced settings, and identify the convention in the UI. ISNA alone does not determine every forbidden-time boundary.

Do not hard-code universal durations or infer every boundary from ordinary prayer rows. Before implementation, validate the chosen convention, inputs and labels against an appropriate source. Display the convention and any manual adjustments. If required solar data is unavailable, show that limitation rather than fabricate a window. This policy also determines reliable current-prayer highlighting.

## Interactive home-screen widget

Use native Android RemoteViews with independent configuration for each widget instance: place, prayer/Ramadan/combined mode, year, theme and surface opacity.

- Resizable in height and width. Compact layouts offer both table modes through a toggle; larger layouts can display both sections together.
- Use vertically scrollable collections for prayer rows and Ramadan days; adapt columns to width rather than requiring horizontal table scrolling.
- Tap controls: previous/next place, prayer/Ramadan mode, refresh, and open the exact place/date in the app. Keep all controls usable at the minimum supported size.
- Highlight current day/prayer when refreshed. Refresh on relevant prayer boundaries, local midnight, data changes and user actions, subject to system scheduling limits. Avoid per-second background refresh loops.
- Use translucent backgrounds for the glass appearance. Do not promise app-like blur over arbitrary launcher wallpaper.
- Validate actual resizing, scrolling, deep links and multiple instances on more than one launcher.

Android reserves horizontal home-screen swipes for launcher navigation; widget interaction therefore uses taps and vertical scrolling. Sources: https://developer.android.com/develop/ui/views/appwidgets/overview and https://developer.android.com/develop/ui/compose/glance/build-ui.

## Notifications

- Independent per-prayer advance reminders with selectable lead times, sound/vibration preferences and optional event-time notification.
- Separate Ramadan reminders before Sehri cutoff and Iftar, scheduled only for the configured Ramadan dates.
- Recommend one selected reminder place by default; allow multiple places explicitly, with each notification naming its place. Merely browsing another place must not change reminders.
- Use AlarmManager for precise user-enabled events when exact-alarm access is available. WorkManager handles calendar refresh and maintenance, not precise event delivery.
- Request notification permission and exact-alarm access contextually. Show delivery status and an explicit approximate fallback if exact scheduling is unavailable.
- Rebuild future schedules after reboot, app update, clock/timezone change, calendar refresh or relevant settings changes. Cancel obsolete events and deduplicate coinciding Fajr/Sehri and Maghrib/Iftar reminders according to user preferences.
- Validate locked-screen delivery, Doze behavior, permission denial/revocation, date rollover and DST. Report device restrictions without promising delivery under every system condition.

Sources: https://developer.android.com/develop/background-work/services/alarms and https://developer.android.com/develop/ui/compose/notifications/notification-permission.

## Architecture and build

Keep domain models/time calculations independent of Android. Separate data adapters/storage, UI state, widget rendering and scheduling; start with clear packages and extract Gradle modules only when useful. Use coroutines/Flow and lifecycle-aware ViewModels. Inject a clock for deterministic date/time tests.

Follow the reference build scripts' workstation setup after checking installed tools; pin compatible stable dependencies. Supply debug and separately signed release APK scripts, ignored signing secrets, release verification, and output under `dist/`. The implemented minimum Android version is API 26. System/light/dark/AMOLED modes are implemented, with a true-black AMOLED page background.

## Delivery sequence

1. Implemented editable ISNA defaults and native Compose screens; documented approximate forbidden-time precaution margins and integrated Aladhan plus MyQuran. The user does not need to know the old app's hidden settings.
2. Establish native app/build setup; implement saved places, Aladhan calendars, local storage, swipe navigation, date navigation and current/next states.
3. Complete second-provider integration, capability-aware settings, offline/stale states and validated forbidden-time display.
4. Implement current/future Ramadan tables, local-day highlighting and documented calendar adjustments.
5. Add prayer/Sehri/Iftar notifications, permission status and schedule recovery.
6. Add Qibla compass and resizable interactive prayer/Ramadan widgets; validate compass hardware and launcher behavior.
7. Run time/calendar/scheduling tests, UI accessibility checks, lint, debug/release builds and physical-device notification/widget checks; deliver APK and setup documentation.

All requested features remain in scope across these milestones. Completion requires a real second API integration and device verification, not only selectable controls or mocked calendars.

## Key acceptance cases

- Toronto and a place in another timezone show correct independent local dates and next prayers, including DST and month/year boundaries.
- Swiping places does not alter reminder ownership or other widget instances.
- Changing a provider/method invalidates the relevant calendar cache and reschedules affected reminders.
- Ramadan today updates at the place's midnight; unavailable future years stay unavailable; Gregorian years with two starts work.
- Current-prayer highlighting respects forbidden periods and configured boundaries.
- Offline app/widgets retain original dates and source metadata; missing data never becomes invented times.
- Widget remains usable at supported narrow/short and wide/tall sizes; both timetable modes and deep links work.
- Reminder denial, reboot recovery, overlapping fasting/prayer events and edits do not cause misleading status or duplicate alerts.
- Qibla bearing uses the actual/confirmed origin; heading remains correct through north wraparound and display rotation, and unavailable/unreliable sensors never present a falsely confident direction.

## Preview verification

The signed release build, 42 tests, release lint and APK signature verification pass. API fixtures and live endpoint checks cover both services, future Ramadan retrieval and 2030's two Ramadan starts. The workstation has no connected Android device or emulator, so compass accuracy, launcher rendering and real alarm delivery remain explicitly pending in `docs/DEVICE-TESTING.md`. The preview APK and feature PR are intended for the user's phone testing; dev is not merged automatically.

## 0.1.3 implementation update

Native widget rendering replaces Glance UI sessions. Existing Glance preferences are migrated on first use; calendar data stays in the shared Room cache. Modern Android receives collection items directly, while API 26–30 uses a native collection service. Rendering never performs HTTP or queues a renderer worker. A separate compact provider offers next-prayer and today-only fasting views, including a 140×80 dp layout. Robolectric tests now verify real Android view inflation and measured bounds in addition to calendar/scheduling unit tests. One UI/device checks remain pending.

- 0.1.4: explicit 2×1/2×2/4×2 picker entries and previews, bounded size-specific layouts, font/clock fit matrix; 44 tests. Verify actual One UI grid placement on device.

- Added 5×5/5×6 full timetable picker entries, full-table preview, scalable rows and large table font-fit checks; 45 tests.

- 0.1.5: per-widget Background toggle, transparent row fills, tighter compact time grouping, live countdowns, table height usage, adaptive rounded launcher icon; 50 tests. Verify transparency on One UI wallpapers.
