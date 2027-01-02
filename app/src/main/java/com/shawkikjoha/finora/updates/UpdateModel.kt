package com.shawkikjoha.finora.updates

import android.app.Application
import androidx.datastore.preferences.core.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.File
import java.io.IOException

internal class UpdateModel(private val app: Application) : AndroidViewModel(app) {
    val prefs = app.updateStore.data.catch {
        if (it !is IOException) throw it
        emit(emptyPreferences())
        message.value = "Couldn’t read update preferences."
    }.stateIn(viewModelScope, SharingStarted.Lazily, null)
    val message = MutableStateFlow("")
    val release = MutableStateFlow<Release?>(null)
    val progress = MutableStateFlow<Int?>(null)
    val busy = MutableStateFlow(false)
    val ready = MutableStateFlow<File?>(null)
    private var task: Job? = null

    fun save(change: (MutablePreferences) -> Unit) {
        viewModelScope.launch {
            try {
                val p = app.updateStore.edit { change(it) }
                if (!app.scheduleUpdates(p)) {
                    app.updateStore.edit { it[automatic] = false; it.remove(later) }
                    message.value = "Android could not schedule checks. Try again."
                }
                if (p[automatic] != true || p[notices] == false || p[skipped] != null ||
                    (p[later] ?: 0) > System.currentTimeMillis()) app.clearUpdateNotice()
            } catch (_: IOException) {
                message.value = "Couldn’t save update preferences."
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: RuntimeException) {
                message.value = "Android could not apply these settings."
            }
        }
    }

    fun discard() {
        ready.value?.delete()
        ready.value = null
    }

    fun reset() {
        task?.cancel()
        discard()
        release.value = null
        message.value = ""
    }

    private fun runTask(block: suspend () -> Unit) {
        if (busy.value) return
        busy.value = true
        message.value = ""
        task = viewModelScope.launch {
            try {
                block()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: UpdateError) {
                message.value = failure.detail
            } catch (_: IOException) {
                message.value = "Transfer interrupted. Check your connection and free space, then retry."
            } catch (_: Exception) {
                message.value = "Couldn’t verify the release. Retry or open GitHub."
            } finally {
                busy.value = false
                progress.value = null
            }
        }
    }

    fun check() = runTask {
        discard()
        release.value = null
        val found = app.checkUpdates(app.updateStore.data.first())
        currentCoroutineContext().ensureActive()
        release.value = found
        if (found == null) message.value = "No newer release found."
        app.clearUpdateNotice()
    }

    fun downloadApk() = runTask {
        val selected = release.value ?: return@runTask
        discard()
        progress.value = 0
        val wifi = app.updateStore.data.first()[wifiOnly] != false
        val file = File(app.updateDir, "${java.util.UUID.randomUUID()}.apk")
        try {
            app.download(selected, wifi, file) { progress.value = it }
            currentCoroutineContext().ensureActive()
            ready.value = file
        } finally {
            if (ready.value != file) file.delete()
        }
    }

    fun cancel() {
        task?.cancel()
        discard()
        message.value = "Cancelled."
    }

    override fun onCleared() { reset() }
}
