package com.monkopedia.ralkalest

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Whose turn it is. Lives as long as the browser process, so it outlasts Rouse unbinding the service. */
class Turn {
    private val request = MutableStateFlow<String?>(null)

    /** What the person was asked to do, or null when it's Claude's turn. */
    val asked: String? get() = request.value

    fun give(message: String) {
        request.value = message
    }

    fun handBack() {
        request.value = null
    }

    /** True once the person has handed back. */
    suspend fun awaitHandBack(timeoutMs: Long): Boolean =
        withTimeoutOrNull(timeoutMs) { request.first { it == null }; true } == true
}
