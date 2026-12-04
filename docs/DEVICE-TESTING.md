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
