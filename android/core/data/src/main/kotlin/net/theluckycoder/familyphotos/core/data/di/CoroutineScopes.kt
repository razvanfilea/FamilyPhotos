package net.theluckycoder.familyphotos.core.data.di

import kotlinx.coroutines.CoroutineScope

interface DefaultCoroutineScope : CoroutineScope
interface IOCoroutineScope : CoroutineScope
internal interface MainCoroutineScope : CoroutineScope
