@file:OptIn(ExperimentalMaterial3Api::class)

package com.whyuspendmf.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.whyuspendmf.app.R

@Composable
fun AppRoot(vm: AppViewModel, unlock: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.message) {
        val msg = state.message
        if (msg != null) {
            snackbar.showSnackbar(msg)    // clear only after it was shown; clearing first cancels it
            vm.say(null)
        }
    }
    if (state.locked) {
        LockedScreen(snackbar, unlock)
    } else {
        MainScaffold(state, vm, snackbar)
    }
    state.pendingImport?.let { p ->
        AlertDialog(
            onDismissRequest = { vm.confirmImport(false) },
            title = { Text("Replace everything on this phone?") },
            text = {
                Text("Backup from ${shortDate(p.info.exportedAt)}: ${p.info.connections} connections, " +
                    "${p.info.accounts} accounts, ${p.info.transactions} transactions. Whatever is on this phone now is erased.")
            },
            confirmButton = { TextButton(onClick = { vm.confirmImport(true) }) { Text("Restore") } },
            dismissButton = { TextButton(onClick = { vm.confirmImport(false) }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun LockedScreen(snackbar: SnackbarHostState, unlock: () -> Unit) {
    LaunchedEffect(Unit) { unlock() }
    Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("WhyUSpendMF", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(8.dp))
            Text("Locked. Your data stays encrypted on this phone.", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(24.dp))
            Button(onClick = unlock) { Text("Unlock") }
        }
    }
}

@Composable
internal fun MainScaffold(state: UiState, vm: AppViewModel, snackbar: SnackbarHostState) {
    BackHandler(enabled = state.tab == Tab.MORE && state.page != Page.MENU) { vm.openPage(Page.MENU) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (state.tab == Tab.MORE) state.page.title else if (state.tab == Tab.HOME) "WhyUSpendMF" else state.tab.label) },
                navigationIcon = {
                    if (state.tab == Tab.MORE && state.page != Page.MENU) TextButton(onClick = { vm.openPage(Page.MENU) }) { Text("‹") }
                },
                actions = {
                    if (state.busy || state.syncing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    IconButton(onClick = { vm.syncNow() }, enabled = !state.syncing) {
                        Icon(painterResource(R.drawable.ic_refresh), contentDescription = "Sync now")
                    }
                },
            )
        },
        bottomBar = {
            // Dark purple bar, the same in light and dark theme: white for the open tab, lavender for the rest.
            NavigationBar(
                modifier = Modifier.background(Brush.verticalGradient(listOf(NavPurpleTop, NavPurpleBottom))),
                containerColor = Color.Transparent,
                contentColor = Color.White,
                tonalElevation = 0.dp,
            ) {
                Tab.entries.forEach { tab ->
                    NavigationBarItem(
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Color.White,
                            selectedTextColor = Color.White,
                            indicatorColor = NavPurpleIndicator,
                            unselectedIconColor = NavLavender,
                            unselectedTextColor = NavLavender,
                        ),
                        selected = state.tab == tab,
                        onClick = { vm.selectTab(tab) },
                        icon = {
                            val unread = state.summary?.unreadAlerts ?: 0
                            if (tab == Tab.MORE && unread > 0) {
                                BadgedBox(badge = { Badge { Text("$unread") } }) { Icon(painterResource(tab.icon), tab.label) }
                            } else {
                                Icon(painterResource(tab.icon), tab.label)
                            }
                        },
                        label = { Text(tab.label, fontWeight = if (state.tab == tab) FontWeight.SemiBold else FontWeight.Normal) },
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (state.tab) {
                Tab.HOME -> HomeScreen(state, vm)
                Tab.ACTIVITY -> ActivityScreen(state, vm)
                Tab.BUDGET -> BudgetScreen(state, vm)
                Tab.INVEST -> InvestScreen(state, vm)
                Tab.MORE -> MoreScreen(state, vm)
            }
        }
    }
}
