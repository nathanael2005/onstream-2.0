package com.nate.tv.presentation.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nate.core.data.auth.AuthResult
import com.nate.core.data.auth.AuthSession
import com.nate.core.data.auth.AuthSessionManager
import com.nate.core.domain.repository.MediaRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AuthUiState(
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val infoMessage: String? = null
)

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val authSessionManager: AuthSessionManager,
    private val repository: MediaRepository
) : ViewModel() {

    val session: StateFlow<AuthSession?> = authSessionManager.sessionFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = null
    )

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    fun syncSessionOnLaunch() {
        viewModelScope.launch {
            val clearedStale = authSessionManager.clearStaleSessionIfProjectChanged()
            if (clearedStale) {
                repository.clearLocalUserData()
                return@launch
            }
            val current = authSessionManager.getCurrentSession()
            if (current.isSignedIn) {
                repository.pullCloudUserData()
            }
            // Note: Keep Guest Mode local watchlist/history/resumes intact across launches.
            // Local data is only cleared when explicitly switching accounts or signing out.
        }
    }

    fun signIn(email: String, password: String, onSuccess: () -> Unit) {
        _uiState.value = AuthUiState(isLoading = true)
        viewModelScope.launch {
            when (val res = authSessionManager.signIn(email, password)) {
                is AuthResult.Success -> {
                    repository.clearLocalUserData()
                    repository.pullCloudUserData()
                    _uiState.value = AuthUiState()
                    onSuccess()
                }
                is AuthResult.NeedsConfirmation -> {
                    _uiState.value = AuthUiState(
                        infoMessage = "Please confirm ${res.email} from your inbox, then sign in."
                    )
                }
                is AuthResult.Error -> {
                    _uiState.value = AuthUiState(errorMessage = res.message)
                }
            }
        }
    }

    fun signUp(email: String, password: String, onSuccess: () -> Unit) {
        _uiState.value = AuthUiState(isLoading = true)
        viewModelScope.launch {
            when (val res = authSessionManager.signUp(email, password)) {
                is AuthResult.Success -> {
                    repository.clearLocalUserData()
                    _uiState.value = AuthUiState()
                    onSuccess()
                }
                is AuthResult.NeedsConfirmation -> {
                    _uiState.value = AuthUiState(
                        infoMessage = "Account created! Confirm ${res.email} in your email, then tap Sign In."
                    )
                }
                is AuthResult.Error -> {
                    _uiState.value = AuthUiState(errorMessage = res.message)
                }
            }
        }
    }

    fun continueAsGuest(onSuccess: () -> Unit) {
        _uiState.value = AuthUiState(isLoading = true)
        viewModelScope.launch {
            repository.clearLocalUserData()
            authSessionManager.enterGuestMode()
            _uiState.value = AuthUiState()
            onSuccess()
        }
    }

    fun signOut(onSignedOut: () -> Unit) {
        viewModelScope.launch {
            authSessionManager.signOut()
            repository.clearLocalUserData()
            _uiState.value = AuthUiState()
            onSignedOut()
        }
    }

    fun clearMessages() {
        _uiState.value = AuthUiState()
    }
}
