package com.monkopedia.ralkalest

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

class AxTreeTest {
    @Test
    fun `controls carry refs and repeated or ignored text is left out`() {
        val nodes = Json.parseToJsonElement(
            """[
            {"nodeId":"1","role":{"value":"RootWebArea"},"name":{"value":"Shop"},"childIds":["2","4","6"],"backendDOMNodeId":1},
            {"nodeId":"2","parentId":"1","role":{"value":"button"},"name":{"value":"Buy  now"},"childIds":["3"],"backendDOMNodeId":12,
             "properties":[{"name":"focusable","value":{"value":true}},{"name":"disabled","value":{"value":true}}]},
            {"nodeId":"3","parentId":"2","role":{"value":"StaticText"},"name":{"value":"Buy now"}},
            {"nodeId":"4","parentId":"1","ignored":true,"role":{"value":"none"},"childIds":["5"]},
            {"nodeId":"5","parentId":"4","role":{"value":"textbox"},"name":{"value":"Email"},"value":{"value":"a@b"},"backendDOMNodeId":15},
            {"nodeId":"6","parentId":"1","role":{"value":"StaticText"},"name":{"value":"Hello"}}]"""
        ).jsonArray.map { it.jsonObject }
        assertEquals(
            """
            RootWebArea "Shop"
              button "Buy now" [ref=12] disabled
              textbox "Email" [ref=15] value="a@b"
              Hello
            """.trimIndent() + "\n",
            AxTree.render(nodes)
        )
    }
}
