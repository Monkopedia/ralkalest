package com.monkopedia.ralkalest

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Turns `Accessibility.getFullAXTree` into indented lines. A ref is the DOM node's backend id, so it
 * needs no bookkeeping here and stops resolving when the page drops the node.
 */
object AxTree {
    private val INTERACTIVE = setOf(
        "button", "link", "textbox", "searchbox", "combobox", "checkbox", "radio", "switch", "slider", "spinbutton",
        "menuitem", "menuitemcheckbox", "menuitemradio", "tab", "option", "treeitem", "listbox", "DisclosureTriangle"
    )
    private val SILENT = setOf("InlineTextBox", "LineBreak", "ListMarker")
    private val STATES = listOf("focused", "checked", "selected", "expanded", "disabled", "required", "invalid", "level")

    fun render(nodes: List<JsonObject>): String {
        val byId = nodes.associateBy { it.str("nodeId") }
        val roots = nodes.filter { it.str("parentId").let { p -> p == null || p !in byId } }
        return buildString { roots.forEach { line(it, byId, 0, null) } }
    }

    private fun StringBuilder.line(node: JsonObject, byId: Map<String?, JsonObject>, depth: Int, parentName: String?) {
        val role = node.value("role").orEmpty()
        if (role in SILENT) return
        val name = node.value("name").orEmpty().replace(Regex("\\s+"), " ").trim()
        val ignored = node.str("ignored") == "true"
        val props = node.arr("properties").orEmpty().map { it.jsonObject }.associate { it.str("name") to it.value("value") }
        val interactive = role in INTERACTIVE || (props["focusable"] == "true" && role != "RootWebArea")
        // Text already given as its parent's name would only repeat it.
        val repeats = role == "StaticText" && name == parentName
        val shown = !ignored && !repeats && (interactive || (name.isNotEmpty() && role != "none"))
        if (shown) {
            append("  ".repeat(depth.coerceAtMost(12)))
            if (role == "StaticText") {
                append(name)
            } else {
                append(role)
                if (name.isNotEmpty()) append(" \"").append(name.take(300)).append('"')
                if (interactive) node.str("backendDOMNodeId")?.let { append(" [ref=").append(it).append(']') }
                node.value("value")?.takeIf { it.isNotEmpty() }?.let { append(" value=\"").append(it.take(300)).append('"') }
                STATES.forEach { s -> props[s]?.takeIf { it != "false" }?.let { append(' ').append(s).append(if (it == "true") "" else "=$it") } }
            }
            append('\n')
        }
        node.arr("childIds").orEmpty().forEach { id ->
            byId[id.jsonPrimitive.contentOrNull]?.let { line(it, byId, if (shown) depth + 1 else depth, if (shown) name else parentName) }
        }
    }

    private fun JsonObject.value(key: String): String? = obj(key)?.str("value")
}
