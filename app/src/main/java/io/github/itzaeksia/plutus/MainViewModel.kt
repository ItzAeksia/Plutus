package io.github.itzaeksia.plutus

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.itzaeksia.plutus.data.CardDao
import io.github.itzaeksia.plutus.data.ItemDao
import io.github.itzaeksia.plutus.data.PayDao
import io.github.itzaeksia.plutus.data.PlutusDatabase
import io.github.itzaeksia.plutus.data.Settings
import io.github.itzaeksia.plutus.model.Adding
import io.github.itzaeksia.plutus.model.Balance
import io.github.itzaeksia.plutus.model.Change
import io.github.itzaeksia.plutus.model.Draft
import io.github.itzaeksia.plutus.model.IncomeDraft
import io.github.itzaeksia.plutus.model.IncomeWithChanges
import io.github.itzaeksia.plutus.model.ItemWithEvents
import io.github.itzaeksia.plutus.model.Kind
import io.github.itzaeksia.plutus.model.Paid
import io.github.itzaeksia.plutus.model.PayCard
import io.github.itzaeksia.plutus.model.Payment
import io.github.itzaeksia.plutus.model.Photo
import io.github.itzaeksia.plutus.model.Price
import io.github.itzaeksia.plutus.model.ScheduleDraft
import io.github.itzaeksia.plutus.model.ScheduleType
import io.github.itzaeksia.plutus.model.SpendingDraft
import io.github.itzaeksia.plutus.model.SpendingWithPhotos
import io.github.itzaeksia.plutus.model.Status
import io.github.itzaeksia.plutus.model.WeekendRule
import io.github.itzaeksia.plutus.model.filledIn
import io.github.itzaeksia.plutus.model.withoutRead
import io.github.itzaeksia.plutus.remind.Health
import io.github.itzaeksia.plutus.ui.Reading
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Screen {
    data object Home : Screen
    data object Everything : Screen
    data class Detail(val id: Long) : Screen
    data object Edit : Screen
    data object SettingsPage : Screen
    data object Look : Screen
    data object Pay : Screen
    data object EditPay : Screen
    data object Reminders : Screen
    data object Cards : Screen
    data object Receipt : Screen
    data object SpendingList : Screen
    data object Savings : Screen
}

enum class Data { LOADING, READY, UNREADABLE }

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as PlutusApp
    val settings = app.settings.settings

    var data by mutableStateOf(Data.LOADING)
        private set
    var items by mutableStateOf<List<ItemWithEvents>>(emptyList())
        private set
    var incomes by mutableStateOf<List<IncomeWithChanges>>(emptyList())
        private set
    var balance by mutableStateOf<Balance?>(null)
        private set
    var cards by mutableStateOf<List<PayCard>>(emptyList())
        private set
    var spending by mutableStateOf<List<SpendingWithPhotos>>(emptyList())
        private set
    var health by mutableStateOf(Health())
        private set
    var today: LocalDate by mutableStateOf(LocalDate.now())
        private set

    private val stack = mutableStateListOf<Screen>(Screen.Home)
    val screen: Screen get() = stack.last()
    val canGoBack: Boolean get() = stack.size > 1

    /** The form being filled in. It lives here so turning the phone round doesn't lose it. */
    var draft by mutableStateOf<Draft?>(null)
    private var untouched: Draft? = null
    val draftChanged: Boolean get() = draft != untouched

    var payDraft by mutableStateOf<IncomeDraft?>(null)
    private var untouchedPay: IncomeDraft? = null
    val payDraftChanged: Boolean get() = payDraft != untouchedPay

    private var saving = false
    private var watching: Job? = null
    private var database: PlutusDatabase? = null

    init {
        openData()
    }

    fun openData() {
        watching?.cancel()
        data = Data.LOADING
        var firstTime = true
        watching = viewModelScope.launch {
            val opened = app.holder.open()
            database = opened
            if (opened == null) {
                data = Data.UNREADABLE
                return@launch
            }
            combine(opened.items().watchAll(), opened.pay().watchIncomes(), opened.pay().watchBalance(), opened.cards().watchAll(), opened.spending().watchAll()) { all, sources, typed, held, spent ->
                {
                    items = all
                    incomes = sources
                    balance = typed
                    cards = held
                    spending = spent
                }
            }.collect { show ->
                show()
                data = Data.READY
                openAsked()
                openShared()
                if (firstTime) tidyPhotos()
                firstTime = false
                app.reminders.check()
            }
        }
    }

    fun startAgain() {
        watching?.cancel()
        viewModelScope.launch {
            app.holder.wipe()
            withContext(Dispatchers.IO) { app.photos.deleteAll() }
            openData()
        }
    }

    /** Called whenever the app comes back to the front, since the day may have changed. */
    fun refresh() {
        today = LocalDate.now()
        health = app.reminders.health()
        if (data == Data.READY) viewModelScope.launch { app.reminders.check() }
    }

    fun changeSettings(edit: (Settings) -> Settings) {
        app.settings.change(edit)
        viewModelScope.launch { app.reminders.check() }
    }

    private var asked: Long? = null
    private var askedSpending = false

    /** Goes to what a notification was about, once the data is there. */
    fun openFromReminder(id: Long, isSpending: Boolean = false) {
        asked = id
        askedSpending = isSpending
        openAsked()
    }

    private fun openAsked() {
        val id = asked ?: return
        if (data != Data.READY) return
        asked = null
        // Whatever's half typed matters more.
        if (screen == Screen.Edit || screen == Screen.EditPay || screen == Screen.Receipt) return
        if (askedSpending) spending.firstOrNull { it.spending.id == id }?.let(::editReceipt)
        else if (items.any { it.item.id == id }) open(Screen.Detail(id))
    }

    fun testReminder() = app.reminders.testIn(60_000)

    fun testAlarm() = app.reminders.testLoud()

    fun showTab(tab: Screen) {
        stack.clear()
        stack += Screen.Home
        if (tab != Screen.Home) stack += tab
    }

    fun open(screen: Screen) {
        if (stack.last() != screen) stack += screen
    }

    fun back() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    private fun blank() = Draft(schedule = ScheduleDraft(date = today), currency = settings.value.currency)

    /** New income starts with the commonest rule: the working day before. */
    private fun blankPay() = IncomeDraft(schedule = ScheduleDraft(date = today, weekend = WeekendRule.BEFORE), currency = settings.value.currency)

    fun add() {
        payDraft = null
        receipt = null
        startDraft(blank())
    }

    /**
     * Swaps between the tabs on the add form. The name, amount and currency come along, and anything else
     * already filled in on the other tab is still there when it's opened again.
     */
    fun switchAdding(to: Adding) {
        val (name, amount, currency) = when (screen) {
            Screen.Edit -> draft?.let { Triple(it.name, it.amount, it.currency) }
            Screen.EditPay -> payDraft?.let { Triple(it.name, it.amount, it.currency) }
            Screen.Receipt -> receipt?.let { Triple(it.shop, it.amount, it.currency) }
            else -> null
        } ?: return
        stack[stack.lastIndex] = when (to) {
            Adding.INCOME -> {
                payDraft = (payDraft ?: blankPay()).copy(name = name, amount = amount, currency = currency)
                untouchedPay = blankPay()
                Screen.EditPay
            }
            Adding.RECEIPT -> {
                receipt = (receipt ?: blankReceipt()).withShop(name, spending.map { it.spending }).copy(amount = amount, currency = currency)
                untouchedReceipt = blankReceipt()
                Screen.Receipt
            }
            else -> {
                draft = (draft ?: blank()).copy(kind = if (to == Adding.BILL) Kind.BILL else Kind.SUBSCRIPTION, name = name, amount = amount, currency = currency)
                untouched = blank()
                Screen.Edit
            }
        }
    }

    // ---- Receipts ----

    var receipt by mutableStateOf<SpendingDraft?>(null)
    private var untouchedReceipt: SpendingDraft? = null
    val receiptChanged: Boolean get() = receipt != untouchedReceipt
    var reading by mutableStateOf(Reading.IDLE)
        private set
    private var readJob: Job? = null
    private var shared: List<Uri> = emptyList()

    private fun blankReceipt() = SpendingDraft(date = today, currency = settings.value.currency, keepPhotos = settings.value.keepPhotos)

    fun addReceipt() {
        draft = null
        payDraft = null
        startReceipt(blankReceipt())
    }

    fun editReceipt(entry: SpendingWithPhotos) = startReceipt(SpendingDraft.from(entry, spending.map { it.spending }))

    /** Money back on the receipt that's open. It becomes an entry of its own. */
    fun refundReceipt() {
        val entry = openReceipt ?: return
        startReceipt(SpendingDraft.refundFor(entry, spending.map { it.spending }, today))
    }

    /** Opens the bill form filled in from the receipt that's open, which stays as it is. */
    fun repeatReceipt() {
        openReceipt?.let { startDraft(it.spending.toBill(today)) }
    }

    private val openReceipt: SpendingWithPhotos? get() = receipt?.let { form -> spending.firstOrNull { it.spending.id == form.id } }

    /** Not while making a bill from a receipt, or swapping tabs would write over the receipt underneath. */
    val canSwitchAdding: Boolean get() = Screen.Receipt !in stack.dropLast(1)

    private fun startReceipt(new: SpendingDraft) {
        readJob?.cancel()
        reading = Reading.IDLE
        receipt = new
        untouchedReceipt = new
        open(Screen.Receipt)
    }

    /** Pictures shared from another app. They wait until the data is unlocked. */
    fun receiveShared(photos: List<Uri>) {
        shared = photos
        openShared()
    }

    private fun openShared() {
        if (shared.isEmpty() || data != Data.READY) return
        val photos = shared
        shared = emptyList()
        if (screen != Screen.Receipt) addReceipt()
        addPhotos(photos)
    }

    /** Stores the photos, then reads all of them together as one receipt. */
    fun addPhotos(photos: List<Uri>) {
        if (photos.isEmpty()) return
        // The camera can push the app out of memory, and the form with it.
        if (receipt == null) addReceipt()
        readAgain {
            for (uri in photos.take(MOST_PHOTOS)) {
                val photo = withContext(Dispatchers.IO) { app.photos.import(uri) }
                receipt = receipt?.let { it.copy(photos = it.photos + photo) }
            }
        }
    }

    /** What the photo filled in goes with it, and any others are read again. */
    fun removePhoto(photo: Photo) {
        val form = receipt ?: return
        receipt = form.copy(photos = form.photos - photo)
        if (form.photos.size > 1) return readAgain {}
        readJob?.cancel()
        reading = Reading.IDLE
        receipt = receipt?.withoutRead(today)
    }

    private fun readAgain(first: suspend () -> Unit) {
        readJob?.cancel()
        reading = Reading.WORKING
        readJob = viewModelScope.launch {
            try {
                first()
                val all = receipt?.photos ?: return@launch
                val found = withContext(Dispatchers.Default) { app.photos.read(all, today) { isActive } }
                receipt = receipt?.filledIn(found, spending.map { it.spending }, today)
                reading = Reading.IDLE
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // Includes running out of memory on small phones. Typing it in still works.
                reading = Reading.FAILED
            }
        }
    }

    fun saveReceipt() {
        if (saving) return
        val form = receipt ?: return
        val original = spending.firstOrNull { it.spending.id == form.id }?.spending
        val entry = form.toSpending(original, System.currentTimeMillis()) ?: return
        val dao = database?.spending() ?: return
        saving = true
        viewModelScope.launch {
            try {
                dao.save(entry, if (form.keepPhotos) form.photos else emptyList(), form.toSplits())
                if (screen == Screen.Receipt) closeReceipt()
            } finally {
                saving = false
            }
        }
    }

    fun deleteReceipt(id: Long) {
        val dao = database?.spending() ?: return
        viewModelScope.launch {
            dao.delete(id)
            if (screen == Screen.Receipt) closeReceipt()
        }
    }

    fun closeReceipt() {
        readJob?.cancel()
        reading = Reading.IDLE
        receipt = null
        back()
        viewModelScope.launch { tidyPhotos() }
    }

    /** Deletes photos that no saved receipt or open form is using. */
    private suspend fun tidyPhotos() {
        val dao = database?.spending() ?: return
        if (reading == Reading.WORKING) return
        val used = dao.photoFiles() + receipt?.photos.orEmpty().map { it.file }
        withContext(Dispatchers.IO) { app.photos.keepOnly(used.toSet()) }
    }

    suspend fun loadPhoto(photo: Photo): Bitmap? = withContext(Dispatchers.IO) { app.photos.open(photo) }

    /** Where the phone's camera app should put its picture. */
    fun newSnap(): File = app.photos.newSnap()

    fun dropSnap() = app.photos.dropSnaps()

    fun edit(entry: ItemWithEvents) = startDraft(Draft.from(entry, today, settings.value.region))

    private fun startDraft(new: Draft) {
        draft = new
        untouched = new
        open(Screen.Edit)
    }

    fun save(fromToday: Boolean) {
        if (saving) return
        val form = draft ?: return
        val original = items.firstOrNull { it.item.id == form.id }
        val item = form.toItem(original?.item) ?: return
        val dao = database?.items() ?: return
        saving = true
        viewModelScope.launch {
            try {
                if (original == null) dao.add(item, today) else original.edited(item, today, fromToday).let { (new, price) -> dao.save(new, price) }
                if (screen == Screen.Edit) back()
            } finally {
                saving = false
            }
        }
    }

    fun addPay() {
        draft = null
        receipt = null
        startPayDraft(blankPay())
    }

    fun editPay(source: IncomeWithChanges) = startPayDraft(IncomeDraft.from(source.income, today, settings.value.region))

    private fun startPayDraft(new: IncomeDraft) {
        payDraft = new
        untouchedPay = new
        open(Screen.EditPay)
    }

    fun savePay() {
        if (saving) return
        val form = payDraft ?: return
        val original = incomes.firstOrNull { it.income.id == form.id }?.income
        val income = form.toIncome(original) ?: return
        val dao = database?.pay() ?: return
        val typed = form.schedule.date.takeIf { form.schedule.type == ScheduleType.TYPED && original?.schedule?.type != ScheduleType.TYPED }
        saving = true
        viewModelScope.launch {
            try {
                dao.save(income, typed)
                if (screen == Screen.EditPay) back()
            } finally {
                saving = false
            }
        }
    }

    fun deletePay(id: Long) {
        if (screen == Screen.EditPay) back()
        changePay { it.delete(id) }
    }

    fun setMain(id: Long) = changePay { it.setMain(id) }

    fun putChange(change: Change) = changePay { it.put(change) }

    fun deleteChange(change: Change) = changePay { it.deleteChange(change.id) }

    /** Null goes back to counting from payday. */
    fun saveBalance(balance: Balance?) = changePay { if (balance == null) it.clearBalance() else it.put(balance) }

    private fun changePay(action: suspend (PayDao) -> Unit) {
        val dao = database?.pay() ?: return
        viewModelScope.launch { action(dao) }
    }

    fun setStatus(id: Long, status: Status) = change { it.setStatus(id, status, today) }

    fun setArchived(id: Long, archived: Boolean) = change { it.setArchived(id, archived, today) }

    fun putPrice(price: Price) = change { it.put(price) }

    fun deletePrice(price: Price) = change { it.deletePrice(price.id) }

    fun setPaid(id: Long, payment: Payment, paid: Boolean) = change {
        if (paid) it.put(Paid(id, payment.nominal, System.currentTimeMillis())) else it.unpay(id, payment.nominal)
    }

    fun saveCard(card: PayCard) = changeCards { it.save(card) }

    fun deleteCard(card: PayCard) = changeCards { it.delete(card.id) }

    private fun changeCards(action: suspend (CardDao) -> Unit) {
        val dao = database?.cards() ?: return
        viewModelScope.launch { action(dao) }
    }

    fun delete(id: Long) {
        if (screen == Screen.Detail(id)) back()
        change { it.delete(id) }
    }

    private fun change(action: suspend (ItemDao) -> Unit) {
        val dao = database?.items() ?: return
        viewModelScope.launch { action(dao) }
    }

    private companion object {
        const val MOST_PHOTOS = 6
    }
}
