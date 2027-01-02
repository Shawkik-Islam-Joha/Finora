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
import com.shawkikjoha.finora.BuildConfig
import com.shawkikjoha.finora.R

@Composable
internal fun FinoraMark() {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.ic_launcher_foreground), "Finora", Modifier.size(112.dp),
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
                HorizontalDivider()
                ListItem(headlineContent = { Text("Finora") },
                    supportingContent = { Text("Version " + BuildConfig.VERSION_NAME + " · Build " + BuildConfig.VERSION_CODE) })
                SettingsRow(R.drawable.ic_restore, "Check for updates", "Latest release on GitHub", "updates") { open("/releases/latest") }
                SettingsRow(R.drawable.ic_category_book, "What’s new", "Release notes", "changes") { open("/blob/main/CHANGELOG.md") }
                SettingsRow(R.drawable.ic_category_tag, "Open source license", "MIT · Shawkik Islam Joha", "license") { open("/blob/main/LICENSE") }
                SettingsRow(R.drawable.ic_lock, "Privacy", "How Finora handles your data", "privacy-info") {
                    message = "Finora stores records locally and excludes them from Android backup and device transfer. It has no internet permission.\n\nApp lock protects access and blocks screenshots while enabled. It does not encrypt the database. Android handles biometrics. Optional reminder alerts omit financial details.\n\nYou choose where to save files. ZIP backups are encrypted. Optional automatic backups use a device-protected passphrase and can run while locked. CSV exports and extracted files are readable. Your chosen storage provider may sync them. External links open outside Finora."
                }
                SettingsRow(R.drawable.ic_category_next, "GitHub", "Source code and issues", "repository") { open("") }
            }
        }
        message?.let { detail ->
            AlertDialog(onDismissRequest = { message = null }, text = { Text(detail, Modifier.verticalScroll(rememberScrollState())) },
                confirmButton = { TextButton({ message = null }) { Text("OK") } })
        }
    }
}
