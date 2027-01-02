package com.monkopedia.ralkalest

/**
 * Tries these in order until one opens something, and says whether one did. Each returns false if there's nothing to open. One
 * that fails doesn't count either: an app can be removed or turned off at that moment, or not let others open it.
 */
fun firstToOpen(failed: (Exception) -> Unit, vararg ways: () -> Boolean): Boolean = ways.any { way ->
    try {
        way()
    } catch (e: RuntimeException) {
        failed(e)
        false
    }
}
