package com.personal.login

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.personal.login.data.KeystoreSecretStore
import com.personal.login.system.PermissionChecker
import com.personal.login.ui.OnboardingScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val secretStore = KeystoreSecretStore(this)
        val readyAtLaunch = secretStore.hasMasterPin() &&
            PermissionChecker.checkStatus(this).allRequiredGranted

        setContent {
            MaterialTheme {
                var onboardingDone by remember { mutableStateOf(readyAtLaunch) }
                if (!onboardingDone) {
                    OnboardingScreen(
                        secretStore = secretStore,
                        onCompleted = { onboardingDone = true },
                    )
                } else {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(text = "Log-In Dashboard")
                        }
                    }
                }
            }
        }
    }
}
