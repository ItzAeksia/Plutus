package io.github.itzaeksia.plutus

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Runs the whole app on an emulator, with the real encryption and the phone's own key store. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class OnPhoneTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun addsSomethingAndStoresItEncrypted() {
        compose.waitUntilAtLeastOneExists(hasText("Add the first one"), 30_000)
        compose.onNodeWithContentDescription("Add").performClick()
        compose.waitUntilAtLeastOneExists(hasText("Name") and hasSetTextAction(), 10_000)
        compose.onNode(hasText("Name") and hasSetTextAction()).performTextInput("Secret Club")
        compose.onNode(hasText("Amount") and hasSetTextAction()).performTextInput("12.34")
        compose.onNodeWithText("Save").performClick()
        compose.waitUntilAtLeastOneExists(hasText("Secret Club"), 10_000)

        // Income is added from the same button, and what's typed follows it between tabs.
        compose.onNodeWithContentDescription("Add").performClick()
        compose.waitUntilAtLeastOneExists(hasText("Name") and hasSetTextAction(), 10_000)
        compose.onNode(hasText("Name") and hasSetTextAction()).performTextInput("Corner Shop")
        compose.onNodeWithText("Income").performClick()
        compose.waitUntilAtLeastOneExists(hasText("Add an income"), 10_000)
        compose.onNodeWithText("Bill").performClick()
        compose.waitUntilAtLeastOneExists(hasText("Add a bill"), 10_000)
        compose.onNodeWithText("Income").performClick()
        compose.waitUntilAtLeastOneExists(hasText("Add an income"), 10_000)
        compose.onNodeWithText("Save").performClick()
        compose.waitUntilAtLeastOneExists(hasText("Manage income"), 10_000)
        compose.waitUntilAtLeastOneExists(hasText("Corner Shop"), 10_000)

        val app = compose.activity.application as PlutusApp
        val files = app.getDatabasePath("plutus.db").parentFile!!.listFiles()!!.filter { it.name.startsWith("plutus.db") }
        assertFalse(files.isEmpty())
        for (file in files) {
            val text = String(file.readBytes(), Charsets.ISO_8859_1)
            assertFalse("${file.name} can be read by anyone", text.contains("Secret Club") || text.startsWith("SQLite format"))
        }

        // A second holder has to find the key and open the same file, as it would after a restart.
        val again = io.github.itzaeksia.plutus.data.DatabaseHolder(
            app,
            io.github.itzaeksia.plutus.security.DatabaseKeyStore(
                java.io.File(app.noBackupFilesDir, "keys"),
                io.github.itzaeksia.plutus.security.AndroidKeystoreKeyWrapper("plutus.master.v1"),
            ),
        )
        runBlocking {
            val database = again.open()
            assertNotNull(database)
            assertEquals("Secret Club", database!!.items().watchAll().first().single().item.name)
            database.close()
        }
    }
}
