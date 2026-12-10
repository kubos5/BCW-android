package com.bcw.classeviva.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/**
 * Rinnovo del token di Classeviva. L'aggiornamento manda sette richieste insieme: se il server rifiuta il
 * token, l'accesso si rifà una volta sola e chi riceve il rifiuto dopo il rinnovo riprova con il token nuovo.
 */
class ClassevivaClientTest {
    /** Server finto (nessuna credenziale vera): ogni accesso dà un token nuovo, quelli scaduti ricevono 401. */
    private class FakeServer : Transport {
        val logins = AtomicInteger(0)
        val expired = mutableSetOf<String>()

        override suspend fun send(method: String, path: String, body: String?, token: String?): HttpResult {
            if (path == "/auth/login") {
                delay(50)
                val token = "token-${logins.incrementAndGet()}"
                val json = """{"ident":"S1234567X","firstName":"Prova","lastName":"Prova","token":"$token","expire":"2099-01-01T00:00:00+01:00"}"""
                return HttpResult(200, "application/json", null, json.toByteArray())
            }
            // Le risposte arrivano in tempi diversi: alcune dopo che il rinnovo è già finito.
            delay(if (path.endsWith("/0")) 10 else 10L + path.last().digitToInt() * 30)
            return if (token != null && token !in expired) HttpResult(200, "application/json", null, "{}".toByteArray())
            else HttpResult(401, "application/json", null, """{"error":"token scaduto"}""".toByteArray())
        }
    }

    @Test fun expiredTokenIsRenewedOnce() = runBlocking {
        val server = FakeServer()
        val client = ClassevivaClient(server, "prova-token", Credentials("utente-di-prova", "password-di-prova", null))
        client.login()
        assertEquals("token-1", client.token)
        // Il server non accetta più il token, anche se per il client è ancora valido.
        server.expired += "token-1"

        val results = (0..6).map { i -> async { client.raw("GET", "prova/$i") } }.awaitAll()

        assertTrue("Tutte le richieste riescono dopo il rinnovo", results.all { it.status == 200 })
        assertEquals("Un solo accesso per il rinnovo", 2, server.logins.get())
        assertEquals("token-2", client.token)
    }
}
