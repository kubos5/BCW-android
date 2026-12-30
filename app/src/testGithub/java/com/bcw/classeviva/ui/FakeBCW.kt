package com.bcw.classeviva.ui

import com.bcw.classeviva.data.obj
import com.bcw.classeviva.data.smart.engine.SmartReadings
import com.bcw.classeviva.util.parseJson
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int

/**
 * Un server BCW con un account Classeviva abbinato e le impostazioni con la loro versione, come BCW-api.
 * [requests] tiene metodo e percorso di ogni richiesta.
 */
internal class FakeBCW {
    private val socket = ServerSocket(0)
    val url = "http://localhost:${socket.localPort}"
    @Volatile var data = JsonObject(emptyMap())
    @Volatile var version = 0
    @Volatile var accounts = """[{"id": "a1", "name": "Studente Prova", "credentials": {"username": "prova", "password": "prova", "ident": "S1X"}}]"""
    val requests = CopyOnWriteArrayList<String>()

    init {
        thread(isDaemon = true) { while (!socket.isClosed) runCatching { socket.accept() }.getOrNull()?.let { c -> thread(isDaemon = true) { runCatching { c.use(::answer) } } } }
    }

    val readings: JsonObject get() = data[SmartReadings.KEY] as? JsonObject ?: JsonObject(emptyMap())
    fun close() = socket.close()

    private fun answer(client: java.net.Socket) {
        val input = client.getInputStream()
        val head = StringBuilder()
        while (!head.endsWith("\r\n\r\n")) head.append(input.read().also { if (it < 0) return }.toChar())
        val length = Regex("content-length: (\\d+)", RegexOption.IGNORE_CASE).find(head)?.groupValues?.get(1)?.toInt() ?: 0
        val body = String(input.readNBytes(length))
        val (method, path) = head.lineSequence().first().split(' ')
        requests += "$method $path"
        val (status, answer) = reply(method, path, body)
        val bytes = answer.toString().toByteArray()
        client.getOutputStream().apply {
            write("HTTP/1.1 $status -\r\nX-BCW-API: 1\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
            write(bytes)
            flush()
        }
    }

    @Synchronized
    private fun reply(method: String, path: String, body: String): Pair<Int, JsonElement> = when {
        path == "/auth/login" -> 200 to parseJson("""{"token": "t", "user": {"id": "u", "username": "prova"}}""")!!
        path == "/accounts" -> 200 to parseJson("""{"accounts": $accounts}""")!!
        path == "/sync/settings" && method == "GET" -> 200 to obj("version" to version, "data" to data)
        path == "/sync/settings" -> {
            val sent = parseJson(body) as JsonObject
            if ((sent["baseVersion"] as JsonPrimitive).int != version) 409 to obj("error" to "conflict", "message" to "Conflitto", "version" to version, "data" to data)
            else { data = sent["data"] as JsonObject; version += 1; 200 to obj("version" to version) }
        }
        else -> 200 to obj("version" to 0)
    }

    /** Un altro dispositivo salva la sua risposta. */
    @Synchronized
    fun answered(kind: String, id: String, value: String) {
        val list = JsonObject((readings[kind] as? JsonObject).orEmpty() + (id to JsonPrimitive(value)))
        data = JsonObject(data + (SmartReadings.KEY to JsonObject(readings + (kind to list))))
        version += 1
    }
}
