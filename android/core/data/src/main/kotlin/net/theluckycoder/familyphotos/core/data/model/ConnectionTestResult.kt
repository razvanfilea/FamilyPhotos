package net.theluckycoder.familyphotos.core.data.model

sealed interface ConnectionTestResult {
    data object Success : ConnectionTestResult
    data object Unreachable : ConnectionTestResult
    data object InvalidAddress : ConnectionTestResult
}
