package io.github.itzaeksia.plutus

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.itzaeksia.plutus.data.ItemDao
import io.github.itzaeksia.plutus.data.PlutusDatabase
import io.github.itzaeksia.plutus.data.Settings
import io.github.itzaeksia.plutus.model.Draft
import io.github.itzaeksia.plutus.model.ItemWithEvents
import io.github.itzaeksia.plutus.model.Status
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.LocalDate

sealed interface Screen {
    data object Home : Screen
    data object Everything : Screen
    data class Detail(val id: Long) : Screen
    data object Edit : Screen
    data object SettingsPage : Screen
}

enum class Data { LOADING, READY, UNREADABLE }

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as PlutusApp
    val settings = app.settings.settings

    var data by mutableStateOf(Data.LOADING)
        private set
    var items by mutableStateOf<List<ItemWithEvents>>(emptyList())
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

    private var saving = false
    private var watching: Job? = null
    private var database: PlutusDatabase? = null

    init {
        openData()
    }

    fun openData() {
        watching?.cancel()
        data = Data.LOADING
        watching = viewModelScope.launch {
            val opened = app.holder.open()
            database = opened
            if (opened == null) {
                data = Data.UNREADABLE
                return@launch
            }
            opened.items().watchAll().collect {
                items = it
                data = Data.READY
            }
        }
    }

    fun startAgain() {
        watching?.cancel()
        viewModelScope.launch {
            app.holder.wipe()
            openData()
        }
    }

    /** Called whenever the app comes back to the front, since the day may have changed. */
    fun refreshToday() {
        today = LocalDate.now()
    }

    fun changeSettings(edit: (Settings) -> Settings) = app.settings.change(edit)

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

    fun add() = startDraft(Draft(date = today, currency = settings.value.currency))

    fun edit(entry: ItemWithEvents) = startDraft(Draft.from(entry.item, today))

    private fun startDraft(new: Draft) {
        draft = new
        untouched = new
        open(Screen.Edit)
    }

    fun save() {
        if (saving) return
        val form = draft ?: return
        val original = items.firstOrNull { it.item.id == form.id }?.item
        val item = form.toItem(original) ?: return
        val dao = database?.items() ?: return
        saving = true
        viewModelScope.launch {
            try {
                if (original == null) dao.add(item, today) else dao.update(item)
                if (screen == Screen.Edit) back()
            } finally {
                saving = false
            }
        }
    }

    fun setStatus(id: Long, status: Status) = change { it.setStatus(id, status, today) }

    fun setArchived(id: Long, archived: Boolean) = change { it.setArchived(id, archived, today) }

    fun delete(id: Long) {
        if (screen == Screen.Detail(id)) back()
        change { it.delete(id) }
    }

    private fun change(action: suspend (ItemDao) -> Unit) {
        val dao = database?.items() ?: return
        viewModelScope.launch { action(dao) }
    }
}
