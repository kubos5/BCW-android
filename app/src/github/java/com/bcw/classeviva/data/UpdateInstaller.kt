package com.bcw.classeviva.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.security.MessageDigest

/**
 * Scarica l'APK di una release nella cache, verifica l'impronta se GitHub la dà e passa all'installer
 * di sistema, che chiede la conferma all'utente. Il file temporaneo va cancellato subito dopo la
 * consegna al PackageInstaller (che ne ha già letto il contenuto). Serve il permesso "installa app
 * sconosciute": se manca, `requestInstallPermission` apre la schermata di sistema per attivarlo.
 */
class UpdateInstaller(private val context: Context) {
    private val dir: File get() = File(context.cacheDir, "updates").apply { mkdirs() }

    data class Prepared(val file: File)

    /** Il telefono può installare aggiornamenti provenienti da BCW? */
    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    /** Apre la schermata di sistema che permette a BCW di installare app. */
    fun requestInstallPermission() {
        val intent = Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    /** Scarica l'APK con il suo progresso (0-1) e verifica l'impronta SHA-256, se l'asset la dà. */
    suspend fun download(asset: ReleaseAsset, onProgress: (Float) -> Unit): Result<Prepared> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder().url(asset.url).header("User-Agent", "BCW-Android").build()
            Http.client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) error("Il server ha risposto ${response.code}")
                val total = response.body!!.contentLength()
                val digest = MessageDigest.getInstance("SHA-256")
                val target = File(dir, asset.name.ifEmpty { "BCW-update.apk" })
                response.body!!.byteStream().use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var read = 0L
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            output.write(buffer, 0, n)
                            digest.update(buffer, 0, n)
                            read += n
                            if (total > 0) onProgress((read.toFloat() / total).coerceIn(0f, 1f))
                        }
                    }
                }
                if (asset.sha256 != null) {
                    val actual = digest.digest().joinToString("") { "%02x".format(it) }
                    if (!actual.equals(asset.sha256, ignoreCase = true)) {
                        target.delete()
                        error("L'APK scaricato non è quello pubblicato (l'impronta non coincide).")
                    }
                }
                Prepared(target)
            }
        }
    }

    /** Passa l'APK all'installer di sistema e cancella il file temporaneo. `message` è l'eventuale motivo di un fallimento. */
    fun install(file: File, onComplete: (String?) -> Unit) {
        try {
            val installer = context.packageManager.packageInstaller
            val params = android.content.pm.PackageInstaller.SessionParams(android.content.pm.PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            val sessionId = installer.createSession(params)
            val session = installer.openSession(sessionId)
            session.use {
                file.inputStream().use { input -> session.openWrite("BCW.apk", 0, file.length()).use { output -> input.copyTo(output) } }
                // Risposta al receiver esplicito: con la conferma dell'utente da dare apre la schermata di sistema.
                val intent = Intent(context, com.bcw.classeviva.platform.InstallStatusReceiver::class.java)
                val pending = android.app.PendingIntent.getBroadcast(
                    context, sessionId, intent,
                    android.app.PendingIntent.FLAG_MUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
                )
                session.commit(pending.intentSender)
            }
            onComplete(null)
        } catch (e: Exception) {
            onComplete(e.message ?: "L'installazione non è partita.")
        } finally {
            // Il contenuto è nel gestore delle sessioni del sistema: il file temporaneo non serve più.
            file.delete()
        }
    }
}
