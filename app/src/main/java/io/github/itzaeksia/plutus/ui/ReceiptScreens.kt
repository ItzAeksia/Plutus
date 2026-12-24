package io.github.itzaeksia.plutus.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.itzaeksia.plutus.model.Adding
import io.github.itzaeksia.plutus.model.Category
import io.github.itzaeksia.plutus.model.HolidayRegion
import io.github.itzaeksia.plutus.model.IncomeWithChanges
import io.github.itzaeksia.plutus.model.PeriodSpending
import io.github.itzaeksia.plutus.model.Photo
import io.github.itzaeksia.plutus.model.Spending
import io.github.itzaeksia.plutus.model.SpendingDraft
import io.github.itzaeksia.plutus.model.SpendingDraft.Part
import io.github.itzaeksia.plutus.model.SpendingWithPhotos
import io.github.itzaeksia.plutus.model.SplitDraft
import io.github.itzaeksia.plutus.model.listed
import io.github.itzaeksia.plutus.model.periodSpending
import io.github.itzaeksia.plutus.model.short
import io.github.itzaeksia.plutus.model.spentIn
import io.github.itzaeksia.plutus.model.spentOn
import io.github.itzaeksia.plutus.model.twin
import io.github.itzaeksia.plutus.money.Currencies
import io.github.itzaeksia.plutus.money.Money
import io.github.itzaeksia.plutus.theme.LocalShades
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** How the reading of a photo is going. */
enum class Reading { IDLE, WORKING, FAILED }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReceiptScreen(
    draft: SpendingDraft,
    changed: Boolean,
    reading: Reading,
    today: LocalDate,
    past: List<Spending>,
    usedPaymentMethods: List<String>,
    load: suspend (Photo) -> Bitmap?,
    onChange: (SpendingDraft) -> Unit,
    onSnap: () -> Unit,
    onChoose: () -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
    onTab: (Adding) -> Unit,
    onRemove: (Photo) -> Unit = {},
    onRefund: () -> Unit = {},
    onRepeat: () -> Unit = {},
) {
    val shades = LocalShades.current
    var tried by rememberSaveable { mutableStateOf(false) }
    var leaving by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    var pickingCurrency by rememberSaveable { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<Photo?>(null) }
    val close = { if (changed) leaving = true else onClose() }
    BackHandler(onBack = close)

    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar(if (draft.refund) (if (draft.id == 0L) "Add a refund" else "Refund") else if (draft.id == 0L) "Add a receipt" else "Receipt", close)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (draft.id == 0L && draft.photos.isEmpty() && draft.refundOf == null) AddTabs(Adding.RECEIPT, onTab)

            val saved = past.firstOrNull { it.id == draft.id }
            if (saved != null && !saved.refund) {
                val back = saved.money - saved.remaining(past)
                if (back.isPositive) Text("${Currencies.format(back, saved.currency)} refunded so far", color = shades.main, style = MaterialTheme.typography.titleSmall)
                // Both start from what's saved, so changes come first.
                if (!changed) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (saved.remaining(past).isPositive) QuietButton("Got a refund", Modifier.weight(1f), Glyph.BACK, onClick = onRefund)
                    QuietButton("Make it repeat", Modifier.weight(1f), Glyph.REPEAT, onClick = onRepeat)
                }
            }

            if (draft.photos.isEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigChoice(Glyph.CAMERA, "Take a photo", Modifier.weight(1f), onSnap)
                BigChoice(Glyph.PICTURE, "Choose a photo", Modifier.weight(1f), onChoose)
            } else {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    for (photo in draft.photos) Box {
                        PhotoView(photo, load, Modifier.height(300.dp).clip(CardShape).clickable(onClickLabel = "Look closer") { viewing = photo })
                        Box(Modifier.align(Alignment.TopEnd).padding(6.dp).clip(CircleShape).background(shades.bg.copy(alpha = 0.85f))) {
                            RoundButton(Glyph.CLOSE, "Remove this photo") { onRemove(photo) }
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        QuietButton("Add the rest", glyph = Glyph.CAMERA, onClick = onSnap)
                        QuietButton("Choose more", glyph = Glyph.PICTURE, onClick = onChoose)
                    }
                }
            }
            if (draft.photos.isNotEmpty() || reading != Reading.IDLE) {
                when {
                    reading == Reading.WORKING -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Reading it on your phone", color = shades.text, style = MaterialTheme.typography.titleSmall)
                        LinearProgressIndicator(Modifier.fillMaxWidth(), color = shades.main, trackColor = shades.raised)
                    }
                    reading == Reading.FAILED -> Notice("It couldn't be read. Type the details in below.")
                    draft.blurry -> Notice("This photo is hard to read. Check everything, or take a sharper one.")
                    draft.unsure.isNotEmpty() -> Notice("Check the ${listOfParts(draft.unsure)} against the photo.")
                    draft.missing.isNotEmpty() -> Notice("It couldn't find the ${listOfParts(draft.missing)}.")
                    else -> Unit
                }
            }

            Field(
                "Shop", draft.shop, { onChange(draft.withShop(it, past)) }, error = draft.shopError.takeIf { tried }, capitals = KeyboardCapitalization.Words,
                warn = if (Part.SHOP in draft.unsure) "Not sure about this one" else null,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                Field(
                    if (draft.refund) "Amount back" else "Total", draft.amount, { onChange(draft.withAmount(it)) },
                    Modifier.weight(1f), error = draft.amountError.takeIf { tried }, keyboard = KeyboardType.Decimal,
                    warn = if (Part.AMOUNT in draft.unsure) "Not sure about this one" else null,
                )
                Column(Modifier.padding(top = 8.dp)) { QuietButton(draft.currency, Modifier.heightIn(min = 56.dp), Glyph.DOWN) { pickingCurrency = true } }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Label(if (draft.refund) "Day the money came back" else "Date")
                val doubt = Part.DATE in draft.unsure || Part.DATE in draft.missing
                DateRow(draft.date, today, warn = doubt) { pickingDate = true }
                if (doubt) Text(
                    if (Part.DATE in draft.unsure) "Not sure about this one" else "No date found, so this is today",
                    color = shades.warn, style = MaterialTheme.typography.bodySmall,
                )
            }
            if (draft.id == 0L && draft.twin(past) != null) Notice("You already have ${draft.shop.trim()} for this amount on ${draft.date.short(today)}. Is it the same receipt?")

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Label("Category")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Shopping first, since bills have their own page.
                    for (category in Category.entries.sortedByDescending { it.everyday }) Pill(category.label, category == draft.category, glyph = category.glyph) {
                        onChange(draft.copy(category = category, categoryChosen = true))
                    }
                }
            }
            More(draft, today, past, onChange)
            Column {
                Field(
                    if (draft.refund) "Paid back to (optional)" else "Paid with (optional)", draft.paymentMethod, { onChange(draft.copy(paymentMethod = it)) }, error = draft.paidWithError,
                    hint = "Such as Monzo card, or cash", capitals = KeyboardCapitalization.Sentences,
                )
                val others = usedPaymentMethods.filter { it != draft.paymentMethod.trim() }
                if (others.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (method in others) Pill(method, false, glyph = Glyph.CARD) { onChange(draft.copy(paymentMethod = method)) }
                }
            }
            Field("Notes (optional)", draft.notes, { onChange(draft.copy(notes = it)) }, lines = 2, capitals = KeyboardCapitalization.Sentences)
            if (draft.photos.isNotEmpty()) SwitchRow("Keep the photo", "Encrypted on this phone. Turn off to delete it once saved.", draft.keepPhotos) { onChange(draft.copy(keepPhotos = it)) }
            if (draft.id != 0L) QuietButton("Delete", Modifier.fillMaxWidth(), Glyph.DELETE, shades.bad) { deleting = true }
            Box(Modifier.padding(bottom = 4.dp))
        }
        Column(Modifier.fillMaxWidth().background(shades.bg).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val error = draft.firstError
            if (tried && error != null) Text(error, color = shades.bad, style = MaterialTheme.typography.labelLarge)
            BigButton(if (draft.unsure.isEmpty()) "Save" else "It's right, save it", Modifier.fillMaxWidth(), Glyph.CHECK) {
                tried = true
                if (error == null) onSave()
            }
        }
    }

    viewing?.let { photo -> PhotoDialog(photo, load) { viewing = null } }
    if (leaving) Ask("Leave without saving?", "What you've entered will be lost, and any new photo is deleted.", "Leave", "Keep editing", { leaving = false }) {
        leaving = false
        onClose()
    }
    if (deleting) Ask("Delete this?", "The photo goes too, and this can't be undone.", "Delete", "Keep it", { deleting = false }) {
        deleting = false
        onDelete()
    }
    if (pickingDate) PickDate(draft.date, { pickingDate = false }) { onChange(draft.withDate(it)) }
    if (pickingCurrency) PickCurrency(draft.currency, { pickingCurrency = false }) { onChange(draft.copy(currency = it)) }
}

/** The less common things, kept out of the way of a quick receipt until they're wanted. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun More(draft: SpendingDraft, today: LocalDate, past: List<Spending>, onChange: (SpendingDraft) -> Unit) {
    val shades = LocalShades.current
    var open by rememberSaveable { mutableStateOf(draft.splits.isNotEmpty() || draft.lastReturn != null || draft.warranty != null || draft.refund && draft.refundOf == null) }
    var pickingReturn by rememberSaveable { mutableStateOf(false) }
    var pickingWarranty by rememberSaveable { mutableStateOf(false) }
    var categoryFor by rememberSaveable { mutableStateOf<Int?>(null) }
    if (draft.refundOf != null) {
        val bought = past.firstOrNull { it.id == draft.refundOf }
        Text(
            if (bought == null) "The receipt this was for has been deleted." else "For ${Currencies.format(bought.money, bought.currency)} spent on ${bought.date.short(today)}. Lower the amount if only part came back.",
            color = shades.muted, style = MaterialTheme.typography.bodyMedium,
        )
        return
    }
    if (!open) {
        QuietButton("Split, return date or refund", Modifier.fillMaxWidth(), Glyph.DOWN) { open = true }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Something that has had a refund can't become one.
        if (past.none { it.refundOf == draft.id && draft.id != 0L }) SwitchRow("It's a refund", "Money that came back, taken off your spending", draft.refund) { onChange(draft.copy(refund = it)) }
        if (draft.refund) return@Column

        Label("Split across categories")
        draft.splits.forEachIndexed { i, split ->
            fun change(new: SplitDraft?) = onChange(draft.copy(splits = draft.splits.toMutableList().apply { if (new == null) removeAt(i) else set(i, new) }))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                QuietButton(split.category.label, Modifier.weight(1.2f), split.category.glyph) { categoryFor = i }
                Field("Amount", split.amount, { change(split.copy(amount = it)) }, Modifier.weight(1f), keyboard = KeyboardType.Decimal)
                RoundButton(Glyph.CLOSE, "Remove this part") { change(null) }
            }
        }
        if (draft.splits.isNotEmpty()) {
            val rest = draft.unsplit
            if (rest != null) Text("${Currencies.format(rest, draft.currency)} stays under ${draft.category.label}", color = shades.muted, style = MaterialTheme.typography.bodyMedium)
            else draft.splitError?.let { Text(it, color = shades.warn, style = MaterialTheme.typography.bodyMedium) }
        }
        if (draft.splits.size < 6) QuietButton(if (draft.splits.isEmpty()) "Split it" else "Add another part", glyph = Glyph.PLUS) {
            val unused = Category.entries.filter { it.everyday && it != draft.category && draft.splits.none { split -> split.category == it } }
            onChange(draft.copy(splits = draft.splits + SplitDraft(unused.firstOrNull() ?: Category.OTHER)))
        }

        Label("Return it by")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("No date", draft.lastReturn == null) { onChange(draft.copy(returnDays = null, returnBy = null)) }
            for (days in listOf(14, 28, 30)) Pill("$days days", draft.returnDays == days) { onChange(draft.copy(returnDays = days, returnBy = null)) }
            Pill("Pick", draft.returnDays == null && draft.returnBy != null, glyph = Glyph.CALENDAR) { pickingReturn = true }
        }
        draft.lastReturn?.let { Text("Until ${it.short(today)}. You'll be reminded 3 days before and on the day.", color = shades.muted, style = MaterialTheme.typography.bodySmall) }

        Label("Warranty")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("None", draft.warranty == null) { onChange(draft.copy(warrantyYears = null, warrantyEnds = null)) }
            for (years in listOf(1, 2, 5)) Pill(if (years == 1) "1 year" else "$years years", draft.warrantyYears == years) { onChange(draft.copy(warrantyYears = years, warrantyEnds = null)) }
            Pill("Pick", draft.warrantyYears == null && draft.warrantyEnds != null, glyph = Glyph.CALENDAR) { pickingWarranty = true }
        }
        draft.warranty?.let { Text("Until ${it.short(today)}. You'll be reminded 2 weeks before.", color = shades.muted, style = MaterialTheme.typography.bodySmall) }
        if ((draft.lastReturn != null || draft.warranty != null) && draft.photos.isNotEmpty() && !draft.keepPhotos) Text("Keep the photo too. Shops usually ask for the receipt.", color = shades.warn, style = MaterialTheme.typography.bodyMedium)
    }
    if (pickingReturn) PickDate(draft.lastReturn ?: draft.date.plusDays(28), { pickingReturn = false }) { onChange(draft.copy(returnDays = null, returnBy = it)) }
    if (pickingWarranty) PickDate(draft.warranty ?: draft.date.plusYears(1), { pickingWarranty = false }) { onChange(draft.copy(warrantyYears = null, warrantyEnds = it)) }
    categoryFor?.let { i ->
        PickCategory({ categoryFor = null }) { category ->
            draft.splits.getOrNull(i)?.let { split -> onChange(draft.copy(splits = draft.splits.toMutableList().apply { set(i, split.copy(category = category)) })) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PickCategory(onClose: () -> Unit, onPick: (Category) -> Unit) {
    val shades = LocalShades.current
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose) { Text("Cancel", color = shades.text, style = MaterialTheme.typography.labelLarge) } },
        title = { Text("Category", style = MaterialTheme.typography.headlineSmall) },
        text = {
            FlowRow(Modifier.verticalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (category in Category.entries.sortedByDescending { it.everyday }) Pill(category.label, false, glyph = category.glyph) {
                    onPick(category)
                    onClose()
                }
            }
        },
        containerColor = shades.surface,
        titleContentColor = shades.text,
    )
}

private fun listOfParts(parts: Set<Part>) = listed(Part.entries.filter { it in parts }.map { it.label })

@Composable
private fun Notice(text: String) {
    val shades = LocalShades.current
    Text(
        text, Modifier.fillMaxWidth().clip(TileShape).border(1.dp, shades.warn, TileShape).background(shades.surface).padding(14.dp),
        color = shades.warn, style = MaterialTheme.typography.titleSmall,
    )
}

@Composable
private fun BigChoice(glyph: Glyph, text: String, modifier: Modifier, onClick: () -> Unit) {
    val shades = LocalShades.current
    Column(
        modifier.clip(CardShape).background(shades.surface).border(1.dp, shades.line, CardShape).clickable(onClick = onClick).padding(vertical = 26.dp, horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GlyphIcon(glyph, shades.main, size = 34.dp)
        Text(text, color = shades.text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun PhotoView(photo: Photo, load: suspend (Photo) -> Bitmap?, modifier: Modifier) {
    val shades = LocalShades.current
    val picture by produceState<Bitmap?>(null, photo) { value = load(photo) }
    val shown = picture
    if (shown == null) Box(modifier.width(200.dp).background(shades.raised))
    else Image(shown.asImageBitmap(), "Receipt photo", modifier, contentScale = ContentScale.FillHeight)
}

/** The photo on its own. Pinch to zoom, double tap to go back to normal. */
@Composable
private fun PhotoDialog(photo: Photo, load: suspend (Photo) -> Bitmap?, onClose: () -> Unit) {
    val picture by produceState<Bitmap?>(null, photo) { value = load(photo) }
    var zoom by remember { mutableStateOf(1f) }
    var shift by remember { mutableStateOf(Offset.Zero) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            picture?.let { shown ->
                Image(
                    shown.asImageBitmap(), "Receipt photo",
                    Modifier.fillMaxSize()
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, scale, _ ->
                                zoom = (zoom * scale).coerceIn(1f, 8f)
                                val far = Offset(size.width * (zoom - 1) / 2, size.height * (zoom - 1) / 2)
                                shift = Offset((shift.x + pan.x).coerceIn(-far.x, far.x), (shift.y + pan.y).coerceIn(-far.y, far.y))
                            }
                        }
                        .pointerInput(Unit) { detectTapGestures(onDoubleTap = { zoom = if (zoom > 1f) 1f else 2.5f; shift = Offset.Zero }) }
                        .graphicsLayer(scaleX = zoom, scaleY = zoom, translationX = shift.x, translationY = shift.y),
                    contentScale = ContentScale.Fit,
                )
            }
            Box(Modifier.align(Alignment.TopEnd).systemBarsPadding().padding(10.dp).clip(CircleShape).background(LocalShades.current.bg)) {
                RoundButton(Glyph.CLOSE, "Close the photo", onClick = onClose)
            }
        }
    }
}

private val monthName = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.UK)

@Composable
fun SpendingScreen(spending: List<SpendingWithPhotos>, today: LocalDate, mainCurrency: String, onBack: () -> Unit, onAdd: () -> Unit, onOpen: (SpendingWithPhotos) -> Unit, incomes: List<IncomeWithChanges> = emptyList(), region: HolidayRegion = HolidayRegion.ENGLAND_WALES) {
    val shades = LocalShades.current
    val months = remember(spending) { spending.groupBy { YearMonth.from(it.spending.date) }.toSortedMap(reverseOrder()) }
    Column(Modifier.fillMaxSize()) {
        TopBar("Spending", onBack) { RoundButton(Glyph.PLUS, "Add a receipt", onClick = onAdd) }
        LazyColumn(Modifier.weight(1f).navigationBarsPadding()) {
            if (spending.isEmpty()) item {
                EmptyScreen("Nothing spent yet", "Snap a receipt, or type in what you bought.", "Add a receipt", onAdd)
            }
            val period = periodSpending(incomes, spending.map { it.spending }, today, region)
            if (period != null && spending.isNotEmpty()) item(key = "period") { PeriodCard(period) }
            val where = spentOn(YearMonth.from(today), spending, mainCurrency)
            if (where.isNotEmpty()) item(key = "where") {
                Column(
                    Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(CardShape).background(shades.surface).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text("Where it went this month", color = shades.text, style = MaterialTheme.typography.titleMedium)
                    val most = where.maxOf { it.second.pence }.coerceAtLeast(1)
                    for ((category, sum) in where) CategoryRow(category, mainCurrency, sum, most)
                }
            }
            for ((month, entries) in months) {
                item(key = month.toString()) {
                    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        SectionTitle(month.format(monthName), Modifier.weight(1f))
                        Text(
                            spentIn(month, entries.map { it.spending }, mainCurrency).joinToString(" + ") { (currency, sum) -> Currencies.format(sum, currency) },
                            color = shades.muted, style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }
                items(entries, key = { it.spending.id }) { entry -> SpendingRow(entry, today, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) { onOpen(entry) } }
            }
            item { Box(Modifier.height(24.dp)) }
        }
    }
}

/** This pay period so far, against the same number of days into the last one. */
@Composable
private fun PeriodCard(period: PeriodSpending) {
    val shades = LocalShades.current
    fun money(amount: Money) = Currencies.format(amount, period.currency)
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(CardShape).background(shades.surface).padding(18.dp)) {
        Text("Since payday", color = shades.muted, style = MaterialTheme.typography.bodyLarge)
        Text(money(period.spent), color = shades.text, style = MaterialTheme.typography.displaySmall)
        val before = period.before
        if (before == null) Text("Next payday you'll see how this compares.", color = shades.muted, style = MaterialTheme.typography.bodyMedium)
        else {
            val less = before - period.spent
            Text(
                if (less.isZero) "The same as by day ${period.day} last time" else "${money(less.abs())} ${if (less.isPositive) "less" else "more"} than by day ${period.day} last time",
                color = if (less.isNegative) shades.warn else shades.main, style = MaterialTheme.typography.titleSmall,
            )
        }
    }
}

@Composable
fun SpendingRow(entry: SpendingWithPhotos, today: LocalDate, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shades = LocalShades.current
    val spending = entry.spending
    Row(
        modifier.fillMaxWidth().clip(CardShape).background(shades.surface).clickable(onClickLabel = "Open", onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(46.dp).clip(TileShape).background(shades.raised), contentAlignment = Alignment.Center) { GlyphIcon(spending.category.glyph, shades.main, size = 24.dp) }
        Column(Modifier.weight(1f)) {
            Text(spending.shop, color = shades.text, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text((if (spending.refund) "Refund, " else "") + if (spending.date == today) (if (spending.refund) "today" else "Today") else spending.date.short(today), color = shades.muted, style = MaterialTheme.typography.bodyMedium)
        }
        if (entry.photos.isNotEmpty()) GlyphIcon(Glyph.RECEIPT, shades.muted, size = 18.dp, says = "Has a photo")
        Text((if (spending.refund) "+" else "") + Currencies.format(spending.money, spending.currency), color = if (spending.refund) shades.main else shades.text, style = MaterialTheme.typography.titleMedium, maxLines = 1)
    }
}
