package net.theluckycoder.familyphotos.core.data.model.auth

sealed interface ConnectionTestResult {
    data object Success : ConnectionTestResult
    data object Unreachable : ConnectionTestResult
    data object InvalidAddress : ConnectionTestResult
}
