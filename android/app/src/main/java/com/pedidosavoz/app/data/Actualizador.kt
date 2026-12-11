package com.pedidosavoz.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class VersionDisponible(
    val versionCode: Int,
    val versionName: String,
    val apk: String,
    val sha256: String
)

// Actualizacion de la app desde el propio servidor (sin Google Play).
object Actualizador {

    // Fija y por HTTPS a proposito: NO usa la URL configurable de la app, para
    // que nadie pueda hacer que un celular descargue un APK de otro servidor.
    private const val URL_DESCARGAS = "https://pedidoavoz.duckdns.org/descargas/"
    private val NOMBRE_APK = Regex("^[A-Za-z0-9_-][A-Za-z0-9._-]*\\.apk$")

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followSslRedirects(false) // nunca pasar de https a http
        .build()

    suspend fun consultar(): VersionDisponible = withContext(Dispatchers.IO) {
        val peticion = Request.Builder().url("${URL_DESCARGAS}version.json").build()
        client.newCall(peticion).execute().use { respuesta ->
            if (!respuesta.isSuccessful) throw IOException("HTTP ${respuesta.code}")
            val json = JSONObject(respuesta.body!!.string())
            VersionDisponible(
                versionCode = json.getInt("versionCode"),
                versionName = json.getString("versionName"),
                apk = json.getString("apk"),
                sha256 = json.getString("sha256")
            )
        }
    }

    // Descarga el APK a la cache y comprueba su SHA-256 antes de entregarlo.
    suspend fun descargar(context: Context, version: VersionDisponible): File = withContext(Dispatchers.IO) {
        if (!NOMBRE_APK.matches(version.apk)) throw IOException("Nombre de archivo no valido")

        val carpeta = File(context.cacheDir, "actualizacion")
        carpeta.deleteRecursively()
        carpeta.mkdirs()
        val destino = File(carpeta, version.apk)
        val resumen = MessageDigest.getInstance("SHA-256")

        val peticion = Request.Builder().url(URL_DESCARGAS + version.apk).build()
        client.newCall(peticion).execute().use { respuesta ->
            if (!respuesta.isSuccessful) throw IOException("HTTP ${respuesta.code}")
            respuesta.body!!.byteStream().use { entrada ->
                destino.outputStream().use { salida ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val leidos = entrada.read(buffer)
                        if (leidos < 0) break
                        resumen.update(buffer, 0, leidos)
                        salida.write(buffer, 0, leidos)
                    }
                }
            }
        }

        val sha256 = resumen.digest().joinToString("") { "%02x".format(it) }
        if (!sha256.equals(version.sha256, ignoreCase = true)) {
            destino.delete()
            throw IOException("El archivo descargado no coincide, intenta de nuevo")
        }
        destino
    }

    fun puedeInstalar(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

    // Pantalla de Android donde se permite, una vez, instalar desde esta app.
    fun intentPermiso(context: Context) = Intent(
        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
        Uri.parse("package:${context.packageName}")
    )

    // Abre el instalador de Android (siempre pide confirmacion al usuario).
    fun intentInstalar(context: Context, apk: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}
