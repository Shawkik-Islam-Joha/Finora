package com.shawkikjoha.finora.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.shawkikjoha.finora.R

@Composable
internal fun FinoraMark() {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.ic_finora_mark), "Finora", Modifier.size(76.dp),
            tint = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
internal fun SettingsRow(icon: Int, title: String, subtitle: String, tag: String,
    enabled: Boolean = true, action: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(subtitle) },
        leadingContent = { Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary) },
        modifier = Modifier.fillMaxWidth().testTag(tag).clickable(enabled = enabled, onClick = action)
    )
}

@Composable
internal fun PageTitle(title: String, close: () -> Unit, tag: String, extra: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(close, Modifier.testTag(tag)) { Icon(painterResource(R.drawable.ic_category_back), "Back") }
        Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        extra()
    }
}

@Composable
internal fun AboutScreen(close: () -> Unit, launch: (Intent) -> Unit = LocalContext.current::startActivity) {
    var preferences by rememberSaveable { mutableStateOf(false) }
    var checkNow by rememberSaveable { mutableStateOf(false) }
    if (preferences) {
        UpdatePreferences({ preferences = false; checkNow = false }, checkNow)
        return
    }
    val info = remember { ReleaseInfo.installed() }
    val previews = includePrereleases()
    val repo = "https://github.com/Shawkik-Islam-Joha/Finora"
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    fun open(path: String) {
        try {
            launch(Intent(Intent.ACTION_VIEW, Uri.parse(repo + path)))
        } catch (_: ActivityNotFoundException) {
            message = "No browser is available. Open " + repo + path
        } catch (_: SecurityException) {
            message = "Android blocked this link. Open " + repo + path
        }
    }
    FeaturePage(close) {
        Column {
            PageTitle("About", close, "about-close")
            Column(Modifier.verticalScroll(rememberScrollState())) {
                FinoraMark()
                Text("Finora", Modifier.align(Alignment.CenterHorizontally),
                    style = MaterialTheme.typography.headlineSmall)
                Text("Version ${info.version} · Build ${info.build}", Modifier.align(Alignment.CenterHorizontally).padding(8.dp))
                ListItem(headlineContent = { Text("${info.channel} build") },
                    supportingContent = { Text("Release date · ${info.releaseDate}") })
                ListItem(headlineContent = { Text("Package") }, supportingContent = { Text(info.packageName) })
                ListItem(headlineContent = { Text("Developer") }, supportingContent = { Text(info.developer) })
                AboutHeading("Updates")
                SettingsRow(R.drawable.ic_restore, "Check for updates",
                    if (previews) "Check GitHub including previews" else "Check GitHub for stable releases", "updates") {
                    checkNow = true
                    preferences = true
                }
                SettingsRow(R.drawable.ic_category_book, "What’s new", "Highlights in this build", "changes") {
                    message = "What’s new in this build\n\n• Choose from dropdown menus in compact forms.\n\n• Enter your PIN on Finora’s keypad.\n\n• Schedule encrypted backups and keep two verified copies.\n\n• Import transactions from CSV or JSON in Activity. Review duplicates and new accounts before saving.\n\n• Check for signed updates in About.\n\n• See a theme-aware Finora icon in More and About."
                }
                SettingsRow(R.drawable.ic_category_book, "Release history", "Versions and notes on GitHub", "release-history") { open("/releases") }
                SettingsRow(R.drawable.ic_settings, "Update preferences",
                    if (previews) "Include prereleases" else "Stable releases only", "update-preferences") { preferences = true }
                AboutHeading("Project and privacy")
                SettingsRow(R.drawable.ic_category_tag, "Open source license", "MIT · ${info.developer}", "license") { open("/blob/main/LICENSE") }
                SettingsRow(R.drawable.ic_lock, "Privacy", "How Finora handles your data", "privacy-info") {
                    message = "Finora stores records locally and excludes them from Android backup and device transfer. Network access is limited to app updates. Finora checks GitHub for public releases weekly by default. Change the frequency or turn off automatic checks in Settings → App updates. GitHub sees your IP address. Downloads need approval and may use GitHub’s asset server. Finora sends no financial records or account identifiers. Android asks before installation.\n\nApp lock protects access and blocks screenshots while enabled. It does not encrypt the database. Android handles biometrics. Optional reminder alerts omit financial details.\n\nYou choose where to save files. ZIP backups are encrypted. Optional automatic backups use a device-protected passphrase and can run while locked. CSV exports and extracted files are readable. Your chosen storage provider may sync them. External links open outside Finora."
                }
                SettingsRow(R.drawable.ic_category_next, "GitHub", "Source code", "repository") { open("") }
                SettingsRow(R.drawable.ic_info, "Report an issue", "Keep financial details private", "report-issue") { open("/issues/new") }
            }
        }
        message?.let { detail ->
            AlertDialog(onDismissRequest = { message = null }, text = { Text(detail, Modifier.verticalScroll(rememberScrollState())) },
                confirmButton = { TextButton({ message = null }) { Text("OK") } })
        }
    }
}

@Composable
private fun AboutHeading(title: String) {
    HorizontalDivider()
    Text(title, Modifier.padding(16.dp).semantics { heading() },
        style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
}
