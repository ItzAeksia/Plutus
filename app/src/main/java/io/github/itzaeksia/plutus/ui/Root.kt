package io.github.itzaeksia.plutus.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import io.github.itzaeksia.plutus.Data
import io.github.itzaeksia.plutus.MainViewModel
import io.github.itzaeksia.plutus.Screen
import io.github.itzaeksia.plutus.data.Settings
import io.github.itzaeksia.plutus.model.DayKind
import io.github.itzaeksia.plutus.model.Draft
import io.github.itzaeksia.plutus.model.ScheduleType
import io.github.itzaeksia.plutus.theme.LocalShades
import java.io.File

@Composable
fun PlutusRoot(model: MainViewModel, settings: Settings) {
    val shades = LocalShades.current
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        model.changeSettings { it.copy(remindersOffered = true) }
        model.refresh()
    }
    val fixes = Fixes(
        notifications = {
            // Android only shows its question once or twice. After that, its settings are the way in.
            if (Build.VERSION.SDK_INT >= 33 && !settings.remindersOffered) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
            else openSettings(context, Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName))
        },
        exact = { if (Build.VERSION.SDK_INT >= 31) openSettings(context, Intent(AndroidSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.fromParts("package", context.packageName, null))) },
        battery = { openSettings(context, Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))) },
    )
    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(6)) { model.addPhotos(it) }
    val snapUri = { FileProvider.getUriForFile(context, "${context.packageName}.photos", File(File(context.cacheDir, "snaps"), "receipt.jpg")) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken -> if (taken) model.addPhotos(listOf(snapUri())) else model.dropSnap() }
    val snap = {
        model.newSnap()
        try {
            camera.launch(snapUri())
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, "No camera app found. Choose a photo instead", Toast.LENGTH_LONG).show()
        }
    }
    // The camera waits for the data, and for the lock.
    LaunchedEffect(model.wantsSnap, model.data, model.locked) { if (model.wantsSnap && model.data == Data.READY && !model.locked && model.takeSnap()) snap() }
    var toSave by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val saveBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val (password, withPhotos) = toSave ?: return@rememberLauncherForActivityResult
        toSave = null
        if (uri != null) model.saveBackup(uri, password, withPhotos)
    }
    val pickBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) model.chooseBackup(it) }
    val saveBills = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { if (it != null) model.export(it, bills = true) }
    val saveSpending = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { if (it != null) model.export(it, bills = false) }
    val pickBank = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) model.readBank(it) }
    val files = Files(
        // Phones disagree about what kind of file a CSV is, so any can be picked.
        onSave = { password, withPhotos -> toSave = password to withPhotos; saveBackup.launch("Plutus ${model.today}.plutus") },
        onChoose = { pickBackup.launch(arrayOf("*/*")) },
        onBills = { saveBills.launch("Plutus bills ${model.today}.csv") },
        onSpending = { saveSpending.launch("Plutus spending ${model.today}.csv") },
        onBank = { pickBank.launch(arrayOf("*/*")) },
    )
    val choose = { chooser.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    Box(Modifier.fillMaxSize().background(shades.bg).displayCutoutPadding()) {
        when (model.data) {
            Data.LOADING -> Unit
            Data.UNREADABLE -> UnreadableScreen(onRetry = model::openData, onStartAgain = model::startAgain)
            Data.READY -> {
                BackHandler(enabled = model.canGoBack, onBack = model::back)
                AnimatedContent(
                    targetState = model.screen,
                    transitionSpec = { (fadeIn(tween(220)) + slideInVertically(tween(260)) { it / 24 }) togetherWith fadeOut(tween(120)) },
                    label = "screen",
                ) { screen -> Page(screen, model, settings, fixes, files, snap, choose) { openLink(context, it) } }
            }
        }
    }
}

/** The phone's own pages for saving and choosing files. */
private class Files(val onSave: (String, Boolean) -> Unit, val onChoose: () -> Unit, val onBills: () -> Unit, val onSpending: () -> Unit, val onBank: () -> Unit)

@Composable
private fun Page(screen: Screen, model: MainViewModel, settings: Settings, fixes: Fixes, files: Files, onSnap: () -> Unit, onChoose: () -> Unit, onLink: (String) -> Unit) {
    val context = LocalContext.current
    when (screen) {
        Screen.Home, Screen.Everything -> Tabs(screen, model::showTab, model::add) { space ->
            if (screen == Screen.Home) {
                HomeScreen(
                    model.items, model.incomes, model.balance, model.today, settings.currency, settings.region, space,
                    onOpen = { model.open(Screen.Detail(it)) },
                    onAdd = model::add,
                    onSettings = { model.open(Screen.SettingsPage) },
                    onSeeAll = { model.showTab(Screen.Everything) },
                    onPay = { if (model.incomes.isEmpty()) model.addPay() else model.open(Screen.Pay) },
                    onBalance = model::saveBalance,
                    cards = model.cards,
                    onCards = { model.open(Screen.Cards) },
                    offerReminders = !model.health.notifications && !settings.remindersOffered,
                    onReminders = fixes.notifications,
                    spending = model.spending,
                    onSpending = { model.open(Screen.SpendingList) },
                    onReceipt = model::editReceipt,
                    onCalendar = { model.open(Screen.Calendar) },
                    onNoReminders = { model.changeSettings { it.copy(remindersOffered = true) } },
                )
            } else {
                ListScreen(model.items, model.today, settings.region, space, onOpen = { model.open(Screen.Detail(it)) }, onAdd = model::add, mainCurrency = settings.currency, onSavings = { model.open(Screen.Savings) })
            }
        }
        is Screen.Detail -> {
            // Kept while the page slides away after being deleted.
            val found = model.items.firstOrNull { it.item.id == screen.id }
            var last by remember { mutableStateOf(found) }
            if (found != null && found != last) last = found
            last?.let { entry ->
                DetailScreen(
                    entry, model.today, settings.region,
                    onBack = model::back,
                    onEdit = { model.edit(entry) },
                    onStatus = { model.setStatus(screen.id, it) },
                    onArchive = { model.setArchived(screen.id, it) },
                    onDelete = { model.delete(screen.id) },
                    onLink = onLink,
                    onChange = model::putChange,
                    onReset = model::deleteChange,
                    onPrice = model::putPrice,
                    onRemovePrice = model::deletePrice,
                    onPaid = { payment, paid -> model.setPaid(screen.id, payment, paid) },
                )
            }
        }
        Screen.Edit -> model.draft?.let { draft ->
            EditScreen(
                draft, model.draftChanged, model.today, settings.region,
                usedPaymentMethods = remember(model.items, model.cards) { (model.cards.map { it.name } + model.items.map { it.item.paymentMethod }).filter { it.isNotBlank() }.distinct().take(8) },
                onChange = { model.draft = it },
                onSave = model::save,
                onClose = model::back,
                onTab = if (model.canSwitchAdding) model::switchAdding else null,
                priceNow = remember(draft.id) { model.items.firstOrNull { it.item.id == draft.id }?.priceOn(model.today) },
                usualReminders = settings.remind,
                exactAllowed = model.health.exact,
                onAllowExact = fixes.exact,
                onBank = if (model.canSwitchAdding) model::openBank else null,
            )
        }
        Screen.SettingsPage -> SettingsScreen(
            settings, model.incomes, model::changeSettings, model::back,
            onLook = { model.open(Screen.Look) },
            onPay = { model.open(Screen.Pay) },
            onReminders = { model.open(Screen.Reminders) },
            onCards = { model.open(Screen.Cards) },
            remindersOk = model.health.notifications,
            onLink = onLink,
            onData = model::openYourData,
            onLock = { on ->
                if (on && !model.canLock) Toast.makeText(context, "Set a PIN, pattern or password on your phone first", Toast.LENGTH_LONG).show()
                else model.changeSettings { it.copy(lock = on) }
            },
        )
        Screen.Calendar -> CalendarScreen(
            model.items, model.incomes, model.cards, remember(model.spending) { model.spending.map { it.spending } }, model.today, settings.currency, settings.region, model::back,
        ) { entry ->
            val bought = model.spending.firstOrNull { it.spending.id == entry.spendingId }
            if (bought != null) model.editReceipt(bought) else entry.itemId?.let { model.open(Screen.Detail(it)) } ?: model.open(if (entry.kind == DayKind.IN) Screen.Pay else Screen.Cards)
        }
        Screen.YourData -> DataScreen(model.dataNews, model.chosenBackup?.second, files.onSave, files.onChoose, model::restore, files.onBills, files.onSpending, model::openBank, model::back)
        Screen.Bank -> BankScreen(model.bank, model.bankFailed, model.today, files.onBank, model::changeBank, model::addFromBank, model::back)
        Screen.Receipt -> model.receipt?.let { draft ->
            ReceiptScreen(
                draft, model.receiptChanged, model.reading, model.today,
                past = remember(model.spending) { model.spending.map { it.spending } },
                usedPaymentMethods = remember(model.items, model.cards, model.spending) {
                    (model.cards.map { it.name } + model.spending.map { it.spending.paymentMethod } + model.items.map { it.item.paymentMethod }).filter { it.isNotBlank() }.distinct().take(8)
                },
                load = model::loadPhoto,
                onChange = { model.receipt = it },
                onSnap = onSnap,
                onChoose = onChoose,
                onSave = model::saveReceipt,
                onDelete = { model.deleteReceipt(draft.id) },
                onClose = model::closeReceipt,
                onTab = model::switchAdding,
                onRemove = model::removePhoto,
                onRefund = model::refundReceipt,
                onRepeat = model::repeatReceipt,
            )
        }
        Screen.SpendingList -> SpendingScreen(model.spending, model.today, settings.currency, model::back, model::addReceipt, model::editReceipt, model.incomes, settings.region)
        Screen.Savings -> SavingsScreen(model.items, model.incomes, model.today, settings.currency, settings.region, model::back) { model.open(Screen.Detail(it)) }
        Screen.Reminders -> RemindersScreen(settings, model.health, fixes, model::changeSettings, model::back, model::testReminder, model::testAlarm)
        Screen.Cards -> CardsScreen(
            model.cards, model.items, model.today, settings.region, model::back, model::saveCard, model::deleteCard,
            onOpen = { model.open(Screen.Detail(it)) },
        )
        Screen.Look -> LookScreen(settings, model::changeSettings, model::back)
        Screen.Pay -> PayScreen(
            model.incomes, model.today, settings.region, model::back,
            onAdd = model::addPay,
            onEdit = model::editPay,
            onMain = model::setMain,
            onChange = model::putChange,
            onReset = model::deleteChange,
        )
        Screen.EditPay -> model.payDraft?.let { draft ->
            EditPayScreen(
                draft, model.payDraftChanged, model.today, settings.region,
                alreadyTyped = model.incomes.any { it.income.id == draft.id && it.income.schedule.type == ScheduleType.TYPED },
                onChange = { model.payDraft = it },
                onSave = model::savePay,
                onDelete = { model.deletePay(draft.id) },
                onClose = model::back,
                onTab = model::switchAdding,
            )
        }
    }
}

/** The two main pages, with a floating bar that holds the add button. */
@Composable
fun Tabs(tab: Screen, onTab: (Screen) -> Unit, onAdd: () -> Unit, content: @Composable (PaddingValues) -> Unit) {
    val shades = LocalShades.current
    val gestures = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Box(Modifier.fillMaxSize()) {
        content(PaddingValues(bottom = gestures + 108.dp))
        Row(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 12.dp)
                .shadow(14.dp, CircleShape).clip(CircleShape).background(shades.raised).border(1.dp, shades.line, CircleShape).padding(7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Tab(Glyph.HOME, "Home", tab == Screen.Home) { onTab(Screen.Home) }
            Box(
                Modifier.size(58.dp).clip(CircleShape).background(shades.shadedGradient).clickable(role = Role.Button, onClick = onAdd),
                contentAlignment = Alignment.Center,
            ) { GlyphIcon(Glyph.PLUS, Color.White, size = 28.dp, says = "Add") }
            Tab(Glyph.LIST, "Everything", tab == Screen.Everything) { onTab(Screen.Everything) }
        }
    }
}

@Composable
private fun Tab(glyph: Glyph, label: String, on: Boolean, onClick: () -> Unit) {
    val shades = LocalShades.current
    val colour by animateColorAsState(if (on) shades.main else shades.muted, label = "tab")
    Column(
        Modifier.widthIn(min = 96.dp).clip(CircleShape).selectable(on, role = Role.Tab, onClick = onClick).padding(horizontal = 8.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        GlyphIcon(glyph, colour)
        Text(label, color = colour, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

@Composable
fun UnreadableScreen(onRetry: () -> Unit, onStartAgain: () -> Unit) {
    val shades = LocalShades.current
    var asking by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().systemBarsPadding().padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
    ) {
        Text("Plutus can't unlock its data", color = shades.text, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Text(
            "Your entries are still on this phone, but the key that unlocks them couldn't be read. Restarting your phone sometimes fixes this.",
            color = shades.muted, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center,
        )
        BigButton("Try again", onClick = onRetry)
        QuietButton("Delete everything and start again", colour = shades.bad) { asking = true }
    }
    if (asking) Ask("Delete everything?", "Every subscription and bill in Plutus will be gone for good.", "Delete everything", "Keep it", { asking = false }) {
        asking = false
        onStartAgain()
    }
}

private fun openSettings(context: Context, intent: Intent) {
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "Open your phone's settings and find Plutus under Apps", Toast.LENGTH_LONG).show()
    }
}

/** Opens the browser. Plutus itself never goes online. */
private fun openLink(context: Context, link: String) {
    val safe = Draft.webLink(link) ?: return
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(safe)).addCategory(Intent.CATEGORY_BROWSABLE))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "No browser found to open this", Toast.LENGTH_LONG).show()
    }
}
