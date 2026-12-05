package net.theluckycoder.familyphotos.ui.feature.auth

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import net.theluckycoder.familyphotos.core.data.model.auth.ConnectionTestResult
import net.theluckycoder.familyphotos.core.data.model.auth.LoginResult
import net.theluckycoder.familyphotos.core.data.model.network.UserLoginDto
import net.theluckycoder.familyphotos.core.data.repository.LoginRepository
import javax.inject.Inject

@HiltViewModel
class LoginViewModel @Inject constructor(
    private val loginRepository: LoginRepository,
) : ViewModel() {

    var serverAddress by mutableStateOf("")
        private set
    var userName by mutableStateOf("")
        private set
    val password = TextFieldState()
    var passwordVisible by mutableStateOf(false)
    var isLoading by mutableStateOf(false)
        private set
    var isCheckingConnection by mutableStateOf(false)
        private set
    var connectionStatus by mutableStateOf<ConnectionTestResult?>(null)
        private set
    var loginError by mutableStateOf<LoginResult?>(null)
        private set

    val isFormValid: Boolean
        get() = serverAddress.isNotBlank() && userName.isNotBlank() && password.text.isNotBlank()

    private var serverAddressEdited = false

    init {
        viewModelScope.launch {
            val saved = loginRepository.serverAddress.first()
            if (!serverAddressEdited && saved != null) serverAddress = saved
        }
        viewModelScope.launch {
            snapshotFlow { password.text.toString() }.drop(1).collect { loginError = null }
        }
    }

    fun onServerAddressChange(address: String) {
        serverAddressEdited = true
        serverAddress = address
        loginError = null
        connectionStatus = null
    }

    fun onUserNameChange(name: String) {
        userName = name
        loginError = null
    }

    fun checkConnection() {
        if (isCheckingConnection) return
        isCheckingConnection = true
        loginError = null
        viewModelScope.launch {
            connectionStatus = loginRepository.testServerConnection(serverAddress)
            isCheckingConnection = false
        }
    }

    fun login() {
        if (!isFormValid || isLoading || isCheckingConnection) return
        isLoading = true
        loginError = null
        viewModelScope.launch {
            val result = loginRepository.login(
                serverAddress,
                UserLoginDto(userName.lowercase().trim(), password.text.trim().toString())
            )
            isLoading = false
            if (result == LoginResult.Success) {
                password.clearText()
            } else {
                loginError = result
            }
        }
    }
}
