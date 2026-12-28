package com.wolfplayz.obsremote.ui

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.wolfplayz.obsremote.ObsApp
import com.wolfplayz.obsremote.data.model.ConnStatus
import com.wolfplayz.obsremote.data.model.ObsAlert
import com.wolfplayz.obsremote.ui.theme.ObsColors
import com.wolfplayz.obsremote.ui.theme.ObsRemoteTheme
import kotlinx.coroutines.flow.first

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val app = application as ObsApp

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerForActivityResult(ActivityResultContracts.RequestPermission()) { }
                .launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        setContent {
            ObsRemoteTheme {
                val state by app.repository.state.collectAsState()
                val keepScreenOn by app.settings.keepScreenOn.collectAsState(initial = true)

                SideEffect {
                    if (keepScreenOn) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                }

                val snackbarHostState = remember { SnackbarHostState() }
                LaunchedEffect(Unit) {
                    app.repository.alerts.collect { alert ->
                        when (alert) {
                            is ObsAlert.Info -> snackbarHostState.showSnackbar(alert.message)
                            is ObsAlert.RequestFailed -> snackbarHostState.showSnackbar(alert.message)
                            else -> Unit
                        }
                    }
                }

                Box(Modifier.fillMaxSize()) {
                    val showDashboard =
                        state.status == ConnStatus.CONNECTED || state.status == ConnStatus.CONNECTING
                    if (showDashboard) {
                        MainScreen(
                            repository = app.repository,
                            settings = app.settings,
                            snackbarHostState = snackbarHostState,
                        )
                    } else {
                        ConnectScreen(repository = app.repository, settings = app.settings)
                    }
                    // Custom-styled banner: Material3's default snackbar uses a
                    // light container, but our typography renders text white —
                    // producing an unreadable white-on-white bar that also sat
                    // on top of the title bar. Dark panel + inset below the
                    // status bar and top bar keeps it readable.
                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.statusBars)
                            .padding(top = 54.dp, start = 12.dp, end = 12.dp),
                        snackbar = { data ->
                            Snackbar(
                                data,
                                containerColor = ObsColors.Panel,
                                contentColor = ObsColors.TextPrimary,
                                shape = RoundedCornerShape(8.dp),
                            )
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun ObserveFirstError(): String? {
    val app = LocalContext.current.applicationContext as ObsApp
    val state by app.repository.state.collectAsState()
    return state.error?.takeIf { state.status == ConnStatus.ERROR }
}

@Composable
fun rememberInitialActiveProfile(): String? {
    val app = LocalContext.current.applicationContext as ObsApp
    var id by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { id = app.settings.activeProfileId.first() }
    return id
}
