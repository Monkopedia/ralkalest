package com.monkopedia.ralkalest

import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import kotlinx.serialization.json.JsonObject

/**
 * What to call the AI that hands over a tab, or null if it didn't say, and then it's "your AI". It's text from outside, so it's
 * only ever shown, on one line and not for long.
 */
object AiName {
    /**
     * Rouse Context speaks for every AI and introduces itself. If the person lets it share the AI's name, that comes with each
     * call, in [meta]. Another MCP client gives its own name as it connects, in [client].
     */
    fun of(meta: JsonObject?, client: Implementation?): String? =
        tidy(meta?.obj(CALLER)?.str("client_name")) ?: tidy(client?.title) ?: tidy(client?.name)

    internal fun tidy(said: String?): String? {
        val line = buildString {
            // Anything that isn't seen could change how the words around it read: line ends, control and direction characters.
            said?.codePoints()?.forEach { if (Character.getType(it).toByte() in UNSEEN) append(' ') else appendCodePoint(it) }
        }.trim().replace(Regex("\\s+"), " ")
        if (line.none(Char::isLetterOrDigit) || NOBODY.matches(line)) return null
        val name = if (TECHNICAL.matches(line)) readable(line) else line
        val end = name.codePointCount(0, name.length)
        return if (end <= MOST) name else name.substring(0, name.offsetByCodePoints(0, MOST - 1)).trim() + "…"
    }

    /** "claude-ai" is Claude, and "claude-code" is Claude Code. */
    private fun readable(name: String): String {
        val words = name.split('-', '_').filter { it.isNotEmpty() }
        return words.filterIndexed { i, it -> i == 0 || it !in EXTRA }.joinToString(" ") { it.replaceFirstChar(Char::uppercaseChar) }
    }

    private const val CALLER = "com.rousecontext/caller"
    private const val MOST = 30
    private val UNSEEN = setOf(
        Character.CONTROL, Character.FORMAT, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR, Character.SPACE_SEPARATOR,
        Character.SURROGATE, Character.PRIVATE_USE, Character.UNASSIGNED
    )

    /** Rouse's own name, and what it calls an AI that gave none. */
    private val NOBODY = Regex("rouse context|unknown( \\(#\\d+\\))?", RegexOption.IGNORE_CASE)
    private val TECHNICAL = Regex("[a-z0-9]+([-_][a-z0-9]+)*")
    private val EXTRA = setOf("ai", "mcp", "client")
}
