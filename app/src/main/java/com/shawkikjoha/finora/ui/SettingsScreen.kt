package com.shawkikjoha.finora.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.shawkikjoha.finora.BuildConfig
import com.shawkikjoha.finora.FinoraApplication
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.lock.*
import com.shawkikjoha.finora.ui.components.DiscardDialog
import com.shawkikjoha.finora.ui.home.HomeSettingsDialog
import com.shawkikjoha.finora.ui.home.HomeViewModel
import com.shawkikjoha.finora.ui.theme.*
import com.shawkikjoha.finora.ui.theme.DisplayMode
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@Composable
internal fun SettingsScreen(app: FinoraApplication, store: DataStore<Preferences>, close: () -> Unit) {
    val lock = LocalLock.current
    val home = viewModel<HomeViewModel> { HomeViewModel(store) }
    val state by home.state.collectAsStateWithLifecycle()
    val saved = savedAppearance(store)
    var editing by rememberSaveable { mutableStateOf(false) }
    var protection by rememberSaveable { mutableStateOf(false) }
    FeaturePage(close) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Settings", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(close, Modifier.testTag("settings-close")) { Text("Close") }
            }
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Appearance", style = MaterialTheme.typography.titleMedium)
                OutlinedCard({ editing = true }, Modifier.fillMaxWidth().testTag("theme-settings"), enabled = saved != null) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Swatch(MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f)) {
                            Text("Theme", style = MaterialTheme.typography.titleMedium)
                            if (saved != null) Text("${saved.mode.label} · ${saved.palette.label}")
                        }
                        Icon(painterResource(R.drawable.ic_category_next), null)
                    }
                }
                OutlinedButton({ state.settings?.let(home::customize) }, Modifier.fillMaxWidth().testTag("settings-home"),
                    enabled = state.settings != null && !state.saving) { Text(stringResource(R.string.home_customize)) }
                if (state.failed && state.settings == null) TextButton(home::load) { Text("Retry loading Home settings") }
                Text("Notifications", style = MaterialTheme.typography.titleMedium)
                NotificationControl(app.reminderAlarms)
                Text("Privacy", style = MaterialTheme.typography.titleMedium)
                if (lock != null) OutlinedButton({ protection = true }, Modifier.fillMaxWidth().testTag("settings-lock")) {
                    Text(if (lock.enabled) "App lock · On" else "App lock · Off")
                }
                Text(stringResource(R.string.privacy_detail), style = MaterialTheme.typography.bodyMedium)
                HorizontalDivider()
                Text(stringResource(R.string.foundation_version, BuildConfig.VERSION_NAME),
                    Modifier.padding(bottom = 16.dp), style = MaterialTheme.typography.bodySmall)
            }
        }
        if (protection && lock != null) LockSettings(lock) { protection = false }
        state.draft?.let { HomeSettingsDialog(it, state, home) }
        if (editing && saved != null) ThemeEditor(store, saved) { editing = false }
    }
}

@Composable
private fun Swatch(color: Color, selected: Boolean = false) {
    Box(Modifier.size(26.dp).background(color, CircleShape)
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape), contentAlignment = Alignment.Center) {
        if (selected) Icon(painterResource(R.drawable.ic_account_check), null, Modifier.size(18.dp),
            tint = Color.White.onSurfaceOf(color))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ThemeEditor(store: DataStore<Preferences>, saved: Appearance, close: () -> Unit) {
    var mode by rememberSaveable { mutableStateOf(saved.mode) }
    var palette by rememberSaveable { mutableStateOf(saved.palette) }
    var rgb by rememberSaveable { mutableIntStateOf(saved.rgb) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val draft = Appearance(mode, palette, rgb)
    val back = { if (!busy) { if (draft != saved) discard = true else close() } }
    AppearanceTheme(draft) {
        FeaturePage(back, leave = close, dirty = draft != saved, busy = busy) {
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Theme", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(back, enabled = !busy) { Text("Cancel") }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Display", style = MaterialTheme.typography.titleMedium)
                    FlowRow(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DisplayMode.entries.forEach { entry ->
                            FilterChip(entry == mode, { mode = entry },
                                { Text(entry.label, Modifier.fillMaxWidth(), textAlign = TextAlign.Center) },
                                Modifier.weight(1f).testTag("mode-" + entry.name), enabled = !busy)
                        }
                    }
                    Text("Colors", style = MaterialTheme.typography.titleMedium)
                    Text("Preview changes here. Save to apply them throughout Finora.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(Modifier.fillMaxWidth().selectableGroup(), maxItemsInEachRow = 2,
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Palette.entries.forEach { entry ->
                            val selected = palette == entry
                            val colors = MaterialTheme.colorScheme
                            val swatch = when {
                                entry == Palette.DYNAMIC && Build.VERSION.SDK_INT >= 31 ->
                                    dynamicLightColorScheme(LocalContext.current).primary
                                entry == Palette.CUSTOM -> Color(rgb or 0xFF000000.toInt())
                                else -> Color(entry.rgb or 0xFF000000.toInt())
                            }
                            Row(Modifier.weight(1f).heightIn(min = 56.dp)
                                .background(if (selected) colors.primaryContainer else colors.surfaceContainer, MaterialTheme.shapes.medium)
                                .border(if (selected) 2.dp else 1.dp, if (selected) colors.primary else colors.outlineVariant, MaterialTheme.shapes.medium)
                                .testTag("palette-" + entry.name)
                                .selectable(selected, enabled = !busy, role = Role.RadioButton) { palette = entry }
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Swatch(swatch, selected)
                                Text(entry.label, style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) colors.onPrimaryContainer else colors.onSurface)
                            }
                        }
                    }
                    if (palette == Palette.DYNAMIC) {
                        Text(if (Build.VERSION.SDK_INT >= 31) "Dynamic follows your wallpaper."
                            else "Dynamic needs Android 12 or newer. This device uses Forest instead.")
                    }
                    if (palette == Palette.CUSTOM) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Swatch(Color(rgb or 0xFF000000.toInt()))
                            Text("#" + rgb.toString(16).uppercase().padStart(6, '0'), Modifier.testTag("rgb-value"),
                                style = MaterialTheme.typography.titleMedium)
                        }
                        listOf("Red", "Green", "Blue").forEachIndexed { index, label ->
                            val shift = (2 - index) * 8
                            val channel = (rgb shr shift) and 255
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(label, Modifier.widthIn(min = 56.dp))
                                Slider(channel.toFloat(), { value ->
                                    rgb = (rgb and (255 shl shift).inv()) or (value.roundToInt() shl shift)
                                }, Modifier.weight(1f).testTag("rgb-$label").semantics { contentDescription = label },
                                    enabled = !busy, valueRange = 0f..255f)
                                Text(channel.toString(), Modifier.widthIn(min = 40.dp), textAlign = TextAlign.End)
                            }
                        }
                        Text("Finora adjusts shades for readable text.", style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton({ mode = DisplayMode.SYSTEM; palette = Palette.DYNAMIC; rgb = Palette.CUSTOM.rgb },
                        Modifier.fillMaxWidth(), enabled = !busy) { Text("Reset to defaults") }
                }
                if (error) Text("Could not save theme. Try again.", color = MaterialTheme.colorScheme.error)
                Button({
                    busy = true
                    scope.launch {
                        try {
                            draft.save(store)
                            close()
                        } catch (_: IOException) {
                            error = true
                        } finally {
                            busy = false
                        }
                    }
                }, Modifier.fillMaxWidth().testTag("save-theme").padding(vertical = 8.dp), enabled = !busy) { Text("Save theme") }
            }
            if (discard) DiscardDialog(close) { discard = false }
        }
    }
}
