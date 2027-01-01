package com.monkopedia.ralkalest

import java.io.BufferedInputStream
import java.io.Closeable
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** One open connection to the browser's debug socket. */
class Pipe(val input: InputStream, val output: OutputStream, private val onClose: () -> Unit) : Closeable {
    override fun close() = onClose()
}

class CdpException(message: String) : IOException(message)

private val clock = Executors.newSingleThreadScheduledExecutor { Thread(it, "cdp-clock").apply { isDaemon = true } }

/** Closes the connection if [block] takes longer than [ms], which ends its reads. A browser that's still starting may never answer. */
private inline fun <T> Pipe.within(ms: Long, block: () -> T): T {
    val late = AtomicBoolean()
    val alarm = clock.schedule({ late.set(true); close() }, ms, TimeUnit.MILLISECONDS)
    try {
        return block()
    } catch (e: IOException) {
        throw if (late.get()) CdpException("the browser didn't answer in ${ms / 1000} s. It may still be starting; try again") else e
    } finally {
        alarm.cancel(false)
    }
}

/** For a list of tabs, a new one, or the start of a connection. Commands have limits of their own. */
private const val ANSWER_MS = 15_000L

/** The HTTP side of the debug socket: listing, opening and activating tabs. */
class CdpHttp(private val connect: () -> Pipe, private val limitMs: Long = ANSWER_MS) {
    fun request(path: String, method: String = "GET"): String = connect().use { it.within(limitMs) { ask(it, path, method) } }

    private fun ask(pipe: Pipe, path: String, method: String): String {
        pipe.output.write("$method $path HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n".toByteArray())
        pipe.output.flush()
        val input = BufferedInputStream(pipe.input)
        val head = readHead(input)
        val length = head.drop(1).firstOrNull { it.startsWith("content-length:", ignoreCase = true) }
            ?.substringAfter(':')?.trim()?.toInt()
        val body = String(if (length != null) input.readExactly(length) else input.readBytes())
        if (" 200" !in head.first()) throw CdpException("$method ${path.substringBefore('?')}: ${head.first()} $body")
        return body
    }

    fun json(path: String, method: String = "GET"): JsonElement = request(path, method).let {
        // The parser's own message quotes what it read, and the tab list has the person's tabs in it.
        try { Json.parseToJsonElement(it) } catch (e: SerializationException) { throw CdpException("the browser's answer to $path can't be read") }
    }
}

/** A CDP session with one target, over a hand-written WebSocket client. */
class CdpSession(private val pipe: Pipe, path: String, limitMs: Long = ANSWER_MS) : Closeable {
    private val input = BufferedInputStream(pipe.input, 1 shl 16)
    private val ids = AtomicInteger()
    private val pending = ConcurrentHashMap<Int, CompletableDeferred<JsonObject>>()
    private val waiters = ConcurrentHashMap<CompletableDeferred<JsonObject>, String>()
    private val random = SecureRandom()

    @Volatile var closed = false
        private set

    init {
        val key = Base64.getEncoder().encodeToString(ByteArray(16).also(random::nextBytes))
        val status = pipe.within(limitMs) {
            pipe.output.write(
                ("GET $path HTTP/1.1\r\nHost: localhost\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n" +
                    "Sec-WebSocket-Key: $key\r\nSec-WebSocket-Version: 13\r\n\r\n").toByteArray()
            )
            pipe.output.flush()
            readHead(input).first()
        }
        if (" 101" !in status) {
            pipe.close()
            throw CdpException("WebSocket refused: $status")
        }
        thread(name = "cdp-reader", isDaemon = true) { readLoop() }
    }

    /** Sends one command. Null means no answer inside [timeoutMs]; the command may still take effect. */
    suspend fun tryCall(method: String, timeoutMs: Long, params: JsonObjectBuilder.() -> Unit = {}): JsonObject? {
        val id = ids.incrementAndGet()
        val reply = CompletableDeferred<JsonObject>()
        pending[id] = reply
        try {
            if (closed) throw CdpException("the tab's connection closed")
            send(
                buildJsonObject {
                    put("id", id)
                    put("method", method)
                    put("params", buildJsonObject(params))
                }.toString()
            )
            val message = withTimeoutOrNull(timeoutMs) { reply.await() } ?: return null
            message["error"]?.let { throw CdpException("$method: ${it.jsonObject["message"]?.jsonPrimitive?.contentOrNull}") }
            return message["result"]?.jsonObject ?: JsonObject(emptyMap())
        } finally {
            pending.remove(id)
        }
    }

    suspend fun call(method: String, timeoutMs: Long = 10_000, params: JsonObjectBuilder.() -> Unit = {}): JsonObject =
        tryCall(method, timeoutMs, params) ?: throw CdpException("$method: the browser didn't answer in ${timeoutMs / 1000} s")

    /** Starts listening for [event] before the caller does the thing that triggers it. */
    fun expect(event: String): CompletableDeferred<JsonObject> =
        CompletableDeferred<JsonObject>().also { d ->
            waiters[d] = event
            d.invokeOnCompletion { waiters.remove(d) }
        }

    override fun close() = shutdown(CdpException("the tab's connection closed"))

    private fun shutdown(cause: Throwable) {
        closed = true
        runCatching { pipe.close() }
        pending.values.forEach { it.completeExceptionally(cause) }
        waiters.keys.forEach { it.completeExceptionally(cause) }
    }

    private fun readLoop() {
        try {
            while (true) {
                val message = Json.parseToJsonElement(readMessage()).jsonObject
                val id = message["id"]?.jsonPrimitive?.int
                if (id != null) {
                    pending[id]?.complete(message)
                } else {
                    val method = message["method"]?.jsonPrimitive?.contentOrNull
                    waiters.filterValues { it == method }.keys.forEach {
                        it.complete(message["params"]?.jsonObject ?: JsonObject(emptyMap()))
                    }
                }
            }
        } catch (e: Exception) {
            shutdown(CdpException("the tab's connection closed (${e.javaClass.simpleName})"))
        }
    }

    private fun readMessage(): String {
        var text = ByteArray(0)
        while (true) {
            val b0 = input.readByte()
            val b1 = input.readByte()
            val length = when (val short = b1 and 0x7f) {
                126 -> input.readExactly(2).toLong()
                127 -> input.readExactly(8).toLong()
                else -> short.toLong()
            }
            if (length > MAX_MESSAGE) throw CdpException("message of $length bytes")
            val payload = input.readExactly(length.toInt())
            when (b0 and 0x0f) {
                OP_CONTINUATION, OP_TEXT -> {
                    text += payload
                    if (b0 and 0x80 != 0) return String(text)
                }
                OP_CLOSE -> throw EOFException("closed by the browser")
                OP_PING -> writeFrame(OP_PONG, payload)
            }
        }
    }

    private fun send(text: String) = writeFrame(OP_TEXT, text.toByteArray())

    @Synchronized
    private fun writeFrame(op: Int, payload: ByteArray) {
        val mask = ByteArray(4).also(random::nextBytes)
        val head = when {
            payload.size < 126 -> byteArrayOf((0x80 or op).toByte(), (0x80 or payload.size).toByte())
            payload.size < 1 shl 16 -> byteArrayOf(
                (0x80 or op).toByte(), (0x80 or 126).toByte(), (payload.size shr 8).toByte(), payload.size.toByte()
            )
            else -> byteArrayOf((0x80 or op).toByte(), (0x80 or 127).toByte()) +
                ByteArray(8) { (payload.size.toLong() shr (56 - 8 * it)).toByte() }
        }
        val masked = ByteArray(payload.size) { (payload[it].toInt() xor mask[it and 3].toInt()).toByte() }
        pipe.output.write(head + mask + masked)
        pipe.output.flush()
    }

    private companion object {
        const val OP_CONTINUATION = 0
        const val OP_TEXT = 1
        const val OP_CLOSE = 8
        const val OP_PING = 9
        const val OP_PONG = 10
        const val MAX_MESSAGE = 64L shl 20
    }
}

private fun readHead(input: InputStream): List<String> {
    val lines = mutableListOf<String>()
    while (true) {
        val line = StringBuilder()
        while (true) {
            val c = input.readByte()
            if (c == '\n'.code) break
            if (c != '\r'.code) line.append(c.toChar())
        }
        if (line.isEmpty()) return lines
        lines += line.toString()
    }
}

private fun InputStream.readByte(): Int = read().also { if (it < 0) throw EOFException() }

private fun InputStream.readExactly(n: Int): ByteArray {
    val out = ByteArray(n)
    var at = 0
    while (at < n) {
        val r = read(out, at, n - at)
        if (r < 0) throw EOFException()
        at += r
    }
    return out
}

private fun ByteArray.toLong(): Long = fold(0L) { acc, b -> (acc shl 8) or (b.toLong() and 0xff) }

fun JsonObject.str(key: String): String? = (this[key] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray
