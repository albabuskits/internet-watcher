package com.netscope.admin.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.netscope.admin.data.AdminPreferences
import com.netscope.admin.data.AdminSession
import com.netscope.admin.data.AdminSummary
import com.netscope.admin.data.AppInstallRow
import com.netscope.admin.data.FeedbackRow
import com.netscope.admin.data.SupabaseAdminApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AdminUiState(
    val initialized: Boolean = false,
    val session: AdminSession = AdminSession(),
    val isLoading: Boolean = false,
    val isSigningIn: Boolean = false,
    val error: String? = null,
    val statusMessage: String? = null,
    val summary: AdminSummary = AdminSummary(),
    val installs: List<AppInstallRow> = emptyList(),
    val feedback: List<FeedbackRow> = emptyList(),
    val deviceSearch: String = "",
    val feedbackFilter: String = "ALL"
)

class AdminViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = AdminPreferences(application)
    private val api = SupabaseAdminApi()

    private val _uiState = MutableStateFlow(AdminUiState())
    val uiState: StateFlow<AdminUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val saved = prefs.session.first()
            _uiState.update { it.copy(initialized = true, session = saved) }
            if (saved.isSignedIn) {
                refreshAll()
            }
        }
    }

    fun signIn(supabaseUrl: String, anonKey: String, email: String, password: String) {
        if (_uiState.value.isSigningIn) return
        _uiState.update { it.copy(isSigningIn = true, error = null, statusMessage = null) }
        viewModelScope.launch {
            val result = api.signIn(supabaseUrl, anonKey, email, password)
            result.fold(
                onSuccess = { session ->
                    prefs.saveSession(session)
                    _uiState.update {
                        it.copy(
                            isSigningIn = false,
                            session = session,
                            error = null
                        )
                    }
                    refreshAll()
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            isSigningIn = false,
                            error = error.message ?: "Sign-in failed."
                        )
                    }
                }
            )
        }
    }

    fun signOut() {
        viewModelScope.launch {
            prefs.clearAuthTokens()
            _uiState.update {
                it.copy(
                    session = it.session.copy(accessToken = "", refreshToken = ""),
                    summary = AdminSummary(),
                    installs = emptyList(),
                    feedback = emptyList(),
                    error = null,
                    statusMessage = "Signed out."
                )
            }
        }
    }

    fun updateDeviceSearch(query: String) {
        _uiState.update { it.copy(deviceSearch = query) }
    }

    fun selectFeedbackFilter(filter: String) {
        _uiState.update { it.copy(feedbackFilter = filter) }
    }

    fun clearMessage() {
        _uiState.update { it.copy(statusMessage = null, error = null) }
    }

    fun refreshAll() {
        val currentSession = _uiState.value.session
        if (!currentSession.isSignedIn || _uiState.value.isLoading) return
        _uiState.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            var activeSession = currentSession
            var summaryRes = api.fetchSummary(activeSession)
            if (summaryRes.exceptionOrNull() is SupabaseAdminApi.UnauthorizedException) {
                val refreshed = api.refreshSession(activeSession).getOrNull()
                if (refreshed != null) {
                    activeSession = refreshed
                    prefs.saveSession(refreshed)
                    _uiState.update { it.copy(session = refreshed) }
                    summaryRes = api.fetchSummary(activeSession)
                }
            }

            if (summaryRes.isFailure) {
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = summaryRes.exceptionOrNull()?.message ?: "Failed to load admin summary."
                    )
                }
                return@launch
            }

            val installsRes = api.fetchInstalls(activeSession)
            val feedbackRes = api.fetchFeedback(activeSession)

            _uiState.update {
                it.copy(
                    isLoading = false,
                    summary = summaryRes.getOrDefault(it.summary),
                    installs = installsRes.getOrDefault(it.installs),
                    feedback = feedbackRes.getOrDefault(it.feedback),
                    error = installsRes.exceptionOrNull()?.message ?: feedbackRes.exceptionOrNull()?.message
                )
            }
        }
    }

    fun updateFeedbackStatus(id: Long, newStatus: String) {
        val session = _uiState.value.session
        if (!session.isSignedIn) return
        viewModelScope.launch {
            val result = api.updateFeedbackStatus(session, id, newStatus)
            result.fold(
                onSuccess = {
                    _uiState.update { prev ->
                        val updated = prev.feedback.map { row ->
                            if (row.id == id) row.copy(status = newStatus) else row
                        }
                        val openCount = updated.count { it.status == "OPEN" }
                        prev.copy(
                            feedback = updated,
                            summary = prev.summary.copy(openFeedback = openCount),
                            statusMessage = "Marked feedback #$id as $newStatus"
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(error = error.message ?: "Failed to update feedback status.")
                    }
                }
            )
        }
    }
}
