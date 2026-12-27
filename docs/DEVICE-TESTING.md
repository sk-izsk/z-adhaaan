# Phone acceptance checks

These are pending because no Android device or emulator is connected to the build workstation.

- Add Montreal, Toronto and a place in another timezone. Restart and confirm saved settings. Edit, reorder and remove a place. Swipe between them without changing enabled reminders.
- Compare the current date's times with the chosen provider using identical settings. Switch ISNA/MWL, Standard/Hanafi and offsets; confirm a new calendar is fetched.
- Add an Indonesian MyQuran city, confirm coordinates/timezone, and confirm fixed-provider calculation limitations are visible.
- Browse past/future dates while the next-prayer card remains anchored to the actual local day. Check after Isha and at month/year rollover.
- Load Ramadan 2027 and 2030, including the two 2030 starts. Check local today highlighting and local date shifts with the actual Gregorian day's prayer times.
- Load a calendar, disconnect the network and refresh; check stale labels and fetch timestamps. An uncached year must report unavailable rather than invent times.
- Enable one prayer reminder a few minutes ahead, allow notifications and precise reminders, and lock the phone. Repeat in Doze, after reboot and after editing/disabling/removing the place. Confirm no old-config alert is delivered.
- Test Sehri with Fajr and Imsak cutoffs, Iftar, matching prayer/fasting triggers, notification channel sound/vibration and revoked permissions.
- Open Qibla, grant approximate then precise location, rotate through north and change portrait/landscape. Compare against a trusted compass outside, away from metal. Check calibration status, permission denial, location failure and a device without a magnetometer.
- Add two widgets with different places/modes/years. Resize narrow/short and wide/tall; scroll all Ramadan rows, switch mode/place, refresh and test deep links. Repeat on a second launcher if available.
- Test system/light/dark/AMOLED appearance, large text, TalkBack, long city names and edge-to-edge insets.

## Follow-up preview checks

- Upgrade over 0.1.0 without uninstalling. Confirm the notification prompt appears when permission is missing, denial is respected on later launches, and the explicit settings action works after permanent denial.
- Type a city name slowly and quickly; suggestions should update after a short pause. Clear the field or switch provider and verify old suggestions disappear. Select a result and ensure it does not immediately reopen suggestions.
- Reconfigure an existing widget while offline: place/mode/year/theme must change without waiting for HTTP. Change app 12/24-hour format and theme; verify the widget follows unless its appearance is explicitly overridden.
- Switch between cached and uncached places; old-place times must never appear beneath the new-place heading. Refresh with existing data and verify it stays visible while updating.
- Review the larger widget and Ramadan day cards at multiple widths, large text settings, light/dark/AMOLED, and confirm amber forbidden-time rows are interleaved with prayers and say Active now only during their actual local-time window.

- 0.1.2: compare against the supplied One UI screenshots. Verify flat rows with a single current-row highlight, shared Ramadan column headings, AM/PM visibility at narrow widths, and scroll/tap behavior in all three widget modes.

## Native widget update

- Upgrade over 0.1.2 and verify existing place/mode/year/theme selections migrate without re-adding the timetable widget.
- Confirm the timetable appears from saved data while offline or while background work is delayed. Uncached dates must show retry information rather than a spinner or yesterday's data.
- Add **Z Azan · Compact** from the widget picker. Test Next namaz and Today's Sehri & Iftar, including the selected Imsak cutoff and both clock formats. Resize to 140×80 dp and back; small layouts hide toolbar controls, while long-press reconfiguration and tap-to-open remain available.
- After Isha, check tomorrow's Fajr; at month rollover check the unavailable/retry state if tomorrow is not cached. Verify the widget advances at prayer boundaries and local midnight when the system permits updates.
- Confirm compact fasting mode loads today's times without a full Ramadan calendar. Test outside Ramadan as well as during Ramadan.
- Confirm light/dark/AMOLED and system day/night behavior, and verify both compact and full widgets update when app/place settings change.

## Launcher grid sizes

- Upgrade to 0.1.4 without uninstalling. Open the One UI widget picker and find the 2×1, 2×2 and 4×2 entries, each with its own preview. Add each on the home screen; verify the initial grid footprint matches its label.
- Try both Next namaz and Today's Sehri & Iftar at each size. Confirm all time digits and AM/PM remain visible, with no vertical overflow. Repeat with 24-hour time, large fonts and a long place name.
- Resize each entry wider/taller and back down. Short widgets hide captions and controls; square widgets show place and larger time; wide fasting widgets show side-by-side times. Verify reconfiguration and tap-to-open still work.

- On a home-screen grid with at least five columns, add the 5×5 and 5×6 full timetable widgets. Test prayer, Ramadan and combined modes, scrolling, long dates, and large font settings. A four-column launcher grid cannot place a five-column widget without resizing or a grid change.

## Transparent widgets and adaptive icon

- Upgrade to 0.1.5. Long-press/reconfigure each widget and turn **Background** off. Save, confirm wallpaper is visible behind all rows and in the outer panel area. Change one widget and confirm another is unaffected. Toggle back on and confirm the selected light/dark/AMOLED background returns.
- On a dark wallpaper confirm light default text; on a light wallpaper choose Light appearance and verify dark text remains legible. Test system day/night changes while transparent and while opaque.
- Check tighter compact label/time grouping, larger time values, and a live countdown after resizing a compact widget to a taller size. Fasting countdown should show Sehri before its selected cutoff, Iftar after Sehri, and no countdown after Iftar. Verify all prayer-only rows remain visible in a large widget and combined mode exposes more rows for Ramadan.
- Confirm the app icon is rounded by One UI in the home screen and app drawer. With supported themed icons enabled, confirm the monochrome moon-and-star layer. Launcher icon caches may refresh after returning to the home screen.

## 0.2.0 Horizon redesign

- Install over 0.1.5 without uninstalling. Confirm places, their order, reminders, theme, clock format and every home-screen widget are unchanged.
- Leave the app open past a prayer time and past the start of a precaution window; the highlight, amber card and sky should follow within a minute. Swipe between two places in different timezones and watch the sky blend.
- Tap widgets and reminders while the app is open on another tab, then press Back once: the app should close, not show an older copy.
- Rotate the phone and switch apps while editing a place; nothing typed should be lost. Check that the keyboard does not cover the Save button.
- Turn the phone on the Qibla screen and compare with 0.1.5 or another compass.
- Resize 2×2 and 4×2 widgets and check the progress bars after each prayer, in light and dark system themes.
- Turn on Remove animations in Android's accessibility settings and check that screens change without motion.

## 0.3.0 icon and wallpaper colours

- Check the new icon on the home screen, in the app drawer and on the splash screen. Turn on themed icons and confirm it takes the wallpaper's colours.
- Turn on **Match wallpaper colours**, then change the wallpaper with the app open and with it closed. Screens and widgets should both follow. Repeat in Light, Dark and AMOLED.
- Turn it off and confirm the app and every widget return to teal, mint and gold.
