package net.theluckycoder.familyphotos.core.data.model.auth

sealed interface LoginResult {
    data object Success : LoginResult
    data object ServerUnreachable : LoginResult
    data object InvalidCredentials : LoginResult
    data object TooManyAttempts : LoginResult
}
