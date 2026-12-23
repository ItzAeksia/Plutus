package io.github.itzaeksia.plutus

import android.app.Application
import io.github.itzaeksia.plutus.data.DatabaseHolder
import io.github.itzaeksia.plutus.data.SettingsStore
import io.github.itzaeksia.plutus.security.AndroidKeystoreKeyWrapper
import io.github.itzaeksia.plutus.security.DatabaseKeyStore
import java.io.File

class PlutusApp : Application() {
    val settings by lazy { SettingsStore(this) }
    val holder by lazy {
        DatabaseHolder(this, DatabaseKeyStore(File(noBackupFilesDir, "keys"), AndroidKeystoreKeyWrapper("plutus.master.v1")))
    }
}
