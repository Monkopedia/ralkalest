package com.monkopedia.ralkalest

import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.file.Files
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFails
import kotlinx.coroutines.runBlocking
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
        return Browser(::connect, { showing }, none, { it, _ -> it })
    }

    @AfterTest fun stop() {
        process?.apply { destroy(); if (!waitFor(10, TimeUnit.SECONDS)) destroyForcibly() }
        site.stop(0)
        profile.deleteRecursively()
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
        assertContains(browser.click(ref("\"Close me\"")), "The tab closed, so this is the one it was opened from.\nPage: Links page")
        assertContains(browser.click(ref("\"Blank link\"")), "Page: Done page")
    }

    @Test fun `leaves other tabs alone`() = runBlocking<Unit> {
        browser.open(url + "links.html")
        val path = CdpHttp(::connect).json("/json/version").let { (it as kotlinx.serialization.json.JsonObject).str("webSocketDebuggerUrl")!! }
            .substringAfter("://").substringAfter('/')
        // The person's own tab, opened after Claude's and so right when Claude clicks.
        CdpSession(connect(), "/$path").use { it.call("Target.createTarget") { put("url", kotlinx.serialization.json.JsonPrimitive(url + "done.html?name=person")) } }
        assertContains(browser.read(0), "Page: Links page")
        assertContains(browser.click(ref("\"Blank link\"")), "Page: Done page")
        assertContains(browser.read(0), "Name was blank")
    }

    @Test fun `doesn't move to the person's tab when its own is closed`() = runBlocking<Unit> {
        browser.open(url + "links.html")
        val http = CdpHttp(::connect)
        val mine = Regex("\"id\": \"(\\w+)\"[^}]*links.html").find(http.request("/json/list"))!!.groupValues[1]
        http.request("/json/close/$mine")
        Thread.sleep(500)
        assertFails { browser.read(0) }
    }
}
