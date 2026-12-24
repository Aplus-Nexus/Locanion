package io.locanion.feature.favorites

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.locanion.core.database.Favorite
import io.locanion.core.database.FavoriteSort
import io.locanion.core.database.LocanionData
import io.locanion.core.database.Settings
import io.locanion.core.engine.MockController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class FavoritesViewModel(app: Application) : AndroidViewModel(app) {
    private val data = LocanionData.get(app)
    val query = MutableStateFlow("")
    val group = MutableStateFlow<String?>(null)
    val sort = MutableStateFlow(FavoriteSort.RECENT)
    val message = MutableStateFlow<String?>(null)

    val items = data.favorites.observe(query, group, sort).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val groups = data.favorites.observeAll().map { all -> all.map { it.groupName }.filter { it.isNotBlank() }.distinct().sorted() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val settings = data.settings.settings.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())
    val engine = MockController.state

    fun save(f: Favorite) = viewModelScope.launch { data.favorites.save(f) }
    fun delete(f: Favorite) = viewModelScope.launch { data.favorites.delete(f) }
    fun restore(f: Favorite) = viewModelScope.launch { data.favorites.save(f) }
    fun togglePin(f: Favorite) = save(f.copy(pinned = !f.pinned))

    fun simulate(f: Favorite) {
        MockController.startStatic(getApplication(), f.point, f.altitude, f.accuracy)
        viewModelScope.launch {
            data.favorites.touch(f.id)
            data.settings.update { it.copy(lastPoint = f.point, lastAltitude = f.altitude, lastActive = true) }
            data.history.add(f.point, f.name)
        }
    }

    fun export(uri: Uri, csv: Boolean) = viewModelScope.launch {
        runCatching {
            val text = if (csv) data.favorites.exportCsv() else data.favorites.exportJson()
            withContext(Dispatchers.IO) {
                getApplication<Application>().contentResolver.openOutputStream(uri, "wt")!!.use { out ->
                    if (csv) out.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
                    out.write(text.toByteArray())
                }
            }
        }.onSuccess { message.value = "已导出" }.onFailure { message.value = "导出失败：${it.message}" }
    }

    fun import(uri: Uri) = viewModelScope.launch {
        runCatching {
            val text = withContext(Dispatchers.IO) {
                getApplication<Application>().contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
            }
            data.favorites.import(text)
        }.onSuccess { message.value = "已导入 $it 项" }.onFailure { message.value = "导入失败：${it.message}" }
    }
}
