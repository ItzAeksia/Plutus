package io.github.itzaeksia.plutus

import android.app.Application
import io.github.itzaeksia.plutus.data.DatabaseHolder
import io.github.itzaeksia.plutus.data.SettingsStore
import io.github.itzaeksia.plutus.security.AndroidKeystoreKeyWrapper
import io.github.itzaeksia.plutus.security.DatabaseKeyStore
import io.github.itzaeksia.plutus.receipt.Photos
import io.github.itzaeksia.plutus.remind.ReminderCentre
import java.io.File

/** Everything that outlives a screen. */
class PlutusApp : Application() {
    val settings by lazy { SettingsStore(this) }
    val holder by lazy {
        DatabaseHolder(this, DatabaseKeyStore(File(noBackupFilesDir, "keys"), AndroidKeystoreKeyWrapper("plutus.master.v1")))
    }
    val photos by lazy { Photos(this) }
    val reminders by lazy { ReminderCentre(this) }
}
