package com.zsk.adhaan

import android.content.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import java.time.*
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.*
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * What the app must keep doing, written against the 0.1.5 screens and kept through the redesign.
 * Checks go through the real activity, real storage and the labels a screen reader announces.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h3000dp-mdpi", shadows = [NoTrace::class])
class AppBehaviorTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val montreal = AppFixture.montreal
    private val makkah = AppFixture.makkah
    private val dayFormat = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy")
    private val today
        get() = LocalDate.now(ZoneId.of(montreal.timezone))

    private var activity: ActivityController<MainActivity>? = null

    @Before fun seed() = AppFixture.reset()

    @After
    fun close() {
        activity?.pause()?.stop()?.destroy()
    }

    private fun open(vararg extras: Pair<String, Any>): ActivityController<MainActivity> {
        val intent = Intent(AppFixture.context, MainActivity::class.java)
        extras.forEach { (key, value) ->
            if (value is Int) intent.putExtra(key, value) else intent.putExtra(key, "$value")
        }
        return Robolectric.buildActivity(MainActivity::class.java, intent).setup().also {
            activity = it
        }
    }

    private fun SemanticsMatcher.exists() = rule.onAllNodes(this).fetchSemanticsNodes().isNotEmpty()

    private fun text(value: String) = hasText(value, substring = true, ignoreCase = true)

    private fun waitFor(matcher: SemanticsMatcher) =
        try {
            rule.waitUntil(15_000) { matcher.exists() }
        } catch (e: ComposeTimeoutException) {
            throw AssertionError("Never appeared: ${matcher.description}", e)
        }

    private fun waitGone(matcher: SemanticsMatcher) = rule.waitUntil(15_000) { !matcher.exists() }

    private fun press(matcher: SemanticsMatcher) {
        waitFor(matcher)
        rule.onAllNodes(matcher).onFirst().performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
    }

    private fun icon(label: String) = hasContentDescription(label) and hasClickAction()

    private fun button(label: String) = hasText(label) and hasClickAction()

    private fun tab(label: String) =
        press(SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected) and hasText(label))

    /** The switch or chip carrying the label, or else the switch on the same line as it. */
    private fun toggle(label: String) {
        waitFor(hasText(label))
        val own = isToggleable() and hasText(label)
        if (own.exists()) return press(own)
        val lines =
            rule.onAllNodes(hasText(label)).fetchSemanticsNodes().map {
                it.positionInRoot.y + it.size.height / 2
            }
        fun beside(y: Float) =
            isToggleable() and
                SemanticsMatcher("beside $label") {
                    abs(it.positionInRoot.y + it.size.height / 2 - y) < 4
                }
        press(beside(lines.first { beside(it).exists() }))
    }

    /** Works for a drop-down (open it first) and for a control that shows every option at once. */
    private fun pick(current: String, option: String) {
        if (!(text(option) and hasClickAction()).exists())
            press(button(current).takeIf { it.exists() } ?: (text(current) and hasClickAction()))
        press(text(option) and hasClickAction())
    }

    private fun type(field: String, value: String) {
        val matcher = hasSetTextAction() and hasText(field, substring = true)
        waitFor(matcher)
        rule.onNode(matcher).performTextReplacement(value)
        rule.waitForIdle()
    }

    private fun slide(index: Int, value: Float) {
        val matcher = SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress)
        waitFor(matcher)
        rule.onAllNodes(matcher)[index].performSemanticsAction(SemanticsActions.SetProgress) {
            it(value)
        }
        rule.waitForIdle()
    }

    /** Saving finishes in the background after the editor closes. */
    private fun assertSaved(expected: Place) {
        runCatching { waitForSettings { it.places[0] == expected } }
        assertEquals(expected, AppFixture.settings().places[0])
    }

    private fun waitForSettings(check: (Settings) -> Boolean) =
        rule.waitUntil(15_000) { check(AppFixture.settings()) }

    @Test
    fun todayShowsEveryTimeWindowDateAndSource() {
        open()
        waitFor(text("5:49 AM"))
        listOf("7:17 AM", "11:45 AM", "1:54 PM", "4:11 PM", "5:40 PM").forEach { waitFor(text(it)) }
        displayNames.forEach { waitFor(text(it)) }
        // Custom margins: 12 min after sunrise, 7 before Dhuhr, 9 before sunset.
        listOf("7:29 AM", "11:38 AM", "4:02 PM").forEach { waitFor(text(it)) }
        waitFor(text("Sunrise precaution"))
        waitFor(text("Before Dhuhr precaution"))
        waitFor(text("Before sunset precaution"))
        waitFor(text(today.format(dayFormat)))
        waitFor(text("Rajab 1448 AH"))
        waitFor(text("Aladhan"))
        waitFor(text("fetched"))
        waitFor(text("Hanafi Asr"))
        waitFor(text(montreal.name))
        waitFor(text("America/Toronto"))
    }

    @Test
    fun browsingDaysKeepsTheCountdownOnTheRealDay() {
        open()
        waitFor(text(today.format(dayFormat)))
        press(icon("Next day"))
        waitFor(text(today.plusDays(1).format(dayFormat)))
        waitFor(
            Regex("in \\d+h \\d+m", RegexOption.IGNORE_CASE).let { r ->
                SemanticsMatcher("countdown") { node ->
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().any {
                        r.containsMatchIn(it)
                    }
                }
            }
        )
        press(button("Return to today"))
        waitFor(text(today.format(dayFormat)))
        press(icon("Previous day"))
        waitFor(text(today.minusDays(1).format(dayFormat)))
    }

    @Test
    fun precautionExplanationUsesThePlacesMargins() {
        open()
        waitFor(text("5:49 AM"))
        press(
            (hasText("About forbidden-time precautions") or
                hasContentDescription("About forbidden-time precautions")) and hasClickAction()
        )
        waitFor(text("12 min after sunrise"))
        waitFor(text("not exact religious boundaries"))
    }

    @Test
    fun arrowsSwitchPlacesAndWrapAround() {
        open()
        waitFor(text("5:49 AM"))
        press(icon("Next place"))
        waitFor(text("5:21 AM"))
        waitFor(text(makkah.name))
        press(icon("Next place"))
        waitGone(text("5:21 AM"))
        press(icon("Previous place"))
        waitFor(text("5:21 AM"))
    }

    @Test
    fun offlineRefreshKeepsSavedTimesAndSaysSo() {
        AppFixture.reset(fetched = System.currentTimeMillis() - 3 * 86_400_000L)
        open()
        waitFor(text("5:49 AM"))
        waitFor(text("stale") or text("saved times"))
        press(icon("Refresh calendar"))
        waitFor(text("5:49 AM"))
        waitFor(text("stale") or text("saved times"))
    }

    @Test
    fun missingCalendarOffersARetryInsteadOfInventedTimes() {
        AppFixture.reset(Settings(listOf(montreal)))
        open("date" to "2035-03-04")
        waitFor(button("Try again"))
        // Sunrise is never the next prayer, so the header cannot show this time.
        assertFalse(text("7:17 AM").exists())
        press(button("Try again"))
        waitFor(button("Try again"))
        press(button("Return to today"))
        waitFor(text("5:49 AM"))
    }

    @Test
    fun widgetLinksOpenTheRightPlaceDayAndYear() {
        val date = LocalDate.now(ZoneId.of(makkah.timezone)).plusDays(1)
        open("place" to "makkah", "date" to date)
        waitFor(text("5:21 AM"))
        waitFor(text(date.format(dayFormat)))
        close()
        open("place" to "montreal", "screen" to "ramadan", "year" to 2027)
        waitFor(text("Ramadan 2027"))
        waitFor(text("5:49 AM"))
    }

    @Test
    fun widgetTapWhileTheAppIsOpenGoesToItsScreenButTheLauncherIconDoesNotReset() {
        val app = open()
        waitFor(text("5:49 AM"))
        tab("Places")
        waitFor(button("Add a place"))
        app.newIntent(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER))
        rule.waitForIdle()
        assertTrue(button("Add a place").exists())
        app.newIntent(openIntent(AppFixture.context, "makkah", "ramadan", 2027))
        waitFor(text("Ramadan 2027"))
        waitFor(text("5:21 AM"))
        waitFor(text(makkah.name))
    }

    @Test
    fun widgetSettingsAreCheckedAndSaved() {
        val intent =
            Intent(AppFixture.context, WidgetConfigActivity::class.java)
                .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, 7)
        val config = Robolectric.buildActivity(WidgetConfigActivity::class.java, intent).setup()
        press(button("Save widget"))
        waitFor(hasText("Choose a place") and !hasClickAction())
        press(text("Choose a place") and hasClickAction())
        press(text(makkah.name) and hasClickAction())
        pick("Prayer times", "Both tables")
        pick("Current year for this place", "2028")
        pick("Follow app theme", "Dark")
        toggle("Background")
        press(button("Save widget"))
        rule.waitUntil(15_000) { config.get().isFinishing }
        assertEquals(android.app.Activity.RESULT_OK, Shadows.shadowOf(config.get()).resultCode)
        assertEquals(
            WidgetOptions("makkah", "combined", 2028, "dark", false),
            kotlinx.coroutines.runBlocking { readWidgetOptions(AppFixture.context, 7) },
        )
    }

    @Test
    fun ramadanShowsBothCutoffsAndEveryDay() {
        open("screen" to "ramadan", "year" to 2027)
        waitFor(text("5:49 AM"))
        waitFor(text("Sehri"))
        waitFor(text("Iftar"))
        waitFor(text("4:11 PM"))
        rule
            .onNode(
                hasScrollToNodeAction() and
                    hasAnyDescendant(text("5:49 AM")) and
                    SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
            )
            .performScrollToNode(text("9 Mar"))
        waitFor(text("Imsak"))
        waitFor(text("5:39 AM"))
    }

    @Test
    fun ramadanCopiesTheSameTableAsBefore() {
        open("screen" to "ramadan", "year" to 2027)
        waitFor(text("5:49 AM"))
        press(icon("Copy Ramadan table"))
        val lines =
            AppFixture.context
                .getSystemService(ClipboardManager::class.java)
                .primaryClip!!
                .getItemAt(0)
                .text
                .lines()
        assertEquals("Ramadan 2027 · Montreal, Quebec, Canada", lines[0])
        assertEquals("Day\tDate\tImsak\tFajr\tIftar", lines[1])
        assertEquals("1\t2027-02-08\t5:39 AM\t5:49 AM\t4:11 PM", lines[2])
        assertEquals("30\t2027-03-09\t5:39 AM\t5:49 AM\t4:11 PM", lines[31])
        assertEquals("Aladhan · worldwide · America/Toronto", lines[32])
        assertEquals(
            "Calculated dates; local moon sighting may differ. Imsak is precautionary. Date shift: 0.",
            lines[33],
        )
        assertEquals(34, lines.size)
    }

    @Test
    @Config(qualifiers = "w411dp-h700dp-mdpi")
    fun ramadanScrollsToTodayWhileItIsUnderWay() {
        val start = today.minusDays(20)
        AppFixture.reset(Settings(listOf(montreal)), ramadanStart = start)
        open("screen" to "ramadan", "year" to start.year)
        // Day 23 starts below the fold; its row only exists once the list has moved.
        val later = today.plusDays(2).format(DateTimeFormatter.ofPattern("EEE, d MMM"))
        waitFor(text(later))
    }

    @Test
    fun ramadanYearsCanBeBrowsedAndRetried() {
        open("screen" to "ramadan", "year" to 2027)
        waitFor(text("5:49 AM"))
        press(icon("Next year"))
        waitFor(text("Ramadan 2028"))
        waitFor(button("Try again"))
        press(icon("Previous year"))
        waitFor(text("Ramadan 2027"))
        waitFor(text("5:49 AM"))
        press(icon("Refresh Ramadan"))
        waitFor(text("5:49 AM"))
    }

    @Test
    fun ramadanFollowsTheImsakChoice() {
        AppFixture.reset(Settings(listOf(montreal.copy(sehriUsesImsak = true))))
        open("screen" to "ramadan", "year" to 2027)
        waitFor(text("5:39 AM"))
        waitFor(
            SemanticsMatcher("Sehri by Imsak") { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any {
                    it.contains("Sehri") && it.contains("Imsak")
                }
            }
        )
        waitFor(text("5:49 AM"))
    }

    @Test
    fun settingsAreAppliedAndSaved() {
        open()
        waitFor(text("5:49 AM"))
        press(icon("Settings"))
        toggle("Match wallpaper colours")
        waitForSettings { it.wallpaper }
        toggle("12-hour clock")
        waitForSettings { !it.twelveHour }
        toggle("Notification vibration")
        waitForSettings { !it.vibration }
        pick("System", "AMOLED")
        waitForSettings { it.appearance == Appearance.AMOLED }
        waitFor(text("Open-Meteo / GeoNames"))
        press(button("Done"))
        waitFor(text("17:40"))
        assertEquals(listOf(montreal, makkah), AppFixture.settings().places)
    }

    @Test
    fun savingAnUntouchedPlaceChangesNothing() {
        open()
        tab("Places")
        press(button("Edit"))
        waitFor(button("Save place"))
        press(button("Save place"))
        waitGone(button("Save place"))
        assertEquals(listOf(montreal, makkah), AppFixture.settings().places)
    }

    @Test
    fun everyPlaceOptionIsEditableAndSaved() {
        open()
        tab("Places")
        press(button("Edit"))
        type("Place name", "Home")
        pick("Hanafi", "Standard")
        pick("One seventh", "Middle of night")
        listOf(20f, 3f, 8f, 1f, 25f).forEachIndexed { i, value -> slide(i, value) }
        toggle("Asr")
        toggle("Fajr")
        pick("Fajr", "Provider Imsak")
        slide(5, 50f)
        slide(6, 12f)
        press(button("Save place"))
        waitGone(button("Save place"))
        assertSaved(
            montreal.copy(
                name = "Home",
                school = 0,
                highLatitude = 1,
                sunriseMinutes = 20,
                noonMinutes = 3,
                sunsetMinutes = 8,
                ramadanShift = 1,
                prayerMinutes = 25,
                enabledPrayers = setOf("Dhuhr", "Asr", "Maghrib", "Isha"),
                sehriUsesImsak = true,
                sehriMinutes = 50,
                iftarMinutes = 12,
            )
        )
    }

    @Test
    fun remindersCanBeTurnedOff() {
        open()
        tab("Places")
        press(button("Edit"))
        toggle("Prayer reminders")
        toggle("Before Sehri cutoff")
        toggle("Before Iftar")
        waitFor(text("Notifications"))
        waitFor(button("Notification sound & vibration"))
        press(button("Save place"))
        waitGone(button("Save place"))
        assertSaved(montreal.copy(reminders = false, sehriReminder = false, iftarReminder = false))
    }

    @Test
    fun cancellingAnEditKeepsTheOldPlace() {
        open()
        tab("Places")
        press(button("Edit"))
        type("Place name", "Somewhere else")
        press((hasText("Cancel") or hasContentDescription("Cancel")) and hasClickAction())
        waitGone(button("Save place"))
        assertEquals(listOf(montreal, makkah), AppFixture.settings().places)
    }

    @Test
    fun manualPlaceIsValidatedThenAdded() {
        AppFixture.reset(Settings())
        open()
        press(button("Add your first place"))
        press(button("Add a place"))
        press(button("Enter coordinates manually"))
        type("Place name", "Cabin")
        type("Latitude", "95")
        type("Longitude", "-74.5")
        press(button("Save place"))
        waitFor(text("Check latitude and longitude"))
        assertTrue(AppFixture.settings().places.isEmpty())
        type("Latitude", "46.25")
        type("IANA timezone", "America/Nowhere")
        press(button("Save place"))
        assertTrue(AppFixture.settings().places.isEmpty())
        type("IANA timezone", "America/Toronto")
        press(button("Save place"))
        waitForSettings { it.places.size == 1 }
        val saved = AppFixture.settings().places.single()
        assertEquals(
            Place(
                id = saved.id,
                name = "Cabin",
                latitude = 46.25,
                longitude = -74.5,
                timezone = "America/Toronto",
            ),
            saved,
        )
    }

    @Test
    fun myQuranStillNeedsAChosenCity() {
        AppFixture.reset(Settings())
        open()
        tab("Places")
        press(button("Add a place"))
        pick("Aladhan · worldwide", "MyQuran · Indonesia")
        waitFor(text("Indonesia only"))
        press(button("Enter coordinates manually").takeIf { it.exists() } ?: text("Search city"))
        press(button("Save place"))
        assertTrue(AppFixture.settings().places.isEmpty())
    }

    /** Version 0.1.5 reset reminders and added a duplicate place here. */
    @Test
    fun switchingProviderBackAndForthKeepsReminders() {
        open()
        tab("Places")
        press(button("Edit"))
        pick("Aladhan · worldwide", "MyQuran · Indonesia")
        press(button("Save place"))
        waitFor(text("Search and choose a MyQuran city"))
        pick("MyQuran · Indonesia", "Aladhan · worldwide")
        press(button("Save place"))
        waitGone(button("Save place"))
        assertEquals(listOf(montreal, makkah), AppFixture.settings().places)
    }

    @Test
    fun placesReorderAndAskBeforeRemoving() {
        open()
        tab("Places")
        press(icon("Move ${makkah.name} up"))
        waitForSettings { it.places.map { p -> p.id } == listOf("makkah", "montreal") }
        press(icon("Remove ${makkah.name}"))
        waitFor(text("Its reminder schedules will also be removed"))
        press(button("Cancel"))
        assertEquals(2, AppFixture.settings().places.size)
        press(icon("Remove ${makkah.name}"))
        press(button("Remove"))
        waitForSettings { it.places == listOf(montreal) }
    }

    @Test
    fun qiblaPreviewsASavedPlaceWithoutLocation() {
        open()
        tab("Qibla")
        // The test device has no compass.
        waitFor(text("Location needed") or text("Compass sensor unavailable"))
        waitFor(button("Use current location"))
        press(text("Choose a saved place") and hasClickAction())
        press(text(montreal.name) and hasClickAction())
        waitFor(text("Bearing preview"))
        waitFor(text("${Math.round(bearingToKaaba(montreal.latitude, montreal.longitude)!!)}°"))
        waitFor(text("true north"))
    }

    @Test
    fun settingsSavedByVersion015StillLoad() {
        val json =
            """{"id":"a","name":"A","lat":1.5,"lon":2.5,"tz":"UTC","provider":"MYQURAN","method":7,"school":1,"high":1,"cityId":"1301","offsets":"1,2,3,4,5,6,7,8,9","sunrise":1,"noon":2,"sunset":3,"reminders":true,"lead":4,"enabled":["Asr"],"sehri":true,"iftar":true,"sehriLead":5,"iftarLead":6,"imsak":true,"shift":-1}"""
        val expected =
            Place(
                "a",
                "A",
                1.5,
                2.5,
                "UTC",
                Provider.MYQURAN,
                7,
                1,
                1,
                "1301",
                "1,2,3,4,5,6,7,8,9",
                1,
                2,
                3,
                true,
                4,
                setOf("Asr"),
                true,
                true,
                5,
                6,
                true,
                -1,
            )
        assertEquals(expected, placeFromJson(org.json.JSONObject(json)))
        // Scheduled alarms carry this JSON and are ignored if it no longer matches.
        fun fields(j: org.json.JSONObject) =
            j.keys().asSequence().associateWith { j.get(it).toString() }
        assertEquals(fields(org.json.JSONObject(json)), fields(expected.toJson()))
    }
}
