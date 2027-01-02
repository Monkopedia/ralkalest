package com.monkopedia.ralkalest

import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import java.text.Normalizer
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
            // First of all it's cut, since there's no limit to what comes in, and the rest is made for a line.
            said?.take(ENOUGH)?.codePoints()?.forEach { if (unseen(it)) append(' ') else appendCodePoint(it) }
        }.trim().replace(Regex("\\s+"), " ")
        if (line.codePoints().noneMatch(Character::isLetterOrDigit) || UNKNOWN.matches(line) || ours(line)) return null
        val name = if (TECHNICAL.matches(line)) readable(line) else line
        val end = name.codePointCount(0, name.length)
        return if (end <= MOST) name else name.substring(0, name.offsetByCodePoints(0, MOST - 1)).trim() + "…"
    }

    /** "claude-ai" is Claude, and "claude-code" is Claude Code. */
    private fun readable(name: String): String {
        val words = name.split('-', '_').filter { it.isNotEmpty() }
        return words.filterIndexed { i, it -> i == 0 || it !in EXTRA }.joinToString(" ") { it.replaceFirstChar(Char::uppercaseChar) }
    }

    private fun unseen(c: Int) = Character.getType(c).toByte() in UNSEEN || BLANK.any { c in it }

    /** Whether it has the name of the app or of Rouse Context in it, which would make it look like our own words, however it's written. */
    private fun ours(line: String): Boolean {
        // Apart from their accents and other forms, such as wide or bold ones, letters are the same.
        val letters = buildString {
            Normalizer.normalize(line, Normalizer.Form.NFKD).codePoints().filter(Character::isLetterOrDigit).forEach { appendCodePoint(Character.toLowerCase(it)) }
        }
        return OURS.any { it in letters }
    }

    private const val CALLER = "com.rousecontext/caller"
    private const val MOST = 30
    private const val ENOUGH = 200
    private val UNSEEN = setOf(
        Character.CONTROL, Character.FORMAT, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR, Character.SPACE_SEPARATOR,
        Character.SURROGATE, Character.PRIVATE_USE, Character.UNASSIGNED
    )

    /**
     * What shows nothing, though most of it counts as a letter, a mark or a symbol: all that Unicode calls "default ignorable",
     * which has the Hangul fillers and the variation selectors in it, and then the blanks that it doesn't.
     */
    private val BLANK = listOf(
        0x00AD..0x00AD, 0x034F..0x034F, 0x061C..0x061C, 0x115F..0x1160, 0x17B4..0x17B5, 0x180B..0x180F, 0x200B..0x200F, 0x202A..0x202E,
        0x2060..0x206F, 0x3164..0x3164, 0xFE00..0xFE0F, 0xFEFF..0xFEFF, 0xFFA0..0xFFA0, 0xFFF0..0xFFF8, 0x1BCA0..0x1BCA3,
        0x1D173..0x1D17A, 0xE0000..0xE0FFF,
        // Braille, the stand-in for an object, hieroglyphs, Khitan and musical notes
        0x2800..0x2800, 0xFFFC..0xFFFC, 0x13441..0x13442, 0x16FE4..0x16FE4, 0x1D159..0x1D159
    )

    private val OURS = listOf("ralkalest", "rousecontext")

    /** What Rouse calls an AI that gave no name. */
    private val UNKNOWN = Regex("unknown( \\(#\\d+\\))?", RegexOption.IGNORE_CASE)
    private val TECHNICAL = Regex("[a-z0-9]+([-_][a-z0-9]+)*")
    private val EXTRA = setOf("ai", "mcp", "client")
}
