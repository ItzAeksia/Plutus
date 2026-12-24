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
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.itzaeksia.plutus.Screen
import io.github.itzaeksia.plutus.data.ReadingFont
import io.github.itzaeksia.plutus.data.Settings
import io.github.itzaeksia.plutus.model.Adding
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
import io.github.itzaeksia.plutus.model.Paid
import io.github.itzaeksia.plutus.model.PayCard
import io.github.itzaeksia.plutus.model.Photo
import io.github.itzaeksia.plutus.model.Price
import io.github.itzaeksia.plutus.model.Repeat
import io.github.itzaeksia.plutus.model.RepeatUnit
import io.github.itzaeksia.plutus.model.Schedule
import io.github.itzaeksia.plutus.model.ScheduleDraft
import io.github.itzaeksia.plutus.model.ScheduleType
import io.github.itzaeksia.plutus.model.Spending
import io.github.itzaeksia.plutus.model.SpendingDraft
import io.github.itzaeksia.plutus.model.SpendingWithPhotos
import io.github.itzaeksia.plutus.model.Status
import io.github.itzaeksia.plutus.model.WeekendRule
import io.github.itzaeksia.plutus.money.Money
import io.github.itzaeksia.plutus.remind.Health
import io.github.itzaeksia.plutus.theme.LocalShades
import io.github.itzaeksia.plutus.theme.Palette
import io.github.itzaeksia.plutus.theme.PlutusTheme
import io.github.itzaeksia.plutus.bank.BankFile
import io.github.itzaeksia.plutus.bank.Columns
import io.github.itzaeksia.plutus.bank.Found
import io.github.itzaeksia.plutus.bank.findRepeats
import io.github.itzaeksia.plutus.model.DayEntry
import io.github.itzaeksia.plutus.model.widgetState
import io.github.itzaeksia.plutus.widget.PlutusWidget
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import java.io.File
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Uses the real screens with made-up entries, and saves a picture of each to build/screens. Pop-ups with a
 * text box never settle here, so DialogsTest covers those on an emulator.
 */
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
    private fun Home(items: List<ItemWithEvents>, incomes: List<IncomeWithChanges> = emptyList()) =
        Tabs(Screen.Home, {}, {}) { HomeScreen(items, incomes, null, today, "GBP", england, it, {}, {}, {}, {}, {}, {}) }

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
        show(Palette.PERSEPHONE) { DetailScreen(sample[4], today, england, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, { _, _ -> }) }
        shoot("detail")
        compose.onNodeWithText("£155.88 a year").assertIsDisplayed()
        compose.onNodeWithText("Sun 14 Feb").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Delete").performScrollTo().performClick()
        compose.onNodeWithText("Delete Netflix?").assertIsDisplayed()
    }

    @Test
    fun `filling in the form gives a valid item`() {
        var tab: Adding? = null
        var draft by mutableStateOf(Draft(schedule = ScheduleDraft(date = today)))
        var saved: Item? = null
        show(Palette.NIGHT) { EditScreen(draft, true, today, england, listOf("Monzo card"), { draft = it }, { saved = draft.toItem(null) }, {}, { tab = it }) }
        compose.onNodeWithText("Income").performClick()
        assertEquals(Adding.INCOME, tab)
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
        show(Palette.NIGHT) { Home(sample, pay) }
        shoot("payday")
        // Netflix, council tax, internet and energy go before the 25th.
        compose.onNodeWithContentDescription("Leaving before payday, £289.39.").assertIsDisplayed()
        // Both sources are listed, and there's an obvious way in.
        compose.onNodeWithText("Fri 5 Feb").assertIsDisplayed()
        compose.onNodeWithText("Mon 25 Jan").assertIsDisplayed()
        compose.onNodeWithText("Manage income").assertIsDisplayed()
        // 1,420.50 + 380, less those, Spotify and February's rent.
        compose.onNodeWithText("£674.12").assertIsDisplayed()
    }

    @Test
    fun `the pay page lists each source and picks the main one`() {
        var main = 0L
        show(Palette.ODIN) { PayScreen(pay, today, england, {}, {}, {}, { main = it }, {}, {}) }
        shoot("pay")
        compose.onNodeWithText("Make this my main income").performScrollTo().performClick()
        assertEquals(2, main)
        compose.onNodeWithText("Changed, nothing this time").assertExists()
    }

    @Test
    fun `every kind of pay schedule can be set up`() {
        var draft by mutableStateOf(IncomeDraft(schedule = ScheduleDraft(date = today, weekend = WeekendRule.BEFORE)))
        var saved: Income? = null
        show(Palette.NIGHT) { EditPayScreen(draft, true, today, england, false, { draft = it }, { saved = draft.toIncome(null) }, {}, {}, {}) }
        shoot("add-income")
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
        shoot("add-income-dates")
        compose.onNodeWithText("Tue 9 Mar,  Tue 13 Apr,  Tue 11 May").assertExists()
        compose.onNodeWithText("Save").performClick()
        assertEquals(listOf(2, 2, 2), saved!!.schedule.let { listOf(it.nth, it.weekday, it.skipMonths) })
        assertEquals(null, saved!!.amount)
    }

    @Test
    fun `settings open the look and pay pages`() {
        val opened = mutableListOf<String>()
        var settings by mutableStateOf(Settings())
        show(Palette.NIGHT) { SettingsScreen(settings, pay, { settings = it(settings) }, {}, { opened += "look" }, { opened += "pay" }, { opened += "reminders" }, { opened += "cards" }, true, {}) }
        shoot("settings")
        compose.onNodeWithText("Night and Light, phone font").performClick()
        compose.onNodeWithText("Shop, School").performClick()
        compose.onNodeWithText("The day before at 09:00").performClick()
        compose.onNodeWithText("Cards").performClick()
        assertEquals(listOf("look", "pay", "reminders", "cards"), opened)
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

    private val broadband = entry(30, "Virgin Media", 3_800, "2027-01-17", Category.PHONE_INTERNET, kind = Kind.BILL).let {
        it.copy(item = it.item.copy(contractEnds = LocalDate.parse("2027-02-28")), prices = listOf(Price(1, 30, LocalDate.parse("2027-04-01"), 4_150)), paid = listOf(Paid(30, LocalDate.parse("2027-01-17"), 1)))
    }
    private val trial = entry(31, "Disney+", 899, "2027-01-19", Category.TV).let {
        it.copy(item = it.item.copy(trialEnds = LocalDate.parse("2027-01-18"), schedule = it.item.schedule.copy(startsOnAnchor = true)))
    }
    private val monzo = PayCard(1, "Monzo card", LocalDate.parse("2027-02-28"))

    @Test
    fun `home warns about trials, contracts and cards`() {
        var opened = 0L
        show(Palette.NIGHT) {
            Tabs(Screen.Home, {}, {}) {
                HomeScreen(listOf(trial, broadband, sample[5]), pay, null, today, "GBP", england, it, { id -> opened = id }, {}, {}, {}, {}, {}, listOf(monzo), {}, offerReminders = true)
            }
        }
        shoot("deadlines")
        compose.onNodeWithText("Turn on reminders").assertExists()
        compose.onNodeWithText("Free trial: cancel by Mon 18 Jan").performScrollTo().performClick()
        assertEquals(31, opened)
        compose.onNodeWithText("Upgrade from Fri 29 Jan, or tell them by then if you're leaving").assertExists()
    }

    @Test
    fun `details show a contract's dates, a coming price and a paid tick`() {
        var removed: Price? = null
        show(Palette.NIGHT) { DetailScreen(broadband, today, england, {}, {}, {}, {}, {}, {}, {}, {}, {}, { removed = it }, { _, _ -> }) }
        shoot("contract")
        compose.onNodeWithText("Leaving? Tell them by").performScrollTo().assertIsDisplayed()
        assertEquals(2, compose.onAllNodesWithText("Fri 29 Jan").fetchSemanticsNodes().size)
        compose.onNodeWithText("Paid").assertExists()
        compose.onNodeWithContentDescription("Remove this price change").performScrollTo().performClick()
        assertEquals(4_150L, removed?.amount)
    }

    @Test
    fun `a trial and contract can be set up on the form`() {
        var draft by mutableStateOf(Draft(name = "Disney+", amount = "8.99", schedule = ScheduleDraft(date = today)))
        show(Palette.NIGHT) { EditScreen(draft, true, today, england, emptyList(), { draft = it }, {}, {}, {}, exactAllowed = false) }
        compose.onNodeWithText("It's a free trial").performScrollTo().performClick()
        assertEquals(LocalDate.parse("2027-01-21"), draft.trialEnds)
        assertEquals(LocalDate.parse("2027-01-22"), draft.toItem(null)?.schedule?.anchor)
        compose.onNodeWithText("Allow the alarm to be on time").assertExists()
        compose.onNodeWithText("It has a contract").performScrollTo().performClick()
        compose.onNodeWithText("Pick days").performScrollTo().performClick()
        compose.onNodeWithText("A week").performScrollTo().performClick()
        shoot("extras")
        assertEquals("7,1", draft.remind)
        assertEquals(LocalDate.parse("2027-12-15"), draft.toItem(null)?.noticeBy)
    }

    @Test
    fun `a changed price asks when it started`() {
        val answers = mutableListOf<Boolean>()
        var draft by mutableStateOf(Draft.from(sample[4], today, england))
        show(Palette.NIGHT) { EditScreen(draft, true, today, england, emptyList(), { draft = it }, { answers += it }, {}, {}, priceNow = Money(1_299)) }
        compose.onNodeWithText("Save").performClick()
        draft = draft.copy(amount = "14.99")
        compose.onNodeWithText("Save").performClick()
        compose.onNodeWithText("From today").performClick()
        compose.onNodeWithText("Save").performClick()
        compose.onNodeWithText("It was always this").performClick()
        assertEquals(listOf(false, true, false), answers)
    }

    @Test
    fun `the reminders page says what needs fixing`() {
        var settings by mutableStateOf(Settings())
        val fixed = mutableListOf<String>()
        val fixes = Fixes({ fixed += "notifications" }, { fixed += "exact" }, { fixed += "battery" })
        show(Palette.NIGHT) { RemindersScreen(settings, Health(false, false, false), fixes, { settings = it(settings) }, {}, { fixed += "test" }, { fixed += "loud" }) }
        shoot("reminders")
        for (label in listOf("Allow notifications", "Allow exact alarms", "Open app settings", "Send one in a minute", "Sound the trial alarm now")) compose.onNodeWithText(label).performScrollTo().performClick()
        assertEquals(listOf("notifications", "exact", "battery", "test", "loud"), fixed)
        compose.onNodeWithText("3 days").performScrollTo().performClick()
        assertEquals("3,1", settings.remind)
    }

    @Test
    fun `the cards page lists what will fail`() {
        show(Palette.NIGHT) { CardsScreen(listOf(monzo), sample, today, england, {}, {}, {}, {}) }
        shoot("cards")
        compose.onNodeWithText("Runs out at the end of February 2027").assertIsDisplayed()
        compose.onNodeWithText("Netflix").performScrollTo().assertIsDisplayed()
        // The gym is paused, so it won't be charged.
        compose.onNodeWithText("PureGym").assertDoesNotExist()
        assertEquals(LocalDate.parse("2028-02-29"), cardExpiry("2", "28"))
        for ((month, year) in listOf("13" to "28", "" to "28", "2" to "", "2" to "1999")) assertEquals(null, cardExpiry(month, year))
    }

    private val bought = listOf(
        SpendingWithPhotos(Spending(1, "Tesco", 4_083, category = Category.GROCERIES, date = today, addedAt = 1), listOf(Photo("x", ByteArray(1)))),
        SpendingWithPhotos(Spending(2, "Greggs", 355, category = Category.EATING_OUT, date = LocalDate.parse("2027-01-12"), addedAt = 1)),
        SpendingWithPhotos(Spending(3, "Sports Direct", 495, category = Category.CLOTHES, date = LocalDate.parse("2026-12-30"), addedAt = 1)),
    )

    /** A made-up receipt, drawn rather than photographed. */
    private fun drawing(): Bitmap = Bitmap.createBitmap(500, 900, Bitmap.Config.ARGB_8888).also { bitmap ->
        val canvas = Canvas(bitmap).apply { drawColor(android.graphics.Color.WHITE) }
        val ink = android.graphics.Paint().apply { color = android.graphics.Color.BLACK; textSize = 30f; typeface = android.graphics.Typeface.MONOSPACE; isAntiAlias = true }
        listOf("CORNER SHOP", "", "Milk          1.20", "Bread         1.05", "Coffee        3.40", "", "TOTAL         5.65", "CARD          5.65", "", "14/01/27 14:32").forEachIndexed { i, line -> canvas.drawText(line, 60f, 110f + i * 60, ink) }
    }

    @Test
    fun `a receipt shows the photo beside what was read`() {
        var draft by mutableStateOf(
            SpendingDraft(date = today, shop = "Corner Shop", amount = "5.65", category = Category.GROCERIES, photos = listOf(Photo("x", ByteArray(1))), unsure = setOf(SpendingDraft.Part.AMOUNT)),
        )
        var saves = 0
        val picture = drawing()
        show(Palette.NIGHT) {
            ReceiptScreen(draft, true, Reading.IDLE, today, bought.map { it.spending }, listOf("Monzo card"), { picture }, { draft = it }, {}, {}, { saves++ }, {}, {}, {})
        }
        shoot("receipt")
        compose.onNodeWithText("Check the total against the photo.").assertIsDisplayed()
        compose.onNodeWithText("It's right, save it").performClick()
        assertEquals(1, saves)
        compose.onNode(hasText("Total") and hasSetTextAction()).performTextInput("0")
        assertEquals(emptySet(), draft.unsure)
        compose.onNodeWithText("Save").assertExists()
    }

    @Test
    fun `a receipt can be snapped, chosen or typed`() {
        val pressed = mutableListOf<String>()
        var draft by mutableStateOf(SpendingDraft(date = today))
        show(Palette.NIGHT) {
            ReceiptScreen(draft, false, Reading.IDLE, today, bought.map { it.spending }, emptyList(), { null }, { draft = it }, { pressed += "snap" }, { pressed += "choose" }, {}, {}, {}, { pressed += it.label })
        }
        shoot("receipt-new")
        for (label in listOf("Take a photo", "Choose a photo", "Bill")) compose.onNodeWithText(label).performClick()
        assertEquals(listOf("snap", "choose", "Bill"), pressed)
        compose.onNode(hasText("Shop") and hasSetTextAction()).performTextInput("Tesco")
        compose.onNode(hasText("Total") and hasSetTextAction()).performTextInput("40.83")
        assertEquals(Category.GROCERIES, draft.category)
        compose.onNodeWithText("You already have Tesco for this amount on Thu 14 Jan. Is it the same receipt?").assertExists()
    }

    @Test
    fun `spending is listed by month and comes off what's left`() {
        show(Palette.NIGHT) { SpendingScreen(bought, today, "GBP", {}, {}, {}, pay) }
        shoot("spending")
        compose.onNodeWithText("January 2027").assertIsDisplayed()
        // The pay period and the month both add up to it.
        compose.onAllNodesWithText("£44.38").assertCountEquals(2)
        compose.onNodeWithText("Next payday you'll see how this compares.").assertIsDisplayed()
        compose.onNodeWithText("December 2026").assertIsDisplayed()
    }

    @Test
    fun `spending compares pay periods and shows refunds`() {
        val more = bought + listOf(
            SpendingWithPhotos(Spending(4, "Asda", 6_000, category = Category.GROCERIES, date = LocalDate.parse("2026-12-12"), addedAt = 1)),
            SpendingWithPhotos(Spending(5, "Greggs", 100, category = Category.EATING_OUT, date = today, addedAt = 1, refund = true, refundOf = 2)),
        )
        show(Palette.NIGHT) { SpendingScreen(more, today, "GBP", {}, {}, {}, pay) }
        shoot("spending-compare")
        compose.onNodeWithText("£16.62 less than by day 7 last time").assertIsDisplayed()
        compose.onNodeWithText("+£1.00").performScrollTo().assertExists()
        compose.onNodeWithText("Refund, today").assertExists()
    }

    @Test
    fun `savings show what cancelling did and could do`() {
        val gone = entry(9, "Disney+", 899, "2026-01-05", Category.TV, status = Status.CANCELLED).let { it.copy(events = it.events + Event(91, 9, EventType.CANCELLED, LocalDate.parse("2026-10-01"))) }
        val phone = sample[3].let { it.copy(item = it.item.copy(contractEnds = LocalDate.parse("2027-08-01"))) }
        val all = listOf(gone, phone) + sample.filter { it.item.id != 4L }
        show(Palette.NIGHT) { SavingsScreen(all, pay, today, "GBP", england, {}, {}) }
        compose.onAllNodesWithText("£35.96").assertCountEquals(2)
        compose.onNodeWithText("Netflix").performClick()
        compose.onNodeWithText("Spotify").performClick()
        shoot("savings")
        compose.onNodeWithText("£299.76 a year").assertIsDisplayed()
        compose.onNodeWithText("£24.98 a month, and £12.99 before you're next paid").assertIsDisplayed()
        compose.onNodeWithText("Spotify").performClick()
        compose.onNodeWithText("£155.88 a year").assertIsDisplayed()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("In contract until Sun 1 Aug, so leaving may cost you"))
    }

    @Test
    fun `a bill can be shared`() {
        var draft by mutableStateOf(Draft(name = "Spotify Family", amount = "20", schedule = ScheduleDraft(date = today)))
        show(Palette.NIGHT) { EditScreen(draft, true, today, england, emptyList(), { draft = it }, {}, {}, null) }
        compose.onNodeWithText("Income").assertDoesNotExist()
        compose.onNodeWithText("I share the cost").performScrollTo().performClick()
        compose.onNode(hasText("People, you included") and hasSetTextAction()).performScrollTo().performTextReplacement("4")
        compose.onNodeWithText("Your share is £5.00").assertExists()
        compose.onNodeWithText("£60.00 a year for you").assertExists()
        compose.onNodeWithText("Only my share").performScrollTo().performClick()
        shoot("share")
        val item = draft.toItem(null)!!
        assertEquals(4 to false, item.shareWays to item.paysAll)
    }

    @Test
    fun `a shared bill says what you pay`() {
        val shared = sample[4].let { it.copy(item = it.item.copy(shareWays = 3)) }
        show(Palette.NIGHT) { DetailScreen(shared, today, england, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, { _, _ -> }) }
        shoot("shared")
        compose.onNodeWithText("Your share is £4.33. You pay it all and get the rest back.").assertIsDisplayed()
        compose.onNodeWithText("£51.96 a year for you").assertIsDisplayed()
    }

    @Test
    fun `a receipt can be split and given a return date`() {
        var draft by mutableStateOf(SpendingDraft(date = today, shop = "Tesco", amount = "40", category = Category.GROCERIES))
        show(Palette.NIGHT) { ReceiptScreen(draft, true, Reading.IDLE, today, emptyList(), emptyList(), { null }, { draft = it }, {}, {}, {}, {}, {}, {}) }
        compose.onNodeWithText("Split, return date or refund").performScrollTo().performClick()
        compose.onNodeWithText("Split it").performScrollTo().performClick()
        compose.onNode(hasText("Amount") and hasSetTextAction()).performScrollTo().performTextInput("15")
        compose.onNodeWithText("£25.00 stays under Groceries").assertExists()
        compose.onNodeWithText("28 days").performScrollTo().performClick()
        compose.onNodeWithText("2 years").performScrollTo().performClick()
        shoot("receipt-more")
        assertEquals(null, draft.firstError)
        assertEquals(LocalDate.parse("2027-02-11") to LocalDate.parse("2029-01-14"), draft.lastReturn to draft.warranty)
        assertEquals(1_500L, draft.toSplits().single().amount)
    }

    @Test
    fun `a saved receipt can be refunded or repeated`() {
        val pressed = mutableListOf<String>()
        val part = Spending(8, "Tesco", 1_000, category = Category.GROCERIES, date = today, addedAt = 1, refund = true, refundOf = 1)
        val draft = SpendingDraft.from(bought[0].copy(photos = emptyList()))
        show(Palette.NIGHT) {
            ReceiptScreen(draft, false, Reading.IDLE, today, bought.map { it.spending } + part, emptyList(), { null }, {}, {}, {}, {}, {}, {}, {}, onRefund = { pressed += "refund" }, onRepeat = { pressed += "repeat" })
        }
        shoot("receipt-saved")
        compose.onNodeWithText("£10.00 refunded so far").assertIsDisplayed()
        compose.onNodeWithText("Got a refund").performClick()
        compose.onNodeWithText("Make it repeat").performClick()
        assertEquals(listOf("refund", "repeat"), pressed)
    }

    @Test
    fun `the calendar shows a month and opens a day`() {
        var opened: DayEntry? = null
        show(Palette.NIGHT) { CalendarScreen(sample, pay, listOf(PayCard(1, "Monzo card", LocalDate.parse("2027-01-31"))), bought.map { it.spending }, today, "GBP", england, {}) { opened = it } }
        shoot("calendar")
        compose.onNodeWithText("January 2027").assertIsDisplayed()
        // Netflix goes out and Tesco was bought today.
        compose.onNodeWithText("Netflix").performScrollTo().performClick()
        assertEquals(5L, opened?.itemId)
        compose.onNodeWithContentDescription("Monday 25 January, School").performScrollTo().performClick()
        compose.onNodeWithText("+£380.00").assertExists()
        compose.onNodeWithContentDescription("Month after").performScrollTo().performClick()
        compose.onNodeWithText("February 2027").assertExists()
        compose.onNodeWithText("Today").performClick()
        compose.onNodeWithText("January 2027").assertExists()
    }

    @Test
    fun `a backup needs a password typed twice`() {
        val saved = mutableListOf<Pair<String, Boolean>>()
        show(Palette.NIGHT) { DataScreen(null, null, { password, photos -> saved += password to photos }, {}, {}, {}, {}, {}, {}) }
        shoot("data")
        val save = compose.onNodeWithText("Save a backup")
        compose.onNode(hasText("Password") and hasSetTextAction()).performTextInput("short")
        save.performScrollTo().performClick()
        compose.onNodeWithText("Use at least 8 characters").assertExists()
        compose.onNode(hasText("Password") and hasSetTextAction()).performTextInput(" but longer")
        save.performScrollTo().performClick()
        compose.onNodeWithText("The two don't match").assertExists()
        assertEquals(emptyList(), saved)
        compose.onNode(hasText("Password again") and hasSetTextAction()).performTextInput("short but longer")
        compose.onNodeWithText("Include receipt photos").performScrollTo().performClick()
        save.performScrollTo().performClick()
        assertEquals(1, saved.size)
        assertEquals(false, saved.single().second)
    }

    private fun bankLook(text: String): BankLook {
        val rows = BankFile.rows(text)
        val columns = BankFile.columns(rows)
        val lines = BankFile.lines(rows, columns ?: Columns(0, 1, 2), "GBP")
        val gone = entry(9, "Disney+", 899, "2026-01-05", Category.TV, status = Status.CANCELLED).let { it.copy(events = it.events + Event(91, 9, EventType.CANCELLED, LocalDate.parse("2026-09-01"))) }
        return BankLook(rows, columns ?: Columns(0, 1, 2), columns != null, lines, findRepeats(lines, sample + gone, england))
    }

    @Test
    fun `a bank file lists what repeats and adds what's ticked`() {
        val file = "Date,Description,Amount\n" + (8..12).joinToString("") { month ->
            "05/%1$02d/2026,DISNEYPLUS,-8.99\n10/%1$02d/2026,NETFLIX.COM,-12.99\n12/%1$02d/2026,AMZNPRIME*AB123,-8.99\n15/%1$02d/2026,THAMES WATER,-%2${'$'}d.10\n20/%1$02d/2026,J SMITH SO,-50.00\n".format(month, 30 + month)
        }
        var added = emptyList<Found>()
        show(Palette.NIGHT) { BankScreen(bankLook(file), false, today, {}, {}, { added = it }, {}) }
        compose.onNodeWithText("Already in Plutus: Netflix").assertIsDisplayed()
        compose.onNodeWithText("You marked this cancelled, but it was still charged on Sat 5 Dec 2026").assertIsDisplayed()
        compose.onNodeWithText("Tick the 3 likely ones").performClick()
        shoot("bank")
        compose.onNodeWithText("J Smith").performScrollTo().performClick()
        compose.onNodeWithText("Add 2").performClick()
        assertEquals(setOf("Amazon Prime", "Thames Water"), added.map { it.payee.name }.toSet())
    }

    @Test
    fun `a bank file nobody has seen can be put right`() {
        var columns: Columns? = null
        show(Palette.NIGHT) { BankScreen(bankLook("Wann;Wer;Was\nx;y;z\n"), false, today, {}, { columns = it }, {}, {}) }
        shoot("bank-fix")
        compose.onNodeWithText("Plutus couldn't work this file out. Pick the right columns below.").assertIsDisplayed()
        compose.onNodeWithText("Month comes first").performClick()
        assertEquals(true, columns?.monthFirst)
    }

    @Test
    fun `the lock hides everything`() {
        show(Palette.NIGHT) { LockPage {} }
        shoot("lock")
        compose.onNodeWithText("Unlock").assertIsDisplayed()
    }

    @Test
    fun `the widget draws in the theme's colours, and hides amounts`() {
        val state = widgetState(sample, pay, null, bought.map { it.spending }, today, "GBP", england)
        compose.setContent {
            androidx.compose.foundation.layout.Column {
                for ((palette, hidden) in listOf(Palette.NIGHT to false, Palette.NIGHT to true, Palette.LIGHT to false, Palette.POSEIDON to false)) {
                    androidx.compose.ui.viewinterop.AndroidView(
                        factory = { context -> android.widget.FrameLayout(context).also { it.addView(PlutusWidget.views(context, if (hidden) state.hidden() else state, palette, hidden).apply(context, it)) } },
                        modifier = Modifier.padding(10.dp).size(330.dp, 130.dp),
                    )
                }
            }
        }
        shoot("widget")
    }

    @Test
    fun `home shows left to spend once there's spending`() {
        show(Palette.NIGHT) { Tabs(Screen.Home, {}, {}) { HomeScreen(sample, pay, null, today, "GBP", england, it, {}, {}, {}, {}, {}, {}, spending = bought) } }
        shoot("home-spending")
        compose.onNodeWithText("Left to spend").assertIsDisplayed()
        // 674.12 less the 44.38 spent since the 8th.
        compose.onNodeWithText("£629.74").assertIsDisplayed()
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
