# Z Azan

An ad-free native Android app for prayer times, Ramadan calendars, Qibla direction and home-screen widgets. Android 8.0 / API 26 or newer. No account or advertising SDK.

## Features

- Save, edit, reorder and remove multiple places; swipe between their timetables.
- Next-prayer countdown, latest-prayer emphasis, city-local clock and Gregorian/Hijri dates.
- Aladhan worldwide calendars with selectable calculation methods, Standard/Hanafi Asr, high-latitude settings and minute adjustments.
- Independent MyQuran integration for Indonesian cities with provider-fixed times. Its timezone and coordinates must be confirmed when adding a place because its city lookup does not supply them.
- Current/future Ramadan calendars, including two Ramadan starts in a Gregorian year; today highlighting, copy and optional local date shifts.
- Separate Imsak, Fajr and Iftar. Sehri reminders explicitly choose Fajr or provider Imsak.
- Editable forbidden-time precaution windows, shown as estimates around sunrise, Dhuhr and sunset. Dhuhr is a noon proxy, not an exact solar-transit calculation. The default minute margins are configurable product defaults, not a universal religious ruling.
- Prayer, Sehri and Iftar reminders with per-place controls and configurable lead times. Exact timing requires Android's Alarms & reminders access; otherwise scheduling is approximate.
- Qibla compass using north-referenced sensors, magnetic-declination correction, foreground location, calibration status and saved-place bearing previews. No background location tracking.
- A separate compact widget for the next namaz or today's Sehri/Iftar times.
- Resizable, vertically scrollable widgets with prayer/Ramadan/combined modes, place switching, refresh and independent per-widget settings.
- System, light, dark and AMOLED themes. AMOLED uses a true-black page background; widgets follow the app theme by default and offer independent light, dark and AMOLED overrides.

Starting settings match the supplied app settings screenshot: ISNA, Standard Asr, angle-based high-latitude adjustment and zero prayer offsets. A place must still be selected; the app does not assume which Westmount you mean.

## Install and try

Download the signed preview APK from the repository's prerelease or use the link in the feature PR. Transfer it to your phone and open it, allowing installation from your file manager if Android asks.

1. Open **Places → Add a place**, type at least two letters and choose a city suggestion. Save it. Advanced calculation settings and reminders are on the same editor.
2. Open **Today**, swipe between places and use the arrows to browse dates. **Ramadan** offers year navigation and a copyable table.
3. Allow notifications when asked on first launch (Android 13+). In a place's editor, enable the prayer/fasting alerts you want. Allow notifications and precise reminders when offered. Notification sound can be changed in Android's notification settings.
4. Open **Qibla → Use current location**. Hold the phone flat and away from magnetic accessories/metal. A low-accuracy compass prompts calibration. A saved-place preview is a numeric bearing for that place, not physical guidance at your current position.
5. Add the **Z Azan** widget from your launcher's widget picker. Configure its place, mode, year and appearance. Resize in either dimension and scroll vertically. Tap the table heading to cycle modes, arrows to change place, or **Edit** to reconfigure.
6. Tap the gear and choose **AMOLED, true black** for the black theme.

This preview needs physical-device validation for compass accuracy, launcher resizing and locked-screen/Doze notification delivery. Android force-stop and device background restrictions can prevent updates or alerts. There is no full-screen alarm/adhan audio player in this version; reminders use normal Android notifications with system-configurable sound.

## Sources, offline behavior and privacy

Prayer dates/times are calculated and can differ from a local mosque or moon-sighting announcement. Check the selected method and local practice. Aladhan uses its own returned Hijri dates. MyQuran prayer times are independent, while Ramadan/Hijri labels for that provider use Android's calculated Umm al-Qura calendar; that distinction stays visible.

Calendar results are stored with their original date, provider, calculation parameters and fetch timestamp. A failed refresh can use an explicitly marked stale cache. Missing dates or times remain unavailable. Providers are never silently swapped. Future-year availability depends on the selected service. Local Ramadan date shifts fetch each displayed Gregorian day's actual prayer times.

Saved settings and caches remain on your device. City search sends the search text to Open-Meteo/GeoNames; calendar requests send the chosen coordinates or city ID and settings to the selected provider, which also sees your public IP. Qibla bearing is computed locally. Foreground location is used only on request. Cloud backup/device transfer is disabled for app data.

- [Aladhan documentation](https://aladhan.com/prayer-times-api)
- [MyQuran API documentation](https://api.myquran.com/v2/doc)
- [Open-Meteo / GeoNames city search](https://open-meteo.com/en/docs/geocoding-api), data under CC BY 4.0
- [Material Design icons](https://github.com/google/material-design-icons), Apache 2.0; [included license](docs/MATERIAL-ICONS-LICENSE.txt)
- [General source for the three solar-event restrictions](https://sunnah.com/muslim:831). The app's minute margins are estimates rather than values specified by this source.

The Alfred prayer workflow informed calendar behavior; z-qr-alarm informed workstation/build layout. Their application source was not copied into this app. The launcher vector artwork is original.

## Build

The scripts use project-local `.build-tools` caches/temp files, following the workstation's existing Android project. Override these defaults on another machine:

```sh
export JAVA_HOME='/path/to/jdk17'
export ANDROID_HOME='/path/to/android-sdk'
./scripts/build-apk.sh :app:testDebugUnitTest :app:lintDebug
```

Install the `platforms;android-37.0` and `build-tools;36.0.0` SDK packages. The first build downloads Gradle and Maven dependencies.

Debug output: `dist/z-adhaan-debug.apk`, package `com.zsk.adhaan.debug`. Debug installs separately from the signed preview/release package `com.zsk.adhaan`. CI publishes a debug artifact and test/lint reports for pull requests.

### Release signing

The owner's existing release key is under `.build-tools/z-adhaan-release.p12`, with ignored `keystore.properties`. Keep a secure backup of both; future updates must reuse this key. Never commit signing files or regenerate a replacement for an existing installation.

For a fresh independent fork only, generate your own key using `keytool`, then create root-level `keystore.properties` with `storeFile` (relative to repository root), `storePassword`, `keyAlias`, and `keyPassword`.

```sh
./scripts/build-release.sh :app:testDebugUnitTest :app:lintRelease
```

Output: `dist/z-azan-0.3.0.apk` and `dist/SHA256SUMS.txt`. The script verifies the APK signature before reporting success. Signing secrets and build artifacts are ignored by Git.

## Verification

Unit tests cover real API response parsing, timezone/DST conversion, sunrise exclusion, after-Isha rollover, missing data, two Ramadan starts in 2030, compass bearings/wraparound, configurable precaution windows and reminder cutoff/deduplication rules. See [device test checklist](docs/DEVICE-TESTING.md) for checks requiring Android hardware.

Built with help from AI tools. Review calculations and report problems before depending on the preview for reminders.

## 0.1.1 preview changes

Place suggestions appear while typing, after a short debounce. The app asks for notification permission once on first launch; after a permanent denial, the explicit permission button opens Android settings. Widgets now read live preferences from Glance state, render locally cached calendars first, and fetch separately per widget. Saving widget settings does not wait for the network. Refreshing keeps correctly dated saved rows visible, and stale states remain labeled. Widget typography is larger and uses Material icon controls instead of tiny text actions. Ramadan uses the same rounded-card hierarchy as the prayer screen. Forbidden-time precautions appear as amber warning rows inside the daily timetable, after sunrise and before Dhuhr/Maghrib.

## 0.1.2 widget refinement

Widgets use flat table rows and subtle dividers, with only the current prayer/day highlighted. Ramadan has one shared Date/Sehri/Iftar header instead of repeating labels on each card. Prayer mode has a compact next-prayer line; Ramadan mode omits that unrelated summary. Row spacing adapts to widget height. App screens and the cache/preference behavior are unchanged.

## 0.1.3 native widgets and compact widget

Widgets now publish native Android RemoteViews from bounded local-cache reads. Android 12+ receives complete table rows directly in the update, without waiting for a Glance rendering session or a separate list-loading service. Android 8–11 uses the native collection-service fallback. Missing data is an explicit retry state; no loading-spinner layout is used. Network refresh remains a separate, time-bounded per-widget worker, and different calendar requests no longer block behind one global network lock. Existing Glance widget selections are copied once into native widget preferences.

The widget picker now also offers **Z Azan · Compact**. Choose **Next namaz** or **Today's Sehri & Iftar**. It resizes down to 140×80 dp; the smallest layout removes the toolbar and keeps the time values. Tap it to open the relevant day in the app, or use your launcher's long-press/reconfigure action to change settings. Larger compact sizes show refresh/settings buttons. Today’s fasting times use the place’s actual local date and chosen Fajr/Imsak cutoff, including outside Ramadan; this widget never requests a full-year Ramadan table.

Headless Android view tests inflate the real native layouts, verify table adapters and explicit retry states, measure both compact modes at the minimum size, and reapply day/night colors. Actual One UI behavior and device background scheduling still need phone testing.

## 0.1.4 launcher grid layouts

The widget picker offers explicit **Z Azan · 2×1**, **2×2** and **4×2** entries with layout previews and declared launcher cell sizes. Each supports Next namaz or Today's Sehri & Iftar and adapts when resized. The full scrolling timetable remains available separately. Existing compact widgets keep their selections.

The 2×1 layout dedicates its space to the prayer/time or two fasting times. The 2×2 adds a place heading and larger prayer time; 4×2 puts fasting times side by side. Short layouts omit secondary captions, and narrow layouts omit toolbar buttons; tap opens the app and launcher reconfiguration remains available. Absolute minimum content size is 110×56 dp; actual cell dimensions and outer margins depend on the launcher.

All 45 tests pass, including actual Android view bounds and untruncated time text at 110×56, 140×80, 140×140 and 300×140 dp, both clock formats, both compact modes, and font scales 100%, 130% and 150%. Rendered PNGs are written to `app/build/widget-previews/`. One UI still requires testing on a phone.

The picker also offers **5×5** and **5×6** full timetable entries, with prayer, Ramadan or combined mode, place switching and vertical scrolling. These use larger table text and rows where space permits. Android cell counts are requests to the launcher: a five-column widget needs a home-screen grid with at least five columns. The actual fit tests also cover 330×400 and 330×500 dp table layouts with 100%/150% font scales.

## 0.1.5 transparent widgets and spacing

Each widget's settings now include a **Background** switch. Turning it off removes the panel and row fills so wallpaper shows through. Text defaults to light; choose Light appearance for dark text on a light wallpaper. The choice is saved separately for each widget. Existing widgets keep backgrounds enabled until changed.

Compact layouts group the event and time more closely and allow larger time values. At 180 dp or taller, an upcoming prayer or today's fasting event gets a live countdown. Prayer-only tables distribute rows across the available height; combined mode keeps them compact to expose more Ramadan rows. Row heights account for larger fonts.

The moon-and-star launcher icon now has adaptive foreground/background layers, a round icon resource and a monochrome layer for supported themed icons. The launcher controls the final rounded shape.

All 50 tests pass, including transparent panel/row rendering, independent preference persistence, light/dark wallpaper text, live countdown visibility/timing, table height usage, existing font/size fit checks, and loading the actual manifest launcher icon as an adaptive drawable. Build preview artifacts include transparent widgets and the rounded icon.

## 0.2.0 Horizon redesign

Every screen is redrawn; places, reminders, widgets, saved calendars and settings carry over from 0.1.5 unchanged.

- **Today** opens under a sky that follows the prayer times, with the sun on its path, the day's prayers marked and precaution windows in amber. All six times fit one screen. The header always describes the real current day, also while browsing other dates.
- **Ramadan** opens on the month under way or coming next, shows the moon for each day and lists seven or more days at once. Its column titles stay visible while scrolling.
- **Qibla** has a compass rose that turns with the phone. Saved-place previews remain a bearing only.
- **Places** shows which places have reminders. The editor is a full screen with a fixed Save button that explains what is missing.
- **Widgets** gain six bars for the day's progress from about 150 dp tall, a rounded current row, and a live preview while configuring compact widgets.

Fixed: switching provider or choosing another city in the editor no longer resets reminders, method and margins or creates a duplicate place. Tapping a widget no longer stacks another copy of the app. Ramadan reliably scrolls to today.

Lighter: calendars are decoded off the main thread and shared by screens and widgets, the clock ticks once a minute only while visible, each background refresh draws widgets once, periodic widget updates run every 3 hours in addition to the update at each prayer, and calendars not refreshed for 400 days are deleted.

`AppBehaviorTest` drives the real activity through the labels a screen reader announces. Its checks for existing behavior were first run against the 0.1.5 screens.

## 0.2.1 name

The app is now called **Z Azan** (previously Z Adhaan). The package `com.zsk.adhaan`, signing key and saved-data names keep the old spelling on purpose: changing them would make Android install a separate, empty app.

## 0.3.0 new icon and wallpaper colours

- The app icon is a minaret calling the azan. With themed icons turned on (Android 13+), it takes the wallpaper's colours.
- **Settings → Match wallpaper colours** (Android 12+, off by default) colours every screen, the sky header and the widgets from the wallpaper. It works with the System, Light, Dark and AMOLED themes. Precaution times stay amber. Widgets with their background turned off keep their plain light or dark text.
- Material 3 is updated to 1.5.0, whose Expressive theme and spring motion the app now uses.
