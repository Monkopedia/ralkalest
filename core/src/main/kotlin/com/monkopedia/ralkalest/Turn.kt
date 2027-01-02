package com.monkopedia.ralkalest

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** Whose turn it is. Lives as long as the browser process, so it outlasts Rouse unbinding the service. */
class Turn {
    /** What the person was asked to do, and the name of the AI that asks, if it gave one. Each one is a new object, even with the same words. */
    class Request(val message: String, val from: String? = null) {
        /** The AI that asks, to put into a sentence. */
        val ai get() = named ?: "your AI"

        /** The same at the start of one. */
        val title get() = "${named ?: "Your AI"} needs you"

        /** A name that's written from right to left would turn the words around it too, so it's set apart (U+2068 and U+2069). */
        private val named get() = from?.let { "\u2068$it\u2069" }

        /** Whether Android showed them a notification about it. */
        @Volatile var notified = false

        /** Whether the person has answered the message in the browser. */
        @Volatile var told = false
    }

    private val request = MutableStateFlow<Request?>(null)

    /** The person's turn, or null when it's Claude's. */
    val current: StateFlow<Request?> = request.asStateFlow()

    /** What the person was asked to do, or null when it's Claude's turn. */
    val asked: String? get() = request.value?.message

    /** Whether the last turn ended with the person saying they didn't do it. */
    @Volatile var declined = false
        private set

    /** Whether Claude still has to hear that. */
    @Volatile var unheard = false

    fun give(message: String, from: String? = null) {
        declined = false
        request.value = Request(message, from)
    }

    fun handBack(undone: Boolean = false) {
        declined = undone
        unheard = undone
        request.value = null
    }

    /** True once the person has handed back. */
    suspend fun awaitHandBack(timeoutMs: Long): Boolean =
        withTimeoutOrNull(timeoutMs) { request.first { it == null }; true } == true
}
