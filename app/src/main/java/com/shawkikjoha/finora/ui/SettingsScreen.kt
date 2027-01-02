package com.shawkikjoha.finora.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.shawkikjoha.finora.domain.BaseCurrency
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

private enum class SettingsPage { APPEARANCE, LOCK, BACKUP, RESTORE, EXPORT, IMPORT, CURRENCY, UPDATES }

@Composable
internal fun SettingsScreen(app: FinoraApplication, store: DataStore<Preferences>, close: () -> Unit) {
    val lock = LocalLock.current
    val home = viewModel<HomeViewModel> { HomeViewModel(store) }
    val state by home.state.collectAsStateWithLifecycle()
    val saved = savedAppearance(store)
    var page by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val done = { page = null }
    val exitSearch = { searching = false; query = "" }
    val filter = query.trim()
    fun matches(words: String) = words.contains(filter, ignoreCase = true)
    FeaturePage(if (searching) exitSearch else close, leave = close) {
        Column(Modifier.fillMaxSize()) {
            PageTitle("Settings", if (searching) exitSearch else close, "settings-close") {
                IconButton({ if (searching) exitSearch() else searching = true }, Modifier.testTag("settings-search")) {
                    Icon(painterResource(if (searching) R.drawable.ic_activity_close else R.drawable.ic_activity_search),
                        if (searching) "Close search" else "Search settings")
                }
            }
            if (searching) OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                singleLine = true, label = { Text("Search settings") })
            val scroll = key(filter) { rememberScrollState() }
            Column(Modifier.verticalScroll(scroll).padding(bottom = 16.dp)) {
                var any = false
                @Composable fun entry(icon: Int, title: String, detail: String, tag: String,
                    enabled: Boolean = true, keywords: String = "", run: () -> Unit) {
                    if (matches("$title $detail $keywords")) {
                        any = true
                        SettingsRow(icon, title, detail, tag, enabled, run)
                    }
                }
                entry(R.drawable.ic_settings, "Appearance", saved?.let { it.mode.label + " · " + it.palette.label } ?: "Loading…",
                    "theme-settings", saved != null, "date time format clock 12-hour 24-hour theme colors RGB dark light black dynamic") { page = SettingsPage.APPEARANCE }
                entry(R.drawable.ic_account_money, "Base currency", saved?.let {
                    it.unit.title + " · " + it.currency.markFor(it.unit)
                } ?: "Loading…",
                    "base-currency", saved != null, "symbol code sign " + BaseCurrency.entries.joinToString { it.title + " " + it.name }) { page = SettingsPage.CURRENCY }
                entry(R.drawable.ic_home, stringResource(R.string.home_customize), "Reorder cards and change what you see",
                    "settings-home", state.settings != null && !state.saving) { state.settings?.let(home::customize) }
                if (state.failed && state.settings == null) TextButton(home::load) { Text("Retry loading Home settings") }
                if (matches("Notifications alerts reminders")) {
                    any = true
                    NotificationControl(app.reminderAlarms, asSetting = true)
                }
                if (lock != null) entry(R.drawable.ic_lock, "App lock",
                    if (lock.enabled) "On · PIN and biometric settings" else "Off · Protect access to Finora",
                    "app-lock", keywords = "privacy security PIN biometrics fingerprint") { page = SettingsPage.LOCK }
                entry(R.drawable.ic_restore, "App updates", "Checks, downloads and notifications",
                    "settings-updates", keywords = "prereleases stable GitHub") { page = SettingsPage.UPDATES }
                if (filter.isEmpty()) {
                    HorizontalDivider()
                    Text("Your data", Modifier.padding(16.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary)
                }
                entry(R.drawable.ic_backup, "Backup", "Save an encrypted ZIP", "backup", keywords = "data") { page = SettingsPage.BACKUP }
                entry(R.drawable.ic_restore, "Restore", "Review and replace data from a backup", "restore") { page = SettingsPage.RESTORE }
                entry(R.drawable.ic_csv, "Export CSV", "Save unencrypted transactions", "export-csv", keywords = "data") { page = SettingsPage.EXPORT }
                entry(R.drawable.ic_import_csv, "Import CSV", "Preview transactions and check duplicates", "import-csv", keywords = "data") { page = SettingsPage.IMPORT }
                if (!any) Text("No matching settings", Modifier.padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite })
            }
        }
        state.draft?.let { HomeSettingsDialog(it, state, home) }
        when (page) {
            SettingsPage.UPDATES -> UpdatePreferences(done)
            SettingsPage.APPEARANCE -> if (saved != null) ThemeEditor(store, saved, done)
            SettingsPage.LOCK -> if (lock != null) LockSettings(lock, done)
            SettingsPage.BACKUP -> BackupScreen(app, done)
            SettingsPage.RESTORE -> RestoreScreen(app, done)
            SettingsPage.EXPORT -> CsvExportScreen(app, done)
            SettingsPage.IMPORT -> CsvImportScreen(app, done)
            SettingsPage.CURRENCY -> if (saved != null) CurrencyPicker(store, saved, done)
            null -> Unit
        }
    }
}

@Composable
private fun CurrencyPicker(store: DataStore<Preferences>, saved: Appearance, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var unit by rememberSaveable { mutableStateOf(saved.unit) }
    var style by rememberSaveable { mutableStateOf(saved.currency) }
    var expanded by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = { if (!saving) close() }, title = { Text("Base currency") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Box {
                    OutlinedButton({ expanded = true }, Modifier.fillMaxWidth().testTag("currency-unit"), enabled = !saving) {
                        Text("${unit.title} (${unit.name})", Modifier.weight(1f))
                        Icon(painterResource(R.drawable.ic_activity_expand), null)
                    }
                    DropdownMenu(expanded, { expanded = false }) {
                        BaseCurrency.entries.forEach { option ->
                            DropdownMenuItem(text = { Text("${option.title} · ${option.name}") },
                                modifier = Modifier.testTag("unit-" + option.name),
                                onClick = { unit = option; expanded = false })
                        }
                    }
                }
                Text("This changes the label for all amounts. Existing balances are not converted. CSV values stay unchanged.",
                    Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.bodyMedium)
                Column(Modifier.selectableGroup()) {
                    CurrencyStyle.entries.forEach { choice ->
                        val selected = style == choice
                        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("currency-" + choice.name)
                            .selectable(selected, enabled = !saving, role = Role.RadioButton) { style = choice },
                            verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected, null)
                            Text(if (choice == CurrencyStyle.SIGN) "Sign" else "Short form", Modifier.weight(1f).padding(8.dp))
                            Text(choice.prefixFor(unit) + "1,250.00")
                        }
                    }
                }
                if (failed) Text("Could not save. Try again.", color = MaterialTheme.colorScheme.error)
            }
        }, confirmButton = {
            TextButton({
                saving = true
                scope.launch {
                    try {
                        saved.copy(unit = unit, currency = style).save(store)
                        close()
                    } catch (_: IOException) { failed = true }
                    finally { saving = false }
                }
            }, Modifier.testTag("currency-save"), enabled = !saving) { Text("Save") }
        }, dismissButton = { TextButton(close, enabled = !saving) { Text("Cancel") } })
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
    var dateStyle by rememberSaveable { mutableStateOf(saved.dateStyle) }
    var clockStyle by rememberSaveable { mutableStateOf(saved.clockStyle) }
    var black by rememberSaveable { mutableStateOf(saved.black) }
    var rgb by rememberSaveable { mutableIntStateOf(saved.rgb) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    var discard by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val draft = saved.copy(mode = mode, palette = palette, rgb = rgb, black = black, dateStyle = dateStyle, clockStyle = clockStyle)
    val back = { if (!busy) { if (draft != saved) discard = true else close() } }
    AppearanceTheme(draft) {
        FeaturePage(back, leave = close, dirty = draft != saved, busy = busy) {
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Appearance", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    TextButton(back, enabled = !busy) { Text("Cancel") }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Theme", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        DisplayMode.entries.forEachIndexed { index, entry ->
                            SegmentedButton(selected = entry == mode, onClick = { mode = entry },
                                shape = SegmentedButtonDefaults.itemShape(index, DisplayMode.entries.size),
                                modifier = Modifier.testTag("mode-" + entry.name), enabled = !busy, icon = {}) {
                                Text(entry.label, textAlign = TextAlign.Center)
                            }
                        }
                    }
                    Text("Color palette", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                    val strip = rememberScrollState()
                    val density = androidx.compose.ui.platform.LocalDensity.current
                    LaunchedEffect(palette, density) {
                        strip.scrollTo(with(density) { (120.dp * palette.ordinal).roundToPx() })
                    }
                    Row(Modifier.fillMaxWidth().horizontalScroll(strip).selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Palette.entries.forEach { entry ->
                            val selected = entry == palette
                            val accent = MaterialTheme.colorScheme
                            Column(Modifier.width(108.dp).testTag("palette-" + entry.name)
                                .selectable(selected, enabled = !busy, role = Role.RadioButton) { palette = entry },
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                AppearanceTheme(draft.copy(palette = entry)) {
                                    val scheme = MaterialTheme.colorScheme
                                    val shape = MaterialTheme.shapes.large
                                    Column(Modifier.fillMaxWidth().height(166.dp).background(scheme.background, shape)
                                        .border(if (selected) 3.dp else 1.dp,
                                            if (selected) accent.primary else accent.outline, shape).padding(10.dp)) {
                                        Box(Modifier.fillMaxWidth(.66f).height(10.dp).background(scheme.onSurface, CircleShape))
                                        Spacer(Modifier.height(12.dp))
                                        Column(Modifier.fillMaxWidth().height(58.dp)
                                            .background(scheme.primaryContainer, MaterialTheme.shapes.small).padding(8.dp)) {
                                            Box(Modifier.fillMaxWidth(.48f).height(6.dp).background(scheme.onPrimaryContainer, CircleShape))
                                            Spacer(Modifier.height(8.dp))
                                            Box(Modifier.fillMaxWidth(.8f).height(10.dp).background(scheme.primary, CircleShape))
                                        }
                                        Spacer(Modifier.weight(1f))
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Swatch(scheme.primary, selected)
                                            Spacer(Modifier.width(6.dp))
                                            Box(Modifier.weight(1f).height(14.dp).background(scheme.secondaryContainer, CircleShape))
                                        }
                                    }
                                }
                                Text(entry.label, Modifier.padding(top = 8.dp), textAlign = TextAlign.Center,
                                    style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().testTag("pure-black").toggleable(black, enabled = !busy, role = Role.Switch) { black = it },
                        verticalAlignment = Alignment.CenterVertically) {
                        Text("Pure black in dark mode", Modifier.weight(1f))
                        Switch(black, null, enabled = !busy)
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
                                }, Modifier.weight(1f).testTag("rgb-$label").semantics { contentDescription = label; stateDescription = channel.toString() },
                                    enabled = !busy, valueRange = 0f..255f)
                                Text(channel.toString(), Modifier.widthIn(min = 40.dp), textAlign = TextAlign.End)
                            }
                        }
                        Text("Finora adjusts shades for readable text.", style = MaterialTheme.typography.bodySmall)
                    }
                    val preview = displayFormats.copy(day = dateStyle, clock = clockStyle)
                    val sample = java.time.LocalDateTime.of(2027, 12, 31, 17, 5)
                    Text("Date format", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                    Column(Modifier.selectableGroup()) {
                        DateStyle.entries.forEach { option ->
                            val selected = option == dateStyle
                            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("date-" + option.name)
                                .selectable(selected, enabled = !busy, role = Role.RadioButton, onClick = { dateStyle = option }),
                                verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected, null, enabled = !busy)
                                Text(option.label, Modifier.weight(1f).padding(horizontal = 8.dp))
                                Text(sample.format(option.formatter(preview.locale)))
                            }
                        }
                    }
                    Text("Time format", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        ClockStyle.entries.forEachIndexed { index, option ->
                            SegmentedButton(selected = option == clockStyle, onClick = { clockStyle = option },
                                shape = SegmentedButtonDefaults.itemShape(index, ClockStyle.entries.size),
                                modifier = Modifier.testTag("clock-" + option.name), enabled = !busy, icon = {}) {
                                Text(option.label, textAlign = TextAlign.Center)
                            }
                        }
                    }
                    Text(sample.format(preview.stamp), Modifier.testTag("format-preview"))
                    TextButton({ dateStyle = DateStyle.SYSTEM; clockStyle = ClockStyle.SYSTEM
                        mode = DisplayMode.SYSTEM; palette = Palette.DYNAMIC; rgb = Palette.CUSTOM.rgb; black = false },
                        Modifier.fillMaxWidth(), enabled = !busy) { Text("Reset to defaults") }
                }
                if (error) Text("Could not save appearance. Try again.", color = MaterialTheme.colorScheme.error)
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
                }, Modifier.fillMaxWidth().testTag("save-theme").padding(vertical = 8.dp), enabled = !busy) { Text("Save appearance") }
            }
            if (discard) DiscardDialog(close) { discard = false }
        }
    }
}
