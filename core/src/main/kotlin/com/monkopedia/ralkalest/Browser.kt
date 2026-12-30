package com.monkopedia.ralkalest

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * The five browser actions, all on the one tab Claude opened.
 *
 * [onScreen] says whether the browser is showing. If it isn't, [offScreen] has it draw to nowhere for
 * a while. Without that a page loaded meanwhile never paints: screenshots wait for a frame that never
 * comes, and lists that load as they come into view stay empty.
 *
 * Clicks and keys are done by script off screen. Chromium throws away real ones until a page's first
 * paint, though it acknowledges them, and version 162 loses some even while it draws off screen.
 * Pages can tell: event.isTrusted is false.
 */
class Browser(
    private val connect: () -> Pipe,
    private val onScreen: () -> Boolean,
    private val offScreen: Drawer,
    /** Cuts a base64 JPEG to a height over its width. */
    private val crop: (String, Double) -> String
) {
    /** Has the browser draw without showing. */
    interface Drawer {
        /** Starts, or goes on for another few seconds. Returns why not if it can't. */
        suspend fun hold(): String?

        /** Stops now. */
        suspend fun release()

        /** Runs [block], in which selecting a tab doesn't bring the browser in front of what the person is doing. */
        suspend fun quietly(block: suspend () -> Unit)
    }


    private val http = CdpHttp(connect)
    private val lock = Mutex()
    private var tabId: String? = null
    private var tabUrl: String? = null
    private var session: CdpSession? = null

    suspend fun open(url: String): String = lock.withLock {
        val target = if ("://" in url || url.startsWith("about:") || url.startsWith("data:")) url else "https://$url"
        if (withContext(Dispatchers.IO) { findTab() } == null) {
            tabId = newTab()
            session?.close()
            session = null
        }
        val s = session()
        val loaded = s.expect("Page.loadEventFired")
        s.call("Page.navigate", LOAD_MS) { put("url", target) }.str("errorText")?.let { throw CdpException("$target: $it") }
        val done = withTimeoutOrNull(LOAD_MS) { loaded.await() } != null
        drawn(s)
        where(s) + if (done) "" else "\nStill loading; read again in a moment."
    }

    suspend fun read(offset: Int): String = lock.withLock {
        var s = session()
        drawn(s)
        val tree = try {
            s.call("Accessibility.getFullAXTree", 12_000)
        } catch (e: CdpException) {
            if (!s.closed) throw e
            // Android rebuilt the window mid-read. Reading twice does no harm, so do that.
            delay(1_500)
            s = session()
            s.call("Accessibility.getFullAXTree", 12_000)
        }
        val nodes = tree["nodes"]!!.jsonArray.map { it.jsonObject }
        val text = AxTree.render(nodes)
        val end = (offset + READ_CHARS).coerceAtMost(text.length)
        val more = if (end < text.length) "\n[${text.length - end} more characters: read with offset=$end]" else ""
        where(s) + "\n\n" + text.substring(offset.coerceIn(0, text.length), end) + more
    }

    suspend fun click(ref: Int): String = lock.withLock {
        val s = session()
        val before = url(s)
        if (onScreen()) {
            s.call("DOM.scrollIntoViewIfNeeded") { put("backendNodeId", ref) }
            val quad = s.call("DOM.getContentQuads") { put("backendNodeId", ref) }["quads"]!!.jsonArray.firstOrNull()
                ?.jsonArray?.map { it.jsonPrimitive.double } ?: throw CdpException("ref $ref has no visible box")
            val x = (quad[0] + quad[4]) / 2
            val y = (quad[1] + quad[5]) / 2
            for (type in listOf("mousePressed", "mouseReleased")) {
                s.call("Input.dispatchMouseEvent") {
                    put("type", type); put("x", x); put("y", y); put("button", "left"); put("clickCount", 1)
                }
            }
        } else {
            onNode(s, ref, "function(){this.scrollIntoView({block:'center'});if(this.focus)this.focus();this.click()}")
        }
        settle(s, before)
        "Clicked.\n${where(s)}"
    }

    suspend fun type(ref: Int, text: String, submit: Boolean): String = lock.withLock {
        val s = session()
        val before = url(s)
        s.call("DOM.focus") { put("backendNodeId", ref) }
        onNode(s, ref, "function(){if(this.select)this.select();else{let r=document.createRange();r.selectNodeContents(this);let g=getSelection();g.removeAllRanges();g.addRange(r)}}")
        s.call("Input.insertText") { put("text", text) }
        if (submit) {
            if (onScreen()) {
                for (type in listOf("keyDown", "keyUp")) {
                    s.call("Input.dispatchKeyEvent") {
                        put("type", type); put("key", "Enter"); put("code", "Enter"); put("windowsVirtualKeyCode", 13)
                        if (type == "keyDown") put("text", "\r")
                    }
                }
            } else {
                onNode(s, ref, SUBMIT)
            }
            settle(s, before)
        }
        val value = onNode(s, ref, "function(){return this.type==='password'?'(hidden)':(this.value??this.innerText??'').slice(0,200)}", tolerate = true)
        "Typed." + (value?.let { " The field now holds: $it" } ?: "") + "\n" + where(s)
    }

    /** JPEG, base64, as CDP returns it. */
    suspend fun screenshot(): String = lock.withLock {
        val s = session()
        val data = if (onScreen()) capture(s, 12_000) else selected {
            var data: String? = null
            for (i in 1..3) {
                offScreen.hold()?.let { throw CdpException("there's no picture to take: $it. read still works") }
                data = capture(s, 4_000)
                if (data != null) break
                offScreen.release()
            }
            data
        }
        data ?: throw CdpException("the page didn't draw in 12 s; another tab may be showing. read still works")
        // The picture is as tall as the browser's window, but the page ends sooner, by the height of
        // the browser's own bars. Below that there's nothing.
        val page = s.tryCall("Page.getLayoutMetrics", 2_000)?.obj("cssVisualViewport")
        val width = page?.get("clientWidth")?.jsonPrimitive?.doubleOrNull
        val height = page?.get("clientHeight")?.jsonPrimitive?.doubleOrNull
        if (width == null || height == null || width <= 0) data else crop(data, height / width)
    }

    private suspend fun capture(s: CdpSession, timeout: Long) = s.tryCall("Page.captureScreenshot", timeout) {
        put("format", "jpeg"); put("quality", 90); put("optimizeForSpeed", true)
    }?.str("data")

    /** Selects Claude's tab, so it's the one showing when the browser comes forward. False if it isn't there (yet). */
    suspend fun showTab(): Boolean = withContext(Dispatchers.IO) {
        findTab()?.let { http.request("/json/activate/$it") } != null
    }

    /** Detaches from the tab, so during the person's turn it's an ordinary tab. The next call attaches again. */
    suspend fun letGo() = lock.withLock {
        session?.close()
        session = null
        offScreen.release()
    }

    suspend fun hasTab(): Boolean = withContext(Dispatchers.IO) { findTab() != null }

    private suspend fun session(): CdpSession {
        session?.takeIf { !it.closed }?.let { return it }
        if (tabId == null) throw CdpException("no page is open yet; use open first")
        return withContext(Dispatchers.IO) {
            CdpSession(connect(), "/devtools/page/${findTab() ?: throw CdpException("the tab was closed; use open again")}")
        }.also {
            session = it
            it.call("Page.enable")
            // Holds a capture handle on the page, so it stays "visible" to itself in the background.
            it.call("Emulation.setFocusEmulationEnabled") { put("enabled", true) }
        }
    }

    private fun pages() = http.json("/json/list").jsonArray.map { it.jsonObject }.filter { it.str("type") == "page" }

    /**
     * The id of Claude's tab now. When Android rebuilds the window, Chromium restores the tab under a
     * new, purely numeric id, so a vanished tab is looked for once more by the address it was on.
     */
    private fun findTab(): String? {
        val id = tabId ?: return null
        val tabs = pages()
        if (tabs.any { it.str("id") == id }) return id
        return tabs.singleOrNull { it.str("url") == tabUrl && it.str("id")!!.all(Char::isDigit) }?.str("id")?.also { tabId = it }
    }

    /** Null once the page gets frames, on screen or off, and otherwise why it doesn't. */
    private suspend fun drawn(s: CdpSession): String? {
        if (onScreen()) return null
        offScreen.hold()?.let { return it }
        return if (frames(s)) null else "the page didn't draw"
    }

    /**
     * Runs [block] with Claude's tab selected, since only the selected tab reaches the picture, then
     * goes back to the tab the person had. It's for when nobody is looking at the browser.
     */
    private suspend fun <T> selected(block: suspend () -> T): T {
        val mine = withContext(Dispatchers.IO) { findTab() }
        // Chromium lists the tab that was showing last first.
        val theirs = withContext(Dispatchers.IO) { pages().firstOrNull()?.str("id") }?.takeIf { it != mine }
        if (theirs == null) return block()
        offScreen.quietly { showTab() }
        try {
            return block()
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                runCatching { offScreen.quietly { http.request("/json/activate/$theirs") } }
            }
        }
    }

    /** Waits for the page to go through two frames. */
    private suspend fun frames(s: CdpSession): Boolean = runCatching {
        s.tryCall("Runtime.evaluate", FRAMES_MS) {
            put("expression", "new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(()=>r(1))))"); put("awaitPromise", true)
        }
    }.getOrNull() != null

    private suspend fun newTab(): String = withContext(Dispatchers.IO) {
        // PUT /json/new answers "Could not create new page" on Android; the browser target can do it.
        val path = http.json("/json/version").jsonObject.str("webSocketDebuggerUrl")!!.substringAfter("://").substringAfter('/')
        CdpSession(connect(), "/$path").use { it.call("Target.createTarget") { put("url", "about:blank") }.str("targetId") }
            ?: throw CdpException("the browser opened no tab")
    }

    private suspend fun eval(s: CdpSession, js: String): JsonPrimitive? =
        s.call("Runtime.evaluate") { put("expression", js); put("returnByValue", true) }.obj("result")?.get("value") as? JsonPrimitive

    private suspend fun url(s: CdpSession) = runCatching { eval(s, "location.href+performance.timeOrigin")?.contentOrNull }.getOrNull()

    private suspend fun where(s: CdpSession): String {
        tabUrl = eval(s, "location.href")?.contentOrNull
        return "Page: ${eval(s, "document.title")?.contentOrNull}\nURL: $tabUrl"
    }

    /** Gives a click or Enter a moment to start a navigation, then waits for that one to finish loading. */
    private suspend fun settle(s: CdpSession, before: String?) {
        withTimeoutOrNull(SETTLE_MS) {
            delay(400)
            while (true) {
                val ready = runCatching { eval(s, "document.readyState")?.contentOrNull }.getOrNull() == "complete"
                if (ready && url(s) != null) break
                delay(200)
            }
            if (url(s) != before) delay(300)
        }
    }

    private suspend fun onNode(s: CdpSession, ref: Int, function: String, tolerate: Boolean = false): String? = try {
        val node = s.call("DOM.resolveNode") { put("backendNodeId", ref) }.obj("object")!!.str("objectId")!!
        val r = s.call("Runtime.callFunctionOn") {
            put("objectId", node); put("functionDeclaration", function); put("returnByValue", true); put("userGesture", true)
        }
        r.obj("exceptionDetails")?.let { throw CdpException("the page refused: ${it.str("text")}") }
        r.obj("result")?.str("value")
    } catch (e: CdpException) {
        if (!tolerate) throw e
        null
    }

    private companion object {
        // Rouse cancels a call at 30 s, binding included.
        const val LOAD_MS = 15_000L
        const val SETTLE_MS = 8_000L
        const val FRAMES_MS = 2_000L
        const val READ_CHARS = 40_000

        /** What Enter does: the page's own key handler first, and the form's submit if it had no objection. */
        val SUBMIT = """
            function(){
              const o={key:'Enter',code:'Enter',keyCode:13,which:13,bubbles:true,cancelable:true};
              const go=this.dispatchEvent(new KeyboardEvent('keydown',o))&&this.dispatchEvent(new KeyboardEvent('keypress',o));
              this.dispatchEvent(new KeyboardEvent('keyup',o));
              if(go&&this.form&&this.tagName!=='TEXTAREA')this.form.requestSubmit();
            }
        """.trimIndent()
    }
}
