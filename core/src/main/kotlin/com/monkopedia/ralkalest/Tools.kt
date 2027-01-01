package com.monkopedia.ralkalest

import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.server.ServerOptions
import io.modelcontextprotocol.kotlin.sdk.types.CallToolRequest
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.ImageContent
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import io.modelcontextprotocol.kotlin.sdk.types.ServerCapabilities
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The six MCP tools. [askPerson] posts the "your turn" notification if it may. [unseen] is why the person has none, or
 * null if they do. That's no error, since the browser shows it too, but Claude should know that they may not have noticed.
 */
class Tools(
    private val browser: Browser, private val turn: Turn, private val askPerson: (Turn.Request) -> Unit,
    private val unseen: (Turn.Request) -> String? = { null }
) {

    fun server(): Server = Server(
        Implementation("ralkalest", "0.1"),
        ServerOptions(ServerCapabilities(tools = ServerCapabilities.Tools(listChanged = false)))
    ).apply {
        tool("open", "Opens a web address in Claude's tab of the person's browser and waits for it to load.",
            listOf("url"), "url" to "string") { listOf(TextContent(browser.open(it.need("url")))) }
        tool("read", "Reads the page in Claude's tab as text. Things that can be clicked or typed in carry a [ref=N]. " +
            "Long pages come in parts: pass offset to go on.",
            emptyList(), "offset" to "integer") { listOf(TextContent(browser.read(it.str("offset")?.toIntOrNull() ?: 0))) }
        tool("click", "Clicks the element with this ref from the last read. If that opens a new tab, Claude goes on in that one.",
            listOf("ref"), "ref" to "integer") { listOf(TextContent(browser.click(it.ref()))) }
        tool("type", "Replaces the text of the field with this ref. submit=true presses Enter afterwards. " +
            "Never type a password; use your_turn.",
            listOf("ref", "text"), "ref" to "integer", "text" to "string", "submit" to "boolean") {
            listOf(TextContent(browser.type(it.ref(), it.need("text"), it.str("submit") == "true")))
        }
        tool("screenshot", "Takes a picture of the page in Claude's tab. Works off screen too.",
            emptyList()) { listOf(ImageContent(data = browser.screenshot(), mimeType = "image/jpeg")) }
        addTool(
            "your_turn", "Hands the tab to the person for a step only they can do, such as signing in, and notifies them unless that's off. " +
                "message says what to do. Waits up to 20 seconds for them to hand it back; if they're not done, " +
                "call it again without a message to keep waiting. No other tool works during their turn.",
            schema(emptyList(), "message" to "string")
        ) { request ->
            guard {
                val client = this@apply.sessions[sessionId]?.clientVersion
                listOf(TextContent(yourTurn(request.args().str("message")) { AiName.of(request.meta?.json, client) }))
            }
        }
    }

    private suspend fun yourTurn(message: String?, name: () -> String?): String {
        if (turn.asked == null) {
            if (message == null) return if (turn.declined) declined() else "It's already Claude's turn."
            // They did that while Claude wasn't waiting. It should know before it asks for anything else.
            if (turn.unheard) return declined() + " This message wasn't shown to them; call your_turn again if they still need to see it."
            if (!browser.hasTab()) throw CdpException("no page is open to hand over; use open first")
            turn.give(message, name())
            browser.letGo()
            turn.current.value?.let(askPerson)
        }
        return when {
            !turn.awaitHandBack(WAIT_MS) -> "Still their turn. Call your_turn again without a message to keep waiting." +
                (turn.current.value?.let(unseen)?.let { " $it They see it only in Ralkalest, so tell them yourself that a tab is waiting there." } ?: "")
            turn.declined -> declined()
            else -> "They handed it back. Read the page again, since it may have changed."
        }
    }

    private fun declined(): String {
        turn.unheard = false
        return "They handed it back without doing it. Don't ask for the same thing again right away."
    }

    private fun Server.tool(
        name: String, description: String, required: List<String>, vararg props: Pair<String, String>,
        run: suspend (JsonObject) -> List<io.modelcontextprotocol.kotlin.sdk.types.ContentBlock>
    ) = addTool(name, description, schema(required, *props)) { request ->
        guard {
            turn.asked?.let { throw CdpException("it's the person's turn ($it). Call your_turn to wait for them") }
            run(request.args())
        }
    }

    private suspend fun guard(run: suspend () -> List<io.modelcontextprotocol.kotlin.sdk.types.ContentBlock>): CallToolResult = try {
        CallToolResult(content = withContext(Dispatchers.IO) { run() })
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        CallToolResult(content = listOf(TextContent(e.message ?: e.javaClass.simpleName)), isError = true)
    }

    private fun CallToolRequest.args() = arguments ?: JsonObject(emptyMap())
    private fun JsonObject.need(key: String) = str(key) ?: throw IllegalArgumentException("$key is missing")
    private fun JsonObject.ref() = need("ref").toIntOrNull() ?: throw IllegalArgumentException("ref must be a number from read")

    private fun schema(required: List<String>, vararg props: Pair<String, String>) = ToolSchema(
        properties = buildJsonObject { props.forEach { (n, t) -> put(n, buildJsonObject { put("type", t) }) } },
        required = required
    )

    private companion object {
        const val WAIT_MS = 20_000L
    }
}
