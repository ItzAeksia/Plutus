package io.github.itzaeksia.plutus

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.itzaeksia.plutus.data.Settings
import io.github.itzaeksia.plutus.model.Balance
import io.github.itzaeksia.plutus.model.PayCard
import io.github.itzaeksia.plutus.model.Payment
import io.github.itzaeksia.plutus.money.Money
import io.github.itzaeksia.plutus.theme.Palette
import io.github.itzaeksia.plutus.theme.PlutusTheme
import io.github.itzaeksia.plutus.ui.BalanceDialog
import io.github.itzaeksia.plutus.ui.CardDialog
import io.github.itzaeksia.plutus.ui.ChangeDialog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

/** Every step here waits for the screen to settle, so a pop-up that never stops redrawing fails. */
@RunWith(AndroidJUnit4::class)
class DialogsTest {
    @get:Rule
    val compose = createComposeRule()

    private val today = LocalDate.parse("2027-01-14")
    private val payday = LocalDate.parse("2027-02-05")

    private fun show(content: @Composable () -> Unit) = compose.setContent { PlutusTheme(Settings(), Palette.NIGHT, content) }

    private fun shoot(name: String) {
        val folder = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        val picture = compose.onNode(isDialog()).captureToImage().asAndroidBitmap()
        File(folder, "$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun aBalanceCanBeOverdrawn() {
        val saved = mutableListOf<Balance?>()
        show { BalanceDialog(null, "GBP", today, {}, { saved += it }) }
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onNode(hasText("Balance in GBP") and hasSetTextAction()).performTextInput("-20.50")
        shoot("dialog-balance")
        compose.onNodeWithText("Save").performClick()
        compose.waitForIdle()
        assertEquals(listOf(-2050L to today), saved.map { it?.amount to it?.date })
    }

    @Test
    fun aBalanceCanBeCleared() {
        val saved = mutableListOf<Balance?>()
        show { BalanceDialog(Balance(amount = 1, currency = "GBP", date = today), "GBP", today, {}, { saved += it }) }
        compose.onNodeWithText("Count from payday instead").performClick()
        compose.waitForIdle()
        assertEquals(listOf<Balance?>(null), saved)
    }

    @Test
    fun onePaydayCanBeSetToNothing() {
        val saved = mutableListOf<Pair<LocalDate, Money?>>()
        var reset = false
        show {
            ChangeDialog(
                "Shop", Payment(payday, payday, Money(142_050), changed = true), Money(142_050), "GBP", today, "Back to normal", "Use 0 if nothing is paid this time",
                onReset = { reset = true }, onClose = {}, onSave = { date, amount -> saved += date to amount },
            )
        }
        shoot("dialog-change")
        // The usual amount isn't stored as a change of its own.
        compose.onNodeWithText("Save").performClick()
        compose.onNode(hasText("Amount") and hasSetTextAction()).performTextReplacement("lots")
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onNode(hasText("Amount") and hasSetTextAction()).performTextReplacement("0")
        compose.onNodeWithText("Save").performClick()
        compose.onNodeWithText("Back to normal").performClick()
        compose.waitForIdle()
        assertEquals(listOf(payday to null, payday to Money.ZERO), saved)
        assertTrue(reset)
    }

    @Test
    fun aCardNeedsANameAndDateButNeverItsNumber() {
        val saved = mutableListOf<PayCard>()
        show { CardDialog(PayCard(name = "", expires = today), true, {}, {}, { saved += it }) }
        compose.onNode(hasText("Month") and hasSetTextAction()).performTextInput("2")
        compose.onNode(hasText("Year") and hasSetTextAction()).performTextInput("28")
        compose.onNode(hasText("Name") and hasSetTextAction()).performTextInput("4111 1111 1111 1111")
        compose.onNodeWithText("Save").assertIsNotEnabled()
        compose.onNode(hasText("Name") and hasSetTextAction()).performTextReplacement("Monzo card")
        shoot("dialog-card")
        compose.onNodeWithText("Save").performClick()
        compose.waitForIdle()
        assertEquals(listOf(PayCard(name = "Monzo card", expires = LocalDate.parse("2028-02-29"))), saved)
    }

    @Test
    fun aBillCanBeTickedOff() {
        val ticks = mutableListOf<Boolean>()
        show {
            ChangeDialog(
                "Rent", Payment(payday, payday, Money(82_500)), Money(82_500), "GBP", today, "Back to normal", null,
                onReset = {}, onClose = {}, onPaid = { ticks += it }, onSave = { _, _ -> },
            )
        }
        compose.onNodeWithText("Mark as paid").performClick()
        compose.waitForIdle()
        assertEquals(listOf(true), ticks)
    }
}
