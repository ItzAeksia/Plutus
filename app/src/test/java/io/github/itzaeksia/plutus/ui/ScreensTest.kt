package io.github.itzaeksia.plutus.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.itzaeksia.plutus.Screen
import io.github.itzaeksia.plutus.data.ReadingFont
import io.github.itzaeksia.plutus.data.Settings
import io.github.itzaeksia.plutus.model.Balance
import io.github.itzaeksia.plutus.model.Category
import io.github.itzaeksia.plutus.model.Change
import io.github.itzaeksia.plutus.model.Draft
import io.github.itzaeksia.plutus.model.Event
import io.github.itzaeksia.plutus.model.EventType
import io.github.itzaeksia.plutus.model.HolidayRegion
import io.github.itzaeksia.plutus.model.Income
import io.github.itzaeksia.plutus.model.IncomeDraft
import io.github.itzaeksia.plutus.model.IncomeWithChanges
import io.github.itzaeksia.plutus.model.Item
import io.github.itzaeksia.plutus.model.ItemWithEvents
import io.github.itzaeksia.plutus.model.Kind
import io.github.itzaeksia.plutus.model.Repeat
import io.github.itzaeksia.plutus.model.RepeatUnit
import io.github.itzaeksia.plutus.model.Schedule
import io.github.itzaeksia.plutus.model.ScheduleDraft
import io.github.itzaeksia.plutus.model.ScheduleType
import io.github.itzaeksia.plutus.model.Status
import io.github.itzaeksia.plutus.model.WeekendRule
import io.github.itzaeksia.plutus.theme.LocalShades
import io.github.itzaeksia.plutus.theme.Palette
import io.github.itzaeksia.plutus.theme.PlutusTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Uses the real screens with made-up entries, and saves a picture of each to build/screens. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, qualifiers = "w411dp-h891dp-xhdpi")
class ScreensTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val today = LocalDate.parse("2027-01-14")
    private val england = HolidayRegion.ENGLAND_WALES

    private fun entry(id: Long, name: String, pence: Long, date: String, category: Category, repeat: Repeat = Repeat.MONTHLY, kind: Kind = Kind.SUBSCRIPTION, currency: String = "GBP", status: Status = Status.ACTIVE) =
        ItemWithEvents(
            Item(
                id, name, kind, pence, currency, category, Schedule(repeatUnit = repeat.unit, repeatEvery = repeat.every, anchor = LocalDate.parse(date)), paymentMethod = "Monzo card",
                cancelLink = "https://example.com/cancel", notes = "Shared with the flat", status = status,
            ),
            listOfNotNull(
                Event(id * 10, id, EventType.ADDED, LocalDate.parse("2026-06-02")),
                if (status == Status.PAUSED) Event(id * 10 + 1, id, EventType.PAUSED, LocalDate.parse("2026-12-20")) else null,
            ),
        )

    private val sample = listOf(
        entry(1, "Rent", 82_500, "2027-01-01", Category.HOUSING, kind = Kind.BILL),
        entry(2, "Council tax", 14_200, "2027-01-15", Category.COUNCIL_TAX, kind = Kind.BILL),
        entry(3, "Octopus Energy", 9_640, "2027-01-20", Category.ENERGY, kind = Kind.BILL),
        entry(4, "Virgin Media", 3_800, "2027-01-17", Category.PHONE_INTERNET, kind = Kind.BILL),
        entry(5, "Netflix", 1_299, "2027-01-14", Category.TV),
        entry(6, "Spotify", 1_199, "2027-01-26", Category.MUSIC),
        entry(7, "PureGym", 2_499, "2027-01-08", Category.FITNESS, status = Status.PAUSED),
        entry(8, "Car insurance", 48_000, "2027-03-09", Category.INSURANCE, Repeat.YEARLY, Kind.BILL),
    )

    private fun show(palette: Palette, settings: Settings = Settings(), content: @Composable () -> Unit) {
        compose.setContent {
            PlutusTheme(settings, palette) { Box(Modifier.fillMaxSize().background(LocalShades.current.bg)) { content() } }
        }
        compose.waitForIdle()
    }

    private fun shoot(name: String) {
        compose.waitForIdle()
        val view = compose.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { view.draw(Canvas(bitmap)) }
        File("build/screens").apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Composable
    private fun Home(items: List<ItemWithEvents>, incomes: List<IncomeWithChanges> = emptyList(), onBalance: (Balance?) -> Unit = {}) =
        Tabs(Screen.Home, {}, {}) { HomeScreen(items, incomes, null, today, "GBP", england, it, {}, {}, {}, {}, {}, onBalance) }

    @Test
    fun `home shows this month and what's next`() {
        show(Palette.NIGHT) { Home(sample) }
        shoot("home")
        compose.onNodeWithText("Coming up").assertIsDisplayed()
        // Rent has gone; council tax, energy, internet, Netflix and Spotify haven't. The gym is paused.
        compose.onNodeWithContentDescription("Going out in January, £1,126.38. £301.38 still to leave.").assertIsDisplayed()
    }

    @Test
    fun `home in a light theme with two currencies`() {
        show(Palette.LIGHT) { Home(sample.drop(4) + entry(9, "GitHub", 400, "2027-01-22", Category.SOFTWARE, currency = "USD")) }
        shoot("home-light")
        compose.onNodeWithContentDescription("Going out in January, $4.00. $4.00 still to leave.").assertExists()
    }

    @Test
    fun `an empty app explains itself`() {
        var added = false
        show(Palette.NIGHT) { Tabs(Screen.Home, {}, {}) { HomeScreen(emptyList(), emptyList(), null, today, "GBP", england, it, {}, { added = true }, {}, {}, {}, {}) } }
        shoot("empty")
        compose.onNodeWithText("Add the first one").performClick()
        assertEquals(true, added)
    }

    @Test
    fun `the list filters`() {
        show(Palette.POSEIDON) { Tabs(Screen.Everything, {}, {}) { ListScreen(sample, today, england, it, {}, {}) } }
        shoot("list")
        compose.onNodeWithText("PureGym").assertDoesNotExist()
        compose.onNodeWithText("Paused 1").performScrollTo().performClick().assertIsSelected()
        compose.onNodeWithText("PureGym").assertIsDisplayed()
        compose.onNodeWithText("Rent").assertDoesNotExist()
    }

    @Test
    fun `details show dates, cost and history`() {
        var change: Change? = null
        show(Palette.PERSEPHONE) { DetailScreen(sample[4], today, england, {}, {}, {}, {}, {}, {}, { change = it }, {}) }
        shoot("detail")
        compose.onNodeWithText("£155.88 a year").assertIsDisplayed()
        compose.onNodeWithText("Sun 14 Feb").performScrollTo().performClick()
        compose.onNode(hasText("Amount") and hasSetTextAction()).performTextReplacement("0")
        compose.onNodeWithText("Save").performClick()
        assertEquals(Change(itemId = 5, nominal = LocalDate.parse("2027-02-14"), date = LocalDate.parse("2027-02-14"), amount = 0), change)
        compose.onNodeWithText("Delete").performScrollTo().performClick()
        compose.onNodeWithText("Delete Netflix?").assertIsDisplayed()
    }

    @Test
    fun `filling in the form gives a valid item`() {
        var draft by mutableStateOf(Draft(schedule = ScheduleDraft(date = today)))
        var saved: Item? = null
        show(Palette.NIGHT) { EditScreen(draft, true, today, england, listOf("Monzo card"), { draft = it }, { saved = draft.toItem(null) }, {}) }
        compose.onNodeWithText("Save").performClick()
        assertTrue(compose.onAllNodesWithText("Enter the amount").fetchSemanticsNodes().isNotEmpty())
        assertEquals(null, saved)
        compose.onNode(hasText("Name") and hasSetTextAction()).performTextInput("Netf")
        compose.onNodeWithText("Netflix").performClick()
        compose.onNode(hasText("Amount") and hasSetTextAction()).performTextInput("12.99")
        compose.onNodeWithText("Every 4 weeks").performClick()
        shoot("add")
        compose.onNodeWithText("£168.87 a year").assertExists()
        compose.onNodeWithText("Save").performClick()
        val item = assertNotNull(saved)
        assertEquals(listOf<Any>("Netflix", 1299L, Category.TV, Repeat.FOUR_WEEKLY), listOf(item.name, item.amount, item.category, item.schedule.repeat))
    }

    private val pay = listOf(
        IncomeWithChanges(Income(1, "Shop", 142_050, schedule = Schedule(repeatUnit = RepeatUnit.WEEK, repeatEvery = 4, anchor = LocalDate.parse("2027-01-08")), isMain = true), emptyList()),
        IncomeWithChanges(
            Income(2, "School", 38_000, schedule = Schedule(anchor = LocalDate.parse("2027-01-25"), weekend = WeekendRule.BEFORE)),
            listOf(Change(9, incomeId = 2, nominal = LocalDate.parse("2027-02-25"), date = LocalDate.parse("2027-02-25"), amount = 0)),
        ),
    )

    @Test
    fun `home leads with payday once pay is added`() {
        var balance: Balance? = null
        show(Palette.NIGHT) { Home(sample, pay, { balance = it }) }
        shoot("payday")
        // Netflix, council tax, internet and energy go before the 25th.
        compose.onNodeWithContentDescription("Leaving before payday, £289.39. Next payday School, In 11 days, Mon 25 Jan.").assertIsDisplayed()
        // 1,420.50 + 380, less those, Spotify and February's rent.
        compose.onNodeWithText("£674.12").performClick()
        compose.onNode(hasText("Balance in GBP") and hasSetTextAction()).performTextInput("-20.50")
        compose.onNodeWithText("Save").performClick()
        assertEquals(Balance(amount = -2050, currency = "GBP", date = today), balance)
    }

    @Test
    fun `the pay page lists each source and changes one payday`() {
        var main = 0L
        var change: Change? = null
        show(Palette.ODIN) { PayScreen(pay, today, england, {}, {}, {}, { main = it }, { change = it }, {}) }
        shoot("pay")
        compose.onNodeWithText("Make this my main pay").performScrollTo().performClick()
        assertEquals(2, main)
        compose.onNodeWithText("Fri 5 Feb").performScrollTo().performClick()
        compose.onNodeWithText("Only this one changes. The rest stay as they are.").assertIsDisplayed()
        compose.onNodeWithText("Save").performClick()
        assertEquals(Change(incomeId = 1, nominal = LocalDate.parse("2027-02-05"), date = LocalDate.parse("2027-02-05")), change)
    }

    @Test
    fun `every kind of pay schedule can be set up`() {
        var draft by mutableStateOf(IncomeDraft(schedule = ScheduleDraft(date = today, weekend = WeekendRule.BEFORE)))
        var saved: Income? = null
        show(Palette.NIGHT) { EditPayScreen(draft, true, today, england, false, { draft = it }, { saved = draft.toIncome(null) }, {}, {}) }
        compose.onNode(hasText("Where it's from") and hasSetTextAction()).performTextInput("School")
        compose.onNodeWithText("More ways").performScrollTo().performClick()
        val ways = mapOf(
            "Last working day" to ScheduleType.LAST_WORKING_DAY, "Last day of the month" to ScheduleType.LAST_DAY,
            "Working days before the end" to ScheduleType.BEFORE_END, "Twice a month" to ScheduleType.TWICE,
            "Irregular" to ScheduleType.TYPED, "A weekday, like last Friday" to ScheduleType.WEEKDAY,
        )
        for ((label, type) in ways) {
            compose.onNodeWithText(label).performScrollTo().performClick()
            compose.onNodeWithText("Save").performClick()
            assertEquals(type, saved?.schedule?.type)
        }
        compose.onNodeWithText("Second").performScrollTo().performClick()
        compose.onNodeWithText("Tuesday").performScrollTo().performClick()
        compose.onNodeWithText("Skip some months").performScrollTo().performClick()
        compose.onNodeWithText("Feb").performScrollTo().performClick()
        shoot("add-pay")
        compose.onNodeWithText("Tue 9 Mar,  Tue 13 Apr,  Tue 11 May").assertExists()
        compose.onNodeWithText("Save").performClick()
        assertEquals(listOf(2, 2, 2), saved!!.schedule.let { listOf(it.nth, it.weekday, it.skipMonths) })
        assertEquals(null, saved!!.amount)
    }

    @Test
    fun `settings open the look and pay pages`() {
        val opened = mutableListOf<String>()
        var settings by mutableStateOf(Settings())
        show(Palette.NIGHT) { SettingsScreen(settings, pay, { settings = it(settings) }, {}, { opened += "look" }, { opened += "pay" }, {}) }
        shoot("settings")
        compose.onNodeWithText("Night and Light, phone font").performClick()
        compose.onNodeWithText("Shop, School").performClick()
        assertEquals(listOf("look", "pay"), opened)
        compose.onNodeWithText("Scotland").performScrollTo().performClick()
        assertEquals(HolidayRegion.SCOTLAND, settings.region)
    }

    @Test
    fun `dark themes sit under dark and light under light`() {
        var settings by mutableStateOf(Settings())
        compose.setContent {
            PlutusTheme(settings, settings.palette(true)) {
                Box(Modifier.fillMaxSize().background(LocalShades.current.bg)) { LookScreen(settings, { settings = it(settings) }, {}) }
            }
        }
        shoot("look")
        // Finding exactly one of each also proves none is listed twice.
        for (palette in Palette.entries) {
            compose.onNodeWithContentDescription("${palette.label}. ${palette.feel}").performScrollTo().performClick()
            compose.waitForIdle()
            assertEquals(palette, settings.palette(palette.dark))
        }
        compose.onNodeWithText("Match my phone").performScrollTo().performClick()
        for (palette in Palette.entries) {
            compose.onNodeWithContentDescription("${palette.label}. ${palette.feel}").performScrollTo().performClick()
            compose.waitForIdle()
            assertEquals(palette, settings.palette(false))
        }
        compose.onNodeWithText("Atkinson Hyperlegible").performScrollTo().performClick()
        assertEquals(ReadingFont.ATKINSON, settings.font)
    }

    @Test
    fun `large text and long names still fit`() {
        val long = entry(20, "The Extremely Long Named Subscription Company of Great Britain", 123_456_789, "2027-01-15", Category.SHOPPING, Repeat.FOUR_WEEKLY)
        show(Palette.SEPIA, Settings(textScale = 1.6f, font = ReadingFont.LITERATA)) { Home(listOf(long) + sample, pay) }
        shoot("large-text")
    }

    @Test
    fun `the locked data screen asks before deleting`() {
        var wiped = false
        show(Palette.HADES) { UnreadableScreen({}, { wiped = true }) }
        shoot("locked")
        compose.onNodeWithText("Delete everything and start again").performClick()
        assertEquals(false, wiped)
        compose.onNodeWithText("Delete everything").performClick()
        assertEquals(true, wiped)
    }
}
