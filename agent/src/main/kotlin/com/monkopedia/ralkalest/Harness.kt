package com.monkopedia.ralkalest

import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.util.Base64
import com.rousecontext.provider.IMcpProvider
import com.rousecontext.provider.McpProviderContract
import java.io.BufferedReader
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * Test builds only: stands in for Rouse. It binds the provider service, passes it a socket and
 * speaks MCP over it. The manifest entry needs android.permission.DUMP, which adb's shell holds.
 *
 *     adb shell content call --uri content://<package>.harness --method open --arg '{"url":"…"}'
 */
class Harness : ContentProvider() {
    private var link: Link? = null
    private var ai: String? = null

    private class Link(val connection: ServiceConnection, val socket: ParcelFileDescriptor) {
        val output = ParcelFileDescriptor.AutoCloseOutputStream(socket.dup())
        val input: BufferedReader = ParcelFileDescriptor.AutoCloseInputStream(socket).bufferedReader()
        private var id = 0

        fun request(method: String, params: JsonObject): JsonObject {
            val mine = ++id
            send(buildJsonObject { put("jsonrpc", "2.0"); put("id", mine); put("method", method); put("params", params) })
            while (true) {
                val reply = Json.parseToJsonElement(input.readLine() ?: error("EOF from the provider")).jsonObject
                if (reply.str("id") == "$mine") return reply
            }
        }

        fun send(message: JsonObject) {
            output.write((message.toString() + "\n").toByteArray())
            output.flush()
        }
    }

    private fun link(context: Context): Link = link ?: run {
        val binder = CompletableFuture<IBinder>()
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, service: IBinder) { binder.complete(service) }
            override fun onServiceDisconnected(name: ComponentName) = Unit
        }
        val intent = Intent(McpProviderContract.ACTION_MCP_PROVIDER)
            .setClassName(context, RalkalestProviderService::class.java.name)
        check(context.bindService(intent, connection, Context.BIND_AUTO_CREATE)) { "bind refused" }
        val provider = IMcpProvider.Stub.asInterface(binder.get(10, TimeUnit.SECONDS))
        check(provider.protocolVersion() == McpProviderContract.PROTOCOL_VERSION)
        val (mine, theirs) = ParcelFileDescriptor.createSocketPair()
        provider.connect(theirs)
        Link(connection, mine).also {
            it.request("initialize", buildJsonObject {
                put("protocolVersion", "2025-06-18")
                putJsonObject("capabilities") {}
                putJsonObject("clientInfo") { put("name", "Rouse Context"); put("version", "1") }
            })
            it.send(buildJsonObject { put("jsonrpc", "2.0"); put("method", "notifications/initialized") })
            link = it
        }
    }

    @Synchronized
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val context = requireNotNull(context)
        val start = System.currentTimeMillis()
        // The service checks who calls it. Without this it would see adb's shell, and rightly refuse;
        // the bind has to come from the app itself, whose own uid the provider library trusts.
        val caller = Binder.clearCallingIdentity()
        val out = Bundle()
        try {
            when (method) {
                "unbind" -> link?.let { it.output.close(); it.input.close(); context.unbindService(it.connection); link = null }
                // Makes the onboarding go wrong from now on, in later processes too.
                "fault" -> { kept(context).edit().putString("fault", arg).commit(); OnboardingActivity.fault = arg }
                // Keeps the light still, in later processes too, or lets it move again.
                "tilt" -> { kept(context).edit().putBoolean("tilt", arg != "off").commit(); TiltLight.on = arg != "off" }
                // The AI's name from now on, as Rouse passes it on if the person lets it. None at first, as with Rouse.
                "name" -> ai = Json.parseToJsonElement(arg ?: "{}").jsonObject.str("name")
                // F-Droid's build marks its first run as done by itself. Others don't with --disable-fre, and then never ask to be the default browser.
                "settled" -> context.getSharedPreferences("${context.packageName}_preferences", Context.MODE_PRIVATE).edit().putBoolean("first_run_flow", true).commit()
                "tools" -> out.putString("result", link(context).request("tools/list", JsonObject(emptyMap())).toString())
                else -> {
                    val reply = link(context).request("tools/call", buildJsonObject {
                        ai?.let { putJsonObject("_meta") { putJsonObject("com.rousecontext/caller") { put("client_id", "0".repeat(32)); put("client_name", it) } } }
                        put("name", method)
                        put("arguments", Json.parseToJsonElement(arg ?: "{}"))
                    })
                    val result = reply.obj("result") ?: error(reply.toString())
                    val block = result.arr("content")!!.first().jsonObject
                    out.putBoolean("isError", result.str("isError") == "true")
                    block.str("data")?.let {
                        val bytes = Base64.decode(it, Base64.DEFAULT)
                        File(context.cacheDir, "shot.jpg").writeBytes(bytes)
                        out.putString("result", "${block.str("mimeType")} ${bytes.size} bytes")
                    } ?: out.putString("result", block.str("text"))
                }
            }
        } catch (e: Exception) {
            link = null
            out.putString("harnessError", e.toString())
        }
        Binder.restoreCallingIdentity(caller)
        out.putLong("ms", System.currentTimeMillis() - start)
        return out
    }

    override fun openFile(uri: android.net.Uri, mode: String): ParcelFileDescriptor =
        ParcelFileDescriptor.open(File(requireNotNull(context).cacheDir, "shot.jpg"), ParcelFileDescriptor.MODE_READ_ONLY)

    /** Before the app's first window. */
    override fun onCreate(): Boolean {
        context?.let(::kept)?.let { OnboardingActivity.fault = it.getString("fault", null); TiltLight.on = it.getBoolean("tilt", true) }
        return true
    }
    private fun kept(context: Context) = context.getSharedPreferences("harness", Context.MODE_PRIVATE)
    override fun query(u: android.net.Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?) = null
    override fun getType(uri: android.net.Uri): String? = null
    override fun insert(uri: android.net.Uri, values: ContentValues?) = null
    override fun delete(uri: android.net.Uri, s: String?, a: Array<String>?) = 0
    override fun update(uri: android.net.Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
}
