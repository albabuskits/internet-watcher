package com.netscope.admin

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.netscope.admin.ui.AdminDashboardShell
import com.netscope.admin.ui.AdminLoginScreen
import com.netscope.admin.ui.AdminViewModel
import com.netscope.admin.ui.theme.NetScopeAdminTheme

class MainActivity : ComponentActivity() {
    private val viewModel: AdminViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            NetScopeAdminTheme {
                when {
                    !state.initialized -> Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                    !state.session.isSignedIn -> AdminLoginScreen(
                        state = state,
                        onSignIn = viewModel::signIn
                    )
                    else -> AdminDashboardShell(
                        state = state,
                        onRefresh = viewModel::refreshAll,
                        onSignOut = viewModel::signOut,
                        onSearchDevice = viewModel::updateDeviceSearch,
                        onSelectFeedbackFilter = viewModel::selectFeedbackFilter,
                        onUpdateFeedbackStatus = viewModel::updateFeedbackStatus,
                        onClearMessage = viewModel::clearMessage
                    )
                }
            }
        }
    }
}
