package com.monkopedia.ralkalest

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * The five browser actions, all on one tab: the one Claude opened, or one that Claude's own click
 * opened from there. See [follow].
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
    private var session: CdpSession? = null

    /** [followed] if a click opened it. Its place among the tabs doesn't say, since closed ones before it are dropped. */
    private data class Tab(val id: String, val url: String?, val followed: Boolean = false)

    /**
     * Where Claude is: the tab it opened first, then each one a click opened from the one before. [others] are
     * the tabs that were there beside them when last looked, so none of those can be Claude's under a new id.
     */
    private class Place(val tabs: List<Tab>, val others: Set<String> = emptySet())

    /** Changed only under [lock]. */
    @Volatile private var place: Place? = null

    /**
     * Every tab ever listed beside one of Claude's own, also while it's the person's turn. None of those is Claude's: a tab
     * keeps its number when it's restored.
     */
    @Volatile private var beside: Set<String> = emptySet()

    /** The browser's name for the profile Claude's tabs are in. Incognito tabs are in another. */
    @Volatile private var profile: String? = null

    /** The page the last read's refs belong to. A ref is only a number, and means something else in another tab. */
    private var readIn: String? = null

    /** Something Claude should hear with the next answer. */
    @Volatile private var note: String? = null

    suspend fun open(url: String): String = lock.withLock {
        val target = if ("://" in url || url.startsWith("about:") || url.startsWith("data:")) url else "https://$url"
        if (withContext(Dispatchers.IO) { findTab() } == null) {
            place = Place(listOf(Tab(newTab(), null)))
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
        readIn = target(s)
        where(s) + "\n\n" + text.substring(offset.coerceIn(0, text.length), end) + more
    }

    suspend fun click(ref: Int): String = lock.withLock {
        val s = sessionRead()
        val before = url(s)
        val opening = beforeOpening(s)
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
        "Clicked.\n${after(s, opening)}"
    }

    suspend fun type(ref: Int, text: String, submit: Boolean): String = lock.withLock {
        val s = sessionRead()
        val before = url(s)
        val opening = if (submit) beforeOpening(s) else null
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
        "Typed." + (value?.let { " The field now holds: $it" } ?: "") + "\n" + after(s, opening)
    }

    /**
     * Where a click or typing led. That's done by now, so a tab that closes meanwhile mustn't make it look
     * failed, or Claude does it again.
     */
    private suspend fun after(s: CdpSession, opening: Opening?): String {
        try {
            opening?.let { follow(s, it) }
            return where(session())
        } catch (e: CdpException) {
            val unread = { why: CdpException -> "It's done, but where that led can't be read: ${why.message}" + noted()?.let { "\n$it" }.orEmpty() }
            // The page hangs. Asking again would only wait as long again, and Rouse gives up at 30 s.
            if (session?.closed == false) return unread(e)
            // A closed tab stays in the browser's list for a moment.
            delay(500)
            return try { where(session()) } catch (e: CdpException) { unread(e) }
        }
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

    /**
     * Selects Claude's tab for the person, so it's the one showing when the browser comes forward. False if it isn't
     * there (yet). A restored tab can't say whose it is until it has been shown, so here that's no reason to refuse.
     */
    suspend fun showTab(): Boolean = withContext(Dispatchers.IO) {
        look(unsure = true)?.let { http.request("/json/activate/${it.tabs.last().id}") } != null
    }

    /** Whether Claude's tab is the one the person is looking at, given that the browser shows a tab at all. */
    suspend fun showing(): Boolean = withContext(Dispatchers.IO) {
        val mine = look()?.tabs?.last()?.id ?: return@withContext false
        // Chromium lists the tab that was showing last first. But when Android rebuilds the window, it can make new
        // tab pages anew, and list them first without their being seen. So behind only those, the tab itself is asked.
        val ahead = pages().takeWhile { it.str("id") != mine }
        ahead.isEmpty() || ahead.all { it.str("url")?.startsWith("chrome-native:") == true } && attach(mine, ASK_MS).use { s ->
            // In a world of its own (with a name, or each time would leave another one behind), since the page can put anything it likes in its own document.visibilityState.
            val frame = s.tryCall("Page.getFrameTree", 2_000)?.obj("frameTree")?.obj("frame")?.str("id")
            val world = frame?.let { s.tryCall("Page.createIsolatedWorld", 2_000) { put("frameId", it); put("worldName", "ralkalest") } }?.str("executionContextId")?.toIntOrNull()
            world != null && s.tryCall("Runtime.evaluate", 2_000) {
                put("expression", "document.visibilityState"); put("contextId", world); put("returnByValue", true)
            }?.obj("result")?.str("value") == "visible"
        }
    }

    /** Detaches from the tab, so during the person's turn it's an ordinary tab. The next call attaches again. */
    suspend fun letGo() = lock.withLock {
        session?.close()
        session = null
        offScreen.release()
    }

    suspend fun hasTab(): Boolean = withContext(Dispatchers.IO) { lookAgain() != null }

    /** The session for using a ref. If this isn't the tab that was read, the ref would hit something else in it. */
    private suspend fun sessionRead(): CdpSession = session().also {
        if (target(it) != readIn) throw CdpException("this isn't the tab you last read, so the ref doesn't fit it; read again first")
    }

    private suspend fun session(): CdpSession {
        session?.takeIf { !it.closed }?.let { return it }
        if (place == null) throw CdpException("no page is open yet; use open first")
        return attach(withContext(Dispatchers.IO) { findTab() } ?: throw CdpException("the tab was closed; use open again")).also {
            session = it
            ready(it)
        }
    }

    private class OtherProfile : IOException("that isn't a tab Claude can use")

    /** The one way to a page, so this is where Incognito tabs are kept out. The tab list doesn't say which they are, but the tab does. */
    private suspend fun attach(id: String, waitMs: Long = 10_000) = withContext(Dispatchers.IO) {
        val s = CdpSession(connect(), "/devtools/page/$id")
        try {
            val its = s.call("Target.getTargetInfo", waitMs).obj("targetInfo")?.str("browserContextId")
                ?: throw CdpException("the browser doesn't say which profile the tab is in")
            if (its != profile) throw OtherProfile()
            s
        } catch (e: Throwable) {
            s.close()
            throw e
        }
    }

    private suspend fun ready(s: CdpSession) {
        s.call("Page.enable")
        // Holds a capture handle on the page, so it stays "visible" to itself in the background.
        s.call("Emulation.setFocusEmulationEnabled") { put("enabled", true) }
    }

    private fun pages() = http.json("/json/list").jsonArray.map { it.jsonObject }.filter { it.str("type") == "page" }

    /**
     * Where Claude is now, or null if its tabs are gone. When Android rebuilds the window, Chromium restores
     * tabs under new, purely numeric ids, so the tab Claude opened is looked for once more by its address.
     * One that a link opened isn't: those close themselves, as sign-in windows do, and then a tab at the same
     * address would be the person's. Then it's back to the tab it came from.
     * Only if there's a single one at that address, whatever is known about the others, it's in Claude's profile,
     * and it was never there beside Claude's own.
     * [unsure] also takes one that doesn't answer, as a restored tab doesn't before it's shown.
     * Without [moved] a tab is only found under the id it had.
     */
    private suspend fun look(unsure: Boolean = false, moved: Boolean = true): Place? {
        val was = place ?: return null
        val tabs = pages()
        for (i in was.tabs.indices.reversed()) {
            val tab = was.tabs[i]
            val here = tabs.any { it.str("id") == tab.id }
            if (here) beside += tabs.map { it.str("id")!! } - was.tabs.map { it.id }.toSet()
            val id = if (here) tab.id else if (tab.followed || !moved) null else
                tabs.singleOrNull { it.str("url") == tab.url && it.str("id")!!.all(Char::isDigit) && it.str("id") !in was.others }
                    ?.str("id")?.takeIf { it !in beside && ours(it) ?: unsure }
            if (id != null) return Place(was.tabs.take(i) + tab.copy(id = id), was.others)
        }
        return null
    }

    /**
     * While Android rebuilds the window, no tab is listed for a moment (0.07 to 0.18 s on an emulator), and then they're back
     * under the same ids. So if Claude's are all gone, this waits for the same one, and takes no other that turns up meanwhile.
     */
    private suspend fun lookAgain(): Place? {
        look()?.let { return it }
        val newest = place?.tabs?.last()?.id ?: return null
        val end = System.nanoTime() + AGAIN_MS * 1_000_000
        var now: Place? = null
        while (now?.tabs?.last()?.id != newest && System.nanoTime() < end) {
            delay(50)
            now = look(moved = false)
        }
        return now
    }

    /** Whether a tab is in Claude's profile, or null if it doesn't say. */
    private suspend fun ours(id: String): Boolean? =
        try { attach(id, ASK_MS).close(); true } catch (e: OtherProfile) { false } catch (e: IOException) { null }

    /** The id of Claude's tab now. If the newest is gone, this goes back to the one before. */
    private suspend fun findTab(): String? {
        val now = lookAgain() ?: return null
        if (now.tabs.size < place!!.tabs.size) note = "That tab is gone, so this is the one it was opened from."
        place = now
        return now.tabs.last().id
    }

    /** What to compare with after an action, to tell whether it opened a tab. [had] is null if the browser didn't say. */
    private class Opening(val event: CompletableDeferred<JsonObject>, val had: Set<String>?, val listed: Set<String>)

    private suspend fun beforeOpening(s: CdpSession): Opening {
        val had = opened(s)?.keys
        val listed = withContext(Dispatchers.IO) { pages() }.mapNotNull { it.str("id") }.toSet()
        return Opening(s.expect("Page.windowOpen"), had, listed)
    }

    private suspend fun target(s: CdpSession) = s.call("Target.getTargetInfo").obj("targetInfo")?.str("targetId")

    /** The tabs opened from the page [s] is on, whoever did it, and their addresses. Null if the browser doesn't say. */
    private suspend fun opened(s: CdpSession): Map<String, String?>? = runCatching {
        // The id in the tab list can be Android's number for the tab, which isn't what others call their opener.
        val me = target(s)
        browser { it.call("Target.getTargets") }["targetInfos"]!!.jsonArray.map { it.jsonObject }
            .filter { it.str("type") == "page" && it.str("openerId") == me }.associate { it.str("targetId")!! to it.str("url") }
    }.getOrNull()

    /**
     * The id under which the browser lists [target], or null if it doesn't yet. Some versions list a tab that a
     * link opened under Android's number for it. Then it's the one that's new since [before] and at the same address.
     */
    private fun listed(target: String, url: String?, before: Set<String>): String? {
        val tabs = pages()
        if (tabs.any { it.str("id") == target }) return target
        return tabs.singleOrNull { it.str("id") !in before && it.str("url") == url && it.str("id")!!.all(Char::isDigit) }?.str("id")
    }

    /**
     * Moves to the tab the last action opened, if it did. Only one that names Claude's tab as its opener and
     * wasn't there before the action counts, so tabs of the person's own never do. What the browser doesn't tell
     * is who opened it: a tab that the person opens from Claude's page in the same moment looks the same.
     */
    private suspend fun follow(s: CdpSession, opening: Opening) {
        val said = opening.event.isCompleted && !s.closed
        opening.event.cancel()
        if (!said) return
        var found: Pair<String, CdpSession>? = null
        // Without knowing which tabs were there before, any of them could be the person's.
        if (opening.had != null) withTimeoutOrNull(OPEN_MS) {
            while (found == null) {
                // Two at once leave open which one is Claude's.
                val new = opened(s).orEmpty().entries.singleOrNull { it.key !in opening.had }
                val id = new?.let { withContext(Dispatchers.IO) { listed(it.key, it.value, opening.listed) } }
                val session = id?.let { runCatching { attach(it) }.getOrNull() }
                // The number was only a guess by address, so the tab itself has the last word.
                if (session != null) {
                    if (runCatching { target(session) }.getOrNull() == new.key) found = id to session else session.close()
                }
                if (found == null) delay(200)
            }
        }
        val (id, to) = found ?: run {
            note = "The page opened another tab, but it couldn't be followed."
            return
        }
        place = place!!.let { Place(it.tabs + Tab(id, null, followed = true), it.others - id) }
        session?.close()
        session = to
        // Said even if the new page hangs from here on.
        note = "It opened a new tab, and this is that one."
        ready(to)
        drawn(to)
        // It starts out empty, and an empty page counts as loaded.
        withTimeoutOrNull(OPEN_MS) { while (runCatching { eval(to, "location.href")?.contentOrNull }.getOrNull() == "about:blank") delay(200) }
        settle(to, null)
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
        if (theirs == null || mine == null) return block()
        offScreen.quietly { withContext(Dispatchers.IO) { http.request("/json/activate/$mine") } }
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
        browser {
            val id = it.call("Target.createTarget") { put("url", "about:blank") }.str("targetId") ?: throw CdpException("the browser opened no tab")
            profile = it.call("Target.getTargetInfo") { put("targetId", id) }.obj("targetInfo")?.str("browserContextId")
            id
        }
    }

    /** Asks the browser itself rather than a tab. */
    private suspend fun <T> browser(ask: suspend (CdpSession) -> T): T = withContext(Dispatchers.IO) {
        val path = http.json("/json/version").jsonObject.str("webSocketDebuggerUrl")!!.substringAfter("://").substringAfter('/')
        CdpSession(connect(), "/$path").use { ask(it) }
    }

    private suspend fun eval(s: CdpSession, js: String): JsonPrimitive? =
        s.call("Runtime.evaluate") { put("expression", js); put("returnByValue", true) }.obj("result")?.get("value") as? JsonPrimitive

    private suspend fun url(s: CdpSession) = runCatching { eval(s, "location.href+performance.timeOrigin")?.contentOrNull }.getOrNull()

    private suspend fun where(s: CdpSession): String {
        val url = eval(s, "location.href")?.contentOrNull
        // Only while Claude's tab is listed, or its own new id could end up among the others. An earlier tab that
        // isn't there any more was closed. Looked for again by its address, it could turn out to be the person's.
        val listed = runCatching { withContext(Dispatchers.IO) { pages() } }.getOrNull().orEmpty().mapNotNull { it.str("id") }.toSet()
        place = place!!.let { was ->
            val here = was.tabs.last().copy(url = url)
            if (here.id !in listed) Place(was.tabs.dropLast(1) + here, was.others) else {
                val tabs = was.tabs.dropLast(1).filter { it.id in listed } + here
                Place(tabs, listed - tabs.map { it.id }.toSet())
            }
        }
        val title = eval(s, "document.title")?.contentOrNull
        return "${noted()?.let { "$it\n" }.orEmpty()}Page: $title\nURL: $url"
    }

    /** What Claude should know about its tab, once. */
    private fun noted() = note.also { note = null }

    /** Gives a click or Enter a moment to start a navigation, then waits for that one to finish loading. */
    private suspend fun settle(s: CdpSession, before: String?) {
        withTimeoutOrNull(SETTLE_MS) {
            delay(400)
            while (!s.closed) {
                val ready = runCatching { eval(s, "document.readyState")?.contentOrNull }.getOrNull() == "complete"
                if (ready && url(s) != null) break
                delay(200)
            }
            // Also when the tab closed itself: it stays in the browser's list for a moment.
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
        const val OPEN_MS = 3_000L
        const val FRAMES_MS = 2_000L
        const val ASK_MS = 2_000L
        const val AGAIN_MS = 1_000L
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
