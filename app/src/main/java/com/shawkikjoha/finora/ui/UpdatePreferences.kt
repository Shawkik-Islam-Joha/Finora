package com.shawkikjoha.finora.ui

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.IOException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private val Context.updateStore by preferencesDataStore(name = "updates")
private val prereleases = booleanPreferencesKey("include-prereleases")

@Composable
internal fun includePrereleases(): Boolean {
    val store = LocalContext.current.applicationContext.updateStore
    val choices = remember(store) {
        store.data.map { it[prereleases] ?: false }.catch {
            if (it !is IOException) throw it
            emit(false)
        }
    }
    return choices.collectAsStateWithLifecycle(false).value
}

@Composable
internal fun UpdatePreferences(close: () -> Unit) {
    val store = LocalContext.current.applicationContext.updateStore
    val enabled = includePrereleases()
    val scope = rememberCoroutineScope()
    var failed by remember { mutableStateOf(false) }
    FeaturePage(close) {
        Column {
            PageTitle("App updates", close, "updates-close")
            Column(Modifier.verticalScroll(rememberScrollState())) {
                ListItem(
                    headlineContent = { Text("Include prereleases") },
                    supportingContent = { Text("Show preview builds alongside stable releases on GitHub. Preview builds may contain bugs.") },
                    trailingContent = { Switch(checked = enabled, onCheckedChange = null) },
                    modifier = Modifier.testTag("include-prereleases").toggleable(enabled, role = Role.Switch) { checked ->
                        scope.launch {
                            try {
                                store.edit { it[prereleases] = checked }
                                failed = false
                            } catch (_: IOException) {
                                failed = true
                            }
                        }
                    }
                )
                if (failed) Text("Couldn’t save your preference. Try again.", Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.error)
                Text("Checks are manual. Open More → About → Check for updates to view releases in your browser.",
                    Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
