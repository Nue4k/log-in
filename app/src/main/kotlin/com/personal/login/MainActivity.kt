package com.personal.login

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.personal.login.data.KeystoreSecretStore
import com.personal.login.data.SqliteBridge
import com.personal.login.system.PermissionChecker
import com.personal.login.ui.DashboardScreen
import com.personal.login.ui.OnboardingScreen
import com.personal.login.ui.PeekPinScreen
import com.personal.login.ui.RuleEditorScreen
import java.time.LocalDate

private sealed class AppRoute {
    data object Onboarding : AppRoute()
    data object Dashboard : AppRoute()
    data class RuleEditor(val existingPackageName: String?) : AppRoute()
    data object PeekPin : AppRoute()
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val secretStore = KeystoreSecretStore(this)
        val sqliteBridge = SqliteBridge.getInstance(this)
        sqliteBridge.pruneOldLogs(LocalDate.now().minusDays(90).toString())

        val readyAtLaunch = secretStore.hasMasterPin() &&
            PermissionChecker.checkStatus(this).allRequiredGranted
        val openPeekPin = readyAtLaunch && intent?.getBooleanExtra(EXTRA_OPEN_PEEK_PIN, false) == true

        setContent {
            MaterialTheme {
                var route by remember {
                    mutableStateOf<AppRoute>(
                        when {
                            !readyAtLaunch -> AppRoute.Onboarding
                            openPeekPin -> AppRoute.PeekPin
                            else -> AppRoute.Dashboard
                        },
                    )
                }
                when (val current = route) {
                    AppRoute.Onboarding -> OnboardingScreen(
                        secretStore = secretStore,
                        onCompleted = { route = AppRoute.Dashboard },
                    )
                    AppRoute.Dashboard -> DashboardScreen(
                        sqliteBridge = sqliteBridge,
                        secretStore = secretStore,
                        onAddApp = { route = AppRoute.RuleEditor(existingPackageName = null) },
                        onEditApp = { pkg -> route = AppRoute.RuleEditor(existingPackageName = pkg) },
                        onPeekPin = { route = AppRoute.PeekPin },
                        onFixPermissions = { route = AppRoute.Onboarding },
                    )
                    is AppRoute.RuleEditor -> RuleEditorScreen(
                        sqliteBridge = sqliteBridge,
                        existingPackageName = current.existingPackageName,
                        onDone = { route = AppRoute.Dashboard },
                    )
                    AppRoute.PeekPin -> PeekPinScreen(
                        secretStore = secretStore,
                        onBack = { route = AppRoute.Dashboard },
                    )
                }
            }
        }
    }

    companion object {
        const val EXTRA_OPEN_PEEK_PIN = "extra_open_peek_pin"
    }
}
