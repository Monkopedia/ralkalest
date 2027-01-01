package com.monkopedia.ralkalest

import com.sun.net.httpserver.HttpServer
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.file.Files
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.junit.Assume.assumeTrue

/** Following links into new tabs, on a desktop Chromium. Skipped where there is none; GitHub's runners have one. */
class FollowTest {
    private val site = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { x ->
            val f = File("../ci/site", x.requestURI.path.removePrefix("/"))
            val body = if (f.isFile) f.readBytes() else ByteArray(0)
            x.responseHeaders.add("Content-Type", "text/html")
            x.sendResponseHeaders(if (f.isFile) 200 else 404, body.size.toLong().takeIf { it > 0 } ?: -1)
            x.responseBody.use { it.write(body) }
        }
        executor = Executors.newCachedThreadPool { Thread(it).apply { isDaemon = true } }
        start()
    }
    private val url = "http://127.0.0.1:${site.address.port}/"
    private val profile = Files.createTempDirectory("follow").toFile()
    private var process: Process? = null
    private var showing = false
    private val browser by lazy { start() }
    private var port = 0

    private fun connect() = Socket("127.0.0.1", port).let { s -> Pipe(s.getInputStream(), s.getOutputStream()) { s.close() } }

    /** Runs before each of Claude's requests, with its path. Throwing makes the request fail. */
    private var onRequest: (String) -> Unit = {}

    /** Tabs listed under a number, as Android does for some: the real id by the number. */
    private val numbers = mutableMapOf<String, String>()

    /** Numbers of tabs that take a connection but never answer, as restored ones don't before they're shown. */
    private val silent = mutableSetOf<String>()

    /** Tabs the list leaves out, as it does with new ones for a moment. */
    private var hidden: (JsonObject) -> Boolean = { false }

    /** Claude's connection, which can be made to act like Android's. Both users of a pipe write the whole request at once. */
    private fun claude(): Pipe {
        var real: Pipe? = null
        var input: InputStream? = null
        var onClose = {}
        val output = object : OutputStream() {
            override fun write(b: Int) = write(byteArrayOf(b.toByte()))
            override fun write(b: ByteArray, off: Int, len: Int) {
                real?.let { return it.output.write(b, off, len) }
                if (input != null) return
                val request = String(b, off, len)
                val path = request.substringAfter(' ').substringBefore(' ')
                onRequest(path)
                if (path == "/json/list") {
                    val list = JsonArray(list().filterNot(hidden).map { t ->
                        val number = numbers.entries.firstOrNull { it.value == t.str("id") }?.key
                        if (number == null) t else JsonObject(t + ("id" to JsonPrimitive(number)))
                    }).toString().toByteArray()
                    input = ByteArrayInputStream("HTTP/1.1 200 OK\r\nContent-Length: ${list.size}\r\n\r\n".toByteArray() + list)
                } else if (path.startsWith("/devtools/page/") && path.substringAfterLast('/') in silent) {
                    val closed = java.util.concurrent.CountDownLatch(1)
                    onClose = closed::countDown
                    input = java.io.SequenceInputStream(ByteArrayInputStream("HTTP/1.1 101 Switching Protocols\r\n\r\n".toByteArray()),
                        object : InputStream() { override fun read(): Int { closed.await(); return -1 } })
                } else {
                    val id = path.substringAfterLast('/')
                    real = connect().also { input = it.input; it.output.write(request.replaceFirst("/$id ", "/${numbers[id] ?: id} ").toByteArray()) }
                }
            }
            override fun flush() { real?.output?.flush() }
        }
        val lazy = object : InputStream() {
            override fun read() = input!!.read()
            override fun read(b: ByteArray, off: Int, len: Int) = input!!.read(b, off, len)
        }
        return Pipe(lazy, output) { real?.close(); onClose() }
    }

    private fun list() = CdpHttp(::connect).json("/json/list").jsonArray.map { it.jsonObject }
    private fun id(address: String) = list().first { it.str("url") == url + address }.str("id")!!
    private fun close(address: String) { CdpHttp(::connect).request("/json/close/${id(address)}"); Thread.sleep(500) }

    /** The person opens a tab of their own. */
    private fun personOpens(address: String): String = runBlocking {
        val path = CdpHttp(::connect).json("/json/version").jsonObject.str("webSocketDebuggerUrl")!!.substringAfter("://").substringAfter('/')
        CdpSession(connect(), "/$path").use { it.call("Target.createTarget") { put("url", url + address) } }.str("targetId")!!
    }.also { Thread.sleep(500) }

    /** The person opens a tab from the page Claude is on. */
    private fun personOpensFrom(page: String, address: String) = runBlocking<Unit> {
        CdpSession(connect(), "/devtools/page/${id(page)}").use {
            it.call("Runtime.evaluate") { put("expression", "window.open('$address')"); put("userGesture", true) }
        }
        Thread.sleep(500)
    }

    /** Runs [block] once Claude has clicked: when it asks the browser for its tabs the second time. */
    private fun duringClick(block: () -> Unit) {
        var asked = 0
        onRequest = { if (it == "/json/version" && ++asked == 2) block() }
    }

    private fun start(): Browser {
        val name = listOf("google-chrome", "chromium", "chromium-browser").firstOrNull { n ->
            System.getenv("PATH").split(':').any { File(it, n).canExecute() }
        }
        assumeTrue("no Chromium here", name != null)
        process = ProcessBuilder(
            name, "--headless=new", "--no-sandbox", "--no-first-run", "--remote-debugging-port=0", "--user-data-dir=$profile", "about:blank"
        ).redirectErrorStream(true).redirectOutput(File(profile, "log")).start()
        val file = File(profile, "DevToolsActivePort")
        for (i in 1..150) { if (file.exists() && file.readLines().size > 1) break; Thread.sleep(200) }
        port = file.readLines().first().toInt()
        val none = object : Browser.Drawer {
            override suspend fun hold(): String? = null
            override suspend fun release() {}
            override suspend fun quietly(block: suspend () -> Unit) = block()
        }
        return Browser(::claude, { showing }, none, { it, _ -> it })
    }

    @AfterTest fun stop() {
        process?.apply { destroy(); if (!waitFor(10, TimeUnit.SECONDS)) destroyForcibly() }
        site.stop(0)
        // Its child processes go on writing for a moment.
        for (i in 1..20) { if (profile.deleteRecursively()) break; Thread.sleep(100) }
    }

    private suspend fun ref(name: String) =
        Regex(Regex.escape(name) + """[^\n]*\[ref=(\d+)]""").find(browser.read(0))!!.groupValues[1].toInt()

    private fun follows(name: String, page: String, onScreen: Boolean) = runBlocking {
        showing = onScreen
        browser.open(url + "links.html")
        assertContains(browser.click(ref(name)), "It opened a new tab, and this is that one.\nPage: Done page")
        assertContains(browser.read(0), page)
    }

    @Test fun `follows a link with a blank target`() = follows("\"Blank link\"", "Name was blank", false)
    @Test fun `follows a link with a named target`() = follows("\"Named link\"", "Name was named", false)
    @Test fun `follows a script`() = follows("\"Script opens\"", "Name was js", false)
    @Test fun `follows a link with a blank target, on screen`() = follows("\"Blank link\"", "Name was blank", true)
    @Test fun `follows a link with a named target, on screen`() = follows("\"Named link\"", "Name was named", true)
    @Test fun `follows a script, on screen`() = follows("\"Script opens\"", "Name was js", true)

    @Test fun `follows a form`() = runBlocking<Unit> {
        browser.open(url + "links.html")
        assertContains(browser.type(ref("\"Form field\""), "Ada", true), "Page: Done page")
        assertContains(browser.read(0), "Name was Ada")
    }

    @Test fun `goes back when the new tab closes itself`() = runBlocking<Unit> {
        browser.open(url + "links.html")
        assertContains(browser.click(ref("\"Opens a closer\"")), "Page: Closer page")
        assertContains(browser.click(ref("\"Close me\"")), "That tab is gone, so this is the one it was opened from.\nPage: Links page")
        assertContains(browser.click(ref("\"Blank link\"")), "Page: Done page")
    }

    @Test fun `leaves other tabs alone`() = runBlocking<Unit> {
        browser.open(url + "links.html")
        // The person's own tab, opened after Claude's and so right when Claude clicks.
        personOpens("done.html?name=person")
        assertContains(browser.read(0), "Page: Links page")
        assertContains(browser.click(ref("\"Blank link\"")), "Page: Done page")
        assertContains(browser.read(0), "Name was blank")
    }

    @Test fun `doesn't move to the person's tab when its own is closed`() = runBlocking<Unit> {
        browser.open(url + "links.html")
        close("links.html")
        assertFails { browser.read(0) }
    }

    private suspend fun clickBlank() = browser.click(ref("\"Blank link\""))

    @Test fun `leaves a tab alone that the person opens during the click`() = runBlocking<Unit> {
        browser.open(url + "links.html")
        val ref = ref("\"Blank link\"")
        duringClick { personOpens("done.html?name=person") }
        assertContains(browser.click(ref), "It opened a new tab")
        assertContains(browser.read(0), "Name was blank")
    }

    @Test fun `leaves a tab alone that the person opened from Claude's page before`() = runBlocking<Unit> {
        browser.open(url + "links.html")
        personOpensFrom("links.html", "done.html?name=person")
        assertContains(clickBlank(), "It opened a new tab")
        assertContains(browser.read(0), "Name was blank")
    }

    @Test fun `stays when it can't tell which tabs were there before`() = runBlocking<Unit> {
        browser.open(url + "links.html")
        personOpensFrom("links.html", "done.html?name=person")
        val ref = ref("\"Script opens\"")
        var asked = 0
        onRequest = {
            if (it == "/json/version") when (++asked) {
                1 -> throw java.io.IOException("lost")
                // Claude's own is gone at once, so the person's is the only one left to find.
                2 -> { Thread.sleep(500); close("done.html?name=js") }
            }
        }
        assertContains(browser.click(ref), "couldn't be followed.\nPage: Links page")
    }

    @Test fun `stays when two tabs opened at once`() = runBlocking<Unit> {
        browser.open(url + "links.html")
        val ref = ref("\"Blank link\"")
        duringClick { personOpensFrom("links.html", "done.html?name=person") }
        assertContains(browser.click(ref), "couldn't be followed.\nPage: Links page")
    }

    @Test fun `follows a tab listed under a number`() = runBlocking<Unit> {
        browser.open(url + "links.html")
        val ref = ref("\"Blank link\"")
        duringClick { Thread.sleep(500); numbers["7"] = id("done.html?name=blank") }
        assertContains(browser.click(ref), "It opened a new tab")
        assertContains(browser.read(0), "Name was blank")
    }

    @Test fun `doesn't take the person's tab at the address of the new one`() = runBlocking<Unit> {
        browser.open(url + "links.html")
        val ref = ref("\"Blank link\"")
        duringClick {
            Thread.sleep(500)
            val mine = id("done.html?name=blank")
            hidden = { it.str("id") == mine }
            numbers["7"] = personOpens("done.html?name=blank")
        }
        assertContains(browser.click(ref), "couldn't be followed.\nPage: Links page")
    }

    @Test fun `goes back, not to the person's tab at the same address, when the new tab closes`() = runBlocking<Unit> {
        browser.open(url + "links.html")
        assertContains(browser.click(ref("\"Opens a closer\"")), "Page: Closer page")
        close("closer.html")
        // Opened after Claude last looked, so it can't be known to be the person's.
        numbers["7"] = personOpens("closer.html")
        assertContains(browser.read(0), "Page: Links page")
    }

    @Test fun `doesn't take a tab the person already had for its own first one`() = runBlocking<Unit> {
        browser.open(url + "links.html")
        numbers["7"] = personOpens("links.html")
        browser.read(0)
        CdpHttp(::connect).request("/json/close/${list().first { it.str("url") == url + "links.html" && it.str("id") != numbers["7"] }.str("id")}")
        Thread.sleep(500)
        assertFails { browser.read(0) }
    }

    /** A profile of its own is what an Incognito tab has. */
    private fun personOpensIncognito(address: String): String = runBlocking {
        val path = CdpHttp(::connect).json("/json/version").jsonObject.str("webSocketDebuggerUrl")!!.substringAfter("://").substringAfter('/')
        val s = CdpSession(connect(), "/$path")
        // It goes away with the connection, so that stays open.
        val profile = s.call("Target.createBrowserContext").str("browserContextId")!!
        s.call("Target.createTarget") { put("url", url + address); put("browserContextId", profile) }.str("targetId")!!
    }.also { Thread.sleep(500) }

    @Test fun `never takes an Incognito tab for its own`() = runBlocking<Unit> {
        browser.open(url + "links.html")
        close("links.html")
        val theirs = personOpensIncognito("links.html")
        numbers["7"] = theirs
        assertContains(assertFails { browser.read(0) }.message!!, "use open again")
        assertFalse(browser.showTab())
        // Opening a page makes a new tab, and leaves theirs where it was.
        assertContains(browser.open(url + "done.html"), "Page: Done page")
        assertEquals(url + "links.html", list().single { it.str("id") == theirs }.str("url"))
    }

    @Test fun `doesn't choose between a tab and an Incognito one at the same address`() = runBlocking<Unit> {
        browser.open(url + "links.html")
        close("links.html")
        numbers["8"] = personOpensIncognito("links.html")
        // Its own, restored, or one of the person's.
        numbers["7"] = personOpens("links.html")
        assertContains(assertFails { browser.read(0) }.message!!, "use open again")
        assertFalse(browser.showTab())
    }

    @Test fun `doesn't take the person's tab when its own is restored and doesn't answer yet`() = runBlocking<Unit> {
        browser.open(url + "links.html")
        close("links.html")
        numbers["7"] = personOpens("links.html")
        silent += "7"
        val theirs = personOpens("links.html")
        numbers["8"] = theirs
        assertContains(assertFails { browser.read(0) }.message!!, "use open again")
        assertFalse(browser.hasTab())
        assertFalse(browser.showing())
        assertFalse(browser.showTab())
        assertContains(browser.open(url + "done.html"), "Page: Done page")
        assertEquals(url + "links.html", list().single { it.str("id") == theirs }.str("url"))
    }

    @Test fun `doesn't take a tab of the person's that was there when it asked them for something`() = runBlocking<Unit> {
        browser.open(url + "links.html")
        // Two at one address: Chromium 160 only restores one of them after a swipe, here the person's.
        numbers["7"] = personOpens("links.html")
        assertTrue(browser.hasTab())
        CdpHttp(::connect).request("/json/close/${list().first { it.str("url") == url + "links.html" && it.str("id") != numbers["7"] }.str("id")}")
        Thread.sleep(500)
        assertContains(assertFails { browser.read(0) }.message!!, "use open again")
        assertFalse(browser.showTab())
    }

    @Test fun `shows its restored tab to the person although it doesn't answer yet`() = runBlocking<Unit> {
        browser.open(url + "links.html")
        close("links.html")
        numbers["7"] = personOpens("links.html")
        silent += "7"
        assertContains(assertFails { browser.read(0) }.message!!, "use open again")
        assertTrue(browser.showTab())
        // Once it's been shown it answers.
        silent.clear()
        assertContains(browser.read(0), "Page: Links page")
    }

    @Test fun `finds its first tab again under a number`() = runBlocking<Unit> {
        browser.open(url + "links.html")
        browser.read(0)
        // As after Android rebuilt the window: the old tab is gone and a restored one is there.
        close("links.html")
        numbers["7"] = personOpens("links.html")
        assertContains(browser.read(0), "Page: Links page")
    }

    /** Claude's tab is off the list, as while Android rebuilds the window, and [then] runs when it's looked for the third time. */
    private suspend fun missing(then: () -> Unit) {
        browser.open(url + "links.html")
        browser.letGo()
        val mine = id("links.html")
        hidden = { it.str("id") == mine }
        var asked = 0
        onRequest = { if (it == "/json/list" && ++asked == 3) then() }
    }

    @Test fun `waits for its tab when that is missing for a moment`() = runBlocking<Unit> {
        missing { hidden = { false } }
        assertContains(browser.read(0), "Page: Links page")
        missing { hidden = { false } }
        assertTrue(browser.hasTab())
        // And opens the next page in it, not in a new one.
        missing { hidden = { false } }
        val before = list().size
        assertContains(browser.open(url + "done.html"), "Page: Done page")
        assertEquals(before, list().size)
    }

    @Test fun `says after a second that its tab was closed`() = runBlocking<Unit> {
        browser.open(url + "links.html")
        browser.letGo()
        close("links.html")
        val start = System.nanoTime()
        assertContains(assertFails { browser.read(0) }.message!!, "use open again")
        assertTrue((System.nanoTime() - start) / 1_000_000 in 1_000..3_000)
    }

    @Test fun `takes no other tab that turns up while its own is missing`() = runBlocking<Unit> {
        var theirs = ""
        missing { theirs = personOpensIncognito("links.html"); numbers["7"] = theirs }
        assertContains(assertFails { browser.read(0) }.message!!, "use open again")
        assertEquals(url + "links.html", list().single { it.str("id") == theirs }.str("url"))
    }

    @Test fun `nor one of the person's in its own profile`() = runBlocking<Unit> {
        missing { numbers["7"] = personOpens("links.html") }
        assertContains(assertFails { browser.read(0) }.message!!, "use open again")
    }

    @Test fun `finds its own beside an Incognito one that turned up meanwhile`() = runBlocking<Unit> {
        missing { numbers["7"] = personOpensIncognito("links.html"); hidden = { false } }
        val mine = list().first { it.str("url") == url + "links.html" }.str("id")!!
        assertContains(browser.click(ref("\"Script opens\"")), "Page: Done page")
        assertTrue(list().any { it.str("id") == mine })
    }

    @Test fun `doesn't use a ref from a closed tab on the one behind it`() = runBlocking<Unit> {
        browser.open(url + "links.html")
        clickBlank()
        // Refs from the page before don't fit the new tab either.
        assertContains(assertFails { browser.click(1) }.message!!, "read again first")
        val ref = Regex("""\[ref=(\d+)]""").find(browser.read(0))!!.groupValues[1].toInt()
        close("done.html?name=blank")
        val before = list().size
        assertContains(assertFails { browser.click(ref) }.message!!, "read again first")
        assertContains(assertFails { browser.type(ref, "secret", true) }.message!!, "read again first")
        assertEquals(before, list().size)
        val page = browser.read(0)
        assertContains(page, "That tab is gone")
        assertFalse("secret" in page)
    }

    @Test fun `doesn't take the person's tab for an earlier one that was closed`() = runBlocking<Unit> {
        browser.open(url + "links.html")
        assertContains(browser.click(ref("\"Opens a closer\"")), "Page: Closer page")
        close("links.html")
        numbers["7"] = personOpens("links.html")
        browser.read(0)
        browser.read(0)
        close("closer.html")
        assertContains(assertFails { browser.read(0) }.message!!, "use open again")
    }

    @Test fun `doesn't look for a followed tab by its address once the first one is gone`() = runBlocking<Unit> {
        browser.open(url + "links.html")
        assertContains(browser.click(ref("\"Opens a closer\"")), "Page: Closer page")
        close("links.html")
        browser.read(0)
        close("closer.html")
        numbers["7"] = personOpens("closer.html")
        assertContains(assertFails { browser.read(0) }.message!!, "use open again")
    }

    @Test fun `still doesn't after looking for it to take a picture`() = runBlocking<Unit> {
        browser.open(url + "links.html")
        assertContains(browser.click(ref("\"Opens a closer\"")), "Page: Closer page")
        browser.screenshot()
        close("links.html")
        close("closer.html")
        numbers["7"] = personOpens("closer.html")
        assertContains(assertFails { browser.read(0) }.message!!, "use open again")
    }

    @Test fun `says that it moved even when the new page hangs`() = runBlocking<Unit> {
        browser.open(url + "links.html")
        val ref = ref("\"Blank link\"")
        val first = list().map { it.str("id") }
        var hung = false
        onRequest = { path ->
            val id = path.substringAfterLast('/')
            if (path.startsWith("/devtools/page/") && id !in first && !hung) {
                hung = true
                thread(isDaemon = true) {
                    runCatching { runBlocking { CdpSession(connect(), "/devtools/page/$id").call("Runtime.evaluate") { put("expression", "while (true);") } } }
                }
                Thread.sleep(500)
            }
        }
        val said = browser.click(ref)
        assertTrue(hung)
        assertContains(said, "It's done, but where that led can't be read")
        assertContains(said, "It opened a new tab, and this is that one.")
    }

    @Test fun `forgets its first tab once that was seen to be closed`() = runBlocking<Unit> {
        browser.open(url + "links.html")
        assertContains(browser.click(ref("\"Opens a closer\"")), "Page: Closer page")
        close("links.html")
        browser.read(0)
        // Opened after Claude last looked, so it can't be known to be the person's.
        numbers["7"] = personOpens("links.html")
        close("closer.html")
        assertContains(assertFails { browser.read(0) }.message!!, "use open again")
    }

    @Test fun `a click counts as done when the new tab closes at once`() = runBlocking<Unit> {
        for (wait in listOf(0L, 50L, 150L, 400L, 800L)) {
            browser.open(url + "links.html")
            val ref = ref("\"Opens a closer\"")
            var closing = false
            var asked = 0
            onRequest = { path ->
                if (path == "/json/version") asked++
                if (asked >= 2 && !closing && path.startsWith("/devtools/page/")) {
                    closing = true
                    val id = path.substringAfterLast('/')
                    thread(isDaemon = true) { Thread.sleep(wait); runCatching { CdpHttp(::connect).request("/json/close/$id") } }
                }
            }
            assertContains(browser.click(ref), "Clicked.")
            onRequest = {}
            Thread.sleep(1_000)
            assertContains(browser.read(0), "Page: Links page")
        }
    }
}
