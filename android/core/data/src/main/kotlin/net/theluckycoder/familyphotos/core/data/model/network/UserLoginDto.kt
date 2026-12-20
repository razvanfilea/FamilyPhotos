package net.theluckycoder.familyphotos.core.data.model.network

import androidx.annotation.Keep
import androidx.compose.runtime.Immutable

@Immutable
@Keep
data class UserLoginDto(
    val userId: String,
    val password: String,
)