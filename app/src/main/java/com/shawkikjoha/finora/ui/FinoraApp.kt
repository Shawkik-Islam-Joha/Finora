package com.shawkikjoha.finora.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shawkikjoha.finora.R
import com.shawkikjoha.finora.domain.AccountRepository
import com.shawkikjoha.finora.domain.CategoryRepository
import com.shawkikjoha.finora.ui.accounts.AccountsRoute
import com.shawkikjoha.finora.ui.categories.CategoriesRoute

private enum class Destination(val label: Int, val icon: Int) {
    HOME(R.string.nav_home, R.drawable.ic_home),
    ACTIVITY(R.string.nav_activity, R.drawable.ic_activity),
    ACCOUNTS(R.string.nav_accounts, R.drawable.ic_accounts),
    INSIGHTS(R.string.nav_insights, R.drawable.ic_insights),
    MORE(R.string.nav_more, R.drawable.ic_more)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FinoraApp(accounts: AccountRepository, categories: CategoryRepository) {
    var selectedName by rememberSaveable { mutableStateOf(Destination.HOME.name) }
    var showCategories by rememberSaveable { mutableStateOf(false) }
    val selected = Destination.valueOf(selectedName)
    BackHandler(enabled = selected != Destination.HOME) {
        if (showCategories) showCategories = false else selectedName = Destination.HOME.name
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    val title = when {
                        showCategories -> R.string.categories
                        selected == Destination.HOME -> R.string.app_name
                        else -> selected.label
                    }
                    Text(stringResource(title))
                },
                navigationIcon = {
                    if (showCategories) {
                        IconButton(onClick = { showCategories = false }) {
                            Icon(painterResource(R.drawable.ic_category_back), stringResource(R.string.back_to_more))
                        }
                    }
                },
            )
        },
        bottomBar = {
            NavigationBar {
                Destination.entries.forEach { destination ->
                    NavigationBarItem(
                        selected = selected == destination,
                        onClick = {
                            showCategories = false
                            selectedName = destination.name
                        },
                        icon = { Icon(painterResource(destination.icon), contentDescription = null) },
                        label = { Text(stringResource(destination.label)) },
                        modifier = Modifier.testTag("nav-" + destination.name.lowercase(java.util.Locale.ROOT))
                    )
                }
            }
        }
    ) { insets ->
        if (showCategories) {
            CategoriesRoute(categories, Modifier.fillMaxSize().padding(insets))
            return@Scaffold
        }
        if (selected == Destination.ACCOUNTS) {
            AccountsRoute(accounts, Modifier.fillMaxSize().padding(insets))
            return@Scaffold
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(insets)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            when (selected) {
                Destination.HOME -> HomeScreen { selectedName = Destination.ACTIVITY.name }
                Destination.ACTIVITY -> EmptyScreen(R.drawable.ic_activity, R.string.empty_activity, R.string.empty_activity_detail)
                Destination.ACCOUNTS -> Unit
                Destination.INSIGHTS -> EmptyScreen(R.drawable.ic_insights, R.string.empty_insights, R.string.empty_insights_detail)
                Destination.MORE -> MoreScreen { showCategories = true }
            }
        }
    }
}

@Composable
private fun HomeScreen(onActivity: () -> Unit) {
    Text(stringResource(R.string.overview), style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.SemiBold)
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.available_balance), style = MaterialTheme.typography.labelLarge)
            Text(stringResource(R.string.unrecorded_value), style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.no_financial_data), style = MaterialTheme.typography.bodyMedium)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SummaryCard(R.string.income, Modifier.weight(1f))
        SummaryCard(R.string.expenses, Modifier.weight(1f))
    }
    SummaryCard(R.string.savings, Modifier.fillMaxWidth())
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Text(stringResource(R.string.recent_activity), style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f))
        TextButton(onClick = onActivity) { Text(stringResource(R.string.view_activity)) }
    }
    EmptyScreen(R.drawable.ic_activity, R.string.empty_activity, R.string.empty_activity_detail)
}

@Composable
private fun SummaryCard(label: Int, modifier: Modifier = Modifier) {
    Card(modifier = modifier, colors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surfaceVariant
    )) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(label), style = MaterialTheme.typography.labelLarge)
            Text(stringResource(R.string.unrecorded_value), style = MaterialTheme.typography.headlineSmall)
        }
    }
}

@Composable
private fun EmptyScreen(icon: Int, title: Int, detail: Int) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(32.dp),
                tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(title), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(detail), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun MoreScreen(onCategories: () -> Unit) {
    Text(stringResource(R.string.more_heading), style = MaterialTheme.typography.headlineSmall)
    Card(onClick = onCategories, modifier = Modifier.fillMaxWidth()) {
        ListItem(
            headlineContent = { Text(stringResource(R.string.categories)) },
            supportingContent = { Text(stringResource(R.string.categories_detail)) },
            leadingContent = { Icon(painterResource(R.drawable.ic_category_tag), null) },
            trailingContent = { Icon(painterResource(R.drawable.ic_category_next), null) },
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        )
    }
    EmptyScreen(R.drawable.ic_accounts, R.string.savings_assets, R.string.savings_assets_detail)
    EmptyScreen(R.drawable.ic_more, R.string.privacy, R.string.privacy_detail)
    Text(stringResource(R.string.foundation_version), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}
