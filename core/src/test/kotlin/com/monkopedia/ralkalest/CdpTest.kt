package com.monkopedia.ralkalest

import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import org.junit.Rule
import org.junit.rules.Timeout

class CdpTest {
    @get:Rule val limit = Timeout(20, TimeUnit.SECONDS)

    private val server = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
    private fun connect() = Socket(server.inetAddress, server.localPort).let { s -> Pipe(s.getInputStream(), s.getOutputStream()) { s.close() } }

    @AfterTest fun stop() = server.close()

    @Test
    fun `gives up on a browser that never answers a request`() {
        val e = assertFailsWith<CdpException> { CdpHttp(::connect, 300).request("/json/list") }
        assertContains(e.message!!, "didn't answer")
    }

    @Test
    fun `gives up on a browser that never opens the session`() {
        val e = assertFailsWith<CdpException> { CdpSession(connect(), "/devtools/page/1", 300) }
        assertContains(e.message!!, "didn't answer")
    }

    @Test
    fun `an answer in time isn't cut off`() {
        thread(isDaemon = true) {
            server.accept().use {
                Thread.sleep(100)
                it.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 2\r\n\r\n[]".toByteArray())
                it.getInputStream().read()
            }
        }
        assertEquals("[]", CdpHttp(::connect, 2_000).request("/json/list"))
    }

    /** The person's other tabs are in the list, so what Claude hears when it's broken mustn't quote it. */
    @Test
    fun `an error never quotes the tab list`() {
        val list = """[{"id":"1","title":"Private title","url":"https://private.example/"}, oops"""
        thread(isDaemon = true) {
            server.accept().use {
                it.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: ${list.length}\r\n\r\n$list".toByteArray())
                it.getInputStream().read()
            }
        }
        val e = assertFailsWith<CdpException> { CdpHttp(::connect, 2_000).json("/json/list") }
        assertEquals("the browser's answer to /json/list can't be read", e.message)
    }
}
