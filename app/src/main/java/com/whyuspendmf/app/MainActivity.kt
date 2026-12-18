package com.whyuspendmf.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.plaid.link.OpenPlaidLink
import com.plaid.link.Plaid
import com.plaid.link.PlaidSession
import com.plaid.link.configuration.linkTokenConfiguration
import com.whyuspendmf.app.security.BiometricGate
import com.whyuspendmf.app.ui.AppRoot
import com.whyuspendmf.app.ui.AppViewModel
import com.whyuspendmf.app.ui.UiEvent
import com.whyuspendmf.app.ui.WhyUSpendTheme
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue

/**
 * FragmentActivity because BiometricPrompt needs one. All result launchers are fields, so a
 * result that arrives after Android restarts the app (common during bank OAuth sign-in) is
 * still delivered, as Plaid's sample recommends.
 */
class MainActivity : FragmentActivity() {
    private val vm: AppViewModel by viewModels()
    private var stoppedAt = 0L

    private val openLink: ActivityResultLauncher<PlaidSession> =
        registerForActivityResult(OpenPlaidLink()) { vm.onLinkResult(it) }
    private val createBackup = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { vm.onExportUri(it) }
    private val openBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { vm.onImportUri(it) }
    private val createCsv = registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { vm.onCsvUri(it) }
    private val pickOfferShot = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { vm.onOfferScreenshot(it) }
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // No screenshots, screen recording or app-switcher previews of your balances.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                vm.events.collect { e ->
                    when (e) {
                        is UiEvent.OpenLink -> {
                            val config = linkTokenConfiguration { this.token = e.token }
                            openLink.launch(Plaid.createPlaidLinkSession(this@MainActivity, config))
                        }
                        is UiEvent.CreateBackupFile -> createBackup.launch(e.name)
                        is UiEvent.OpenBackupFile -> openBackup.launch(arrayOf("*/*"))
                        is UiEvent.CreateCsvFile -> createCsv.launch(e.name)
                        is UiEvent.PickOfferScreenshot -> pickOfferShot.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        is UiEvent.AskNotifications -> if (Build.VERSION.SDK_INT >= 33 &&
                            ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.POST_NOTIFICATIONS) !=
                            PackageManager.PERMISSION_GRANTED) {
                            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                }
            }
        }

        setContent {
            val themeFlow = remember { vm.state.map { it.theme }.distinctUntilChanged() }
            val theme by themeFlow.collectAsState(initial = vm.state.value.theme)
            WhyUSpendTheme(theme) {
                AppRoot(vm = vm, unlock = ::unlock)
            }
        }
    }

    private fun unlock() {
        if (!BiometricGate.available(this)) {
            vm.say("Set a screen lock (PIN, pattern or password) on this phone to use WhyUSpendMF.")
            return
        }
        BiometricGate.authenticate(this, "Unlock WhyUSpendMF", onSuccess = { vm.unlocked() }) { msg -> vm.say(msg) }
    }

    override fun onStop() {
        super.onStop()
        stoppedAt = SystemClock.elapsedRealtime()
    }

    override fun onStart() {
        super.onStart()
        val away = SystemClock.elapsedRealtime() - stoppedAt
        if (stoppedAt != 0L && !vm.linkInProgress && !vm.pickingFile && away > LOCK_AFTER_MS) vm.lock()
    }

    companion object {
        private const val LOCK_AFTER_MS = 60_000L
    }
}
