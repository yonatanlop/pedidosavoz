package com.pedidosavoz.app

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pedidosavoz.app.data.AgotadoRequest
import com.pedidosavoz.app.data.ApiClient
import com.pedidosavoz.app.data.ClaveRequest
import com.pedidosavoz.app.data.PedidoResponse
import com.pedidosavoz.app.data.SessionManager
import com.pedidosavoz.app.voice.Anunciador
import com.pedidosavoz.app.voice.VoiceState
import com.pedidosavoz.app.voice.normalizarTexto
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class CocinaViewModel(application: Application) : AndroidViewModel(application) {

    private val session = SessionManager(application)
    private val anunciador = Anunciador(application)

    var activa by mutableStateOf(false)
        private set
    var pendientes by mutableStateOf<List<PedidoResponse>>(emptyList())
        private set
    var apartados by mutableStateOf<List<PedidoResponse>>(emptyList())
        private set
    var mensaje by mutableStateOf<String?>(null)
    // El servidor pide la clave de cocina (primera vez, o la cambiaron).
    var pedirClave by mutableStateOf(false)
        private set
    var claveError by mutableStateOf<String?>(null)
        private set
    var verificandoClave by mutableStateOf(false)
        private set
    var voiceState by mutableStateOf<VoiceState>(VoiceState.Idle)

    private var pollingJob: Job? = null
    private var ultimoRecordatorio = 0L

    fun activar() {
        activa = true
        mensaje = null
        if (pollingJob?.isActive != true) {
            ultimoRecordatorio = System.currentTimeMillis()
            pollingJob = viewModelScope.launch {
                while (true) {
                    cargarPendientes()
                    recordarApartados()
                    delay(4000)
                }
            }
        }
    }

    fun desactivar() {
        activa = false
        pollingJob?.cancel()
        pollingJob = null
        voiceState = VoiceState.Idle
    }

    private fun autorizacion(): String? = session.tokenCocina?.let { "Bearer $it" }

    private var reautenticando = false
    // Clave guardada que el servidor ya rechazo: no se vuelve a intentar con ella (evita
    // contar intentos fallidos cada 4 s); se reintenta solo si la cambian.
    private var claveGuardadaRechazada: String? = null

    // El servidor rechazo el token (falta, vencio o cambiaron la clave). Primero intenta entrar en
    // silencio con la clave guardada en el telefono; solo pide la clave si no hay o ya no sirve.
    private suspend fun claveRechazada() {
        session.tokenCocina = null
        val guardada = session.claveCocina?.takeIf { it.isNotBlank() }

        if (guardada != null && guardada != claveGuardadaRechazada) {
            if (reautenticando) return
            reautenticando = true
            try {
                val response = ApiClient.create(session.serverUrl).accesoCocina(ClaveRequest(guardada))
                val token = response.body()?.token
                if (response.isSuccessful && token != null) {
                    session.tokenCocina = token
                    pedirClave = false
                    return
                }
                if (response.code() != 403) return // 429 u otro problema pasajero: se reintenta luego
                claveGuardadaRechazada = guardada
            } catch (e: Exception) {
                return
            } finally {
                reautenticando = false
            }
        }

        claveError = if (guardada != null) "La clave guardada en este teléfono ya no sirve. Escribe la nueva." else null
        pedirClave = true
    }

    fun enviarClave(clave: String) {
        if (clave.isBlank() || verificandoClave) return
        verificandoClave = true
        claveError = null
        viewModelScope.launch {
            try {
                val response = ApiClient.create(session.serverUrl).accesoCocina(ClaveRequest(clave.trim()))
                val token = response.body()?.token
                if (response.isSuccessful && token != null) {
                    session.tokenCocina = token
                    session.claveCocina = clave.trim() // queda guardada para la proxima vez
                    claveGuardadaRechazada = null
                    pedirClave = false
                    mensaje = null
                } else {
                    claveError = when (response.code()) {
                        403 -> "Clave incorrecta"
                        429 -> "Demasiados intentos. Espera unos minutos."
                        else -> "No se pudo comprobar la clave (${response.code()})"
                    }
                }
            } catch (e: Exception) {
                claveError = "No se pudo conectar: ${e.message ?: e::class.simpleName}"
            } finally {
                verificandoClave = false
            }
        }
    }

    private suspend fun cargarPendientes() {
        try {
            val api = ApiClient.create(session.serverUrl)
            val response = api.listarPedidos(autorizacion(), "pendiente", apartado = false)
            if (response.code() == 401) {
                claveRechazada()
                return
            }
            if (response.isSuccessful) {
                pendientes = response.body().orEmpty()
            }
            val respuestaApartados = api.listarPedidos(autorizacion(), "pendiente", apartado = true)
            if (respuestaApartados.isSuccessful) {
                apartados = respuestaApartados.body().orEmpty()
            }
        } catch (e: Exception) {
            // Silencioso: se reintenta en el proximo ciclo de sondeo.
        }
    }

    // Cada 10 minutos recuerda por voz que hay apartados sin atender.
    private fun recordarApartados() {
        if (apartados.isEmpty()) {
            ultimoRecordatorio = System.currentTimeMillis()
            return
        }
        if (System.currentTimeMillis() - ultimoRecordatorio >= INTERVALO_RECORDATORIO_MS) {
            ultimoRecordatorio = System.currentTimeMillis()
            val n = apartados.size
            anunciador.decir(
                if (n == 1) "Atencion, hay un apartado sin atender"
                else "Atencion, hay $n apartados sin atender"
            )
        }
    }

    fun procesarFrase(texto: String) {
        val normalizado = normalizarTexto(texto)
        // Cocina se equivoco o repusieron: "ya hay almuerzo", "volvio el cerdo".
        val reabrir = TRIGGERS_REABRIR.firstOrNull { normalizado.contains(it) }
        if (reabrir != null) {
            val plato = limpiarPlato(normalizado.substringAfter(reabrir))
            if (plato.isBlank()) {
                mensaje = "Dime que volvio, por ejemplo \"ya hay almuerzo\""
            } else {
                reabrirAgotado(plato)
            }
            return
        }

        val trigger = TRIGGERS_AGOTADO.firstOrNull { normalizado.contains(it) }
        if (trigger != null) {
            val plato = limpiarPlato(normalizado.substringAfter(trigger))
            if (plato.isBlank()) {
                mensaje = "Dime que plato se acabo, por ejemplo \"se acabo la sopa\""
            } else {
                marcarAgotado(plato)
            }
            return
        }

        if (normalizado.contains("apartad")) {
            procesarApartadoListo(normalizado.substringAfter("apartad"))
            return
        }

        val numero = extraerNumeroPedido(texto)
        if (numero == null) {
            mensaje = "No entendi un numero de pedido: \"$texto\""
            return
        }
        val pedido = pendientes.filter { it.numero_turno == numero }.minByOrNull { it.hora_creacion }
        if (pedido == null) {
            mensaje = "No hay un pedido pendiente #$numero"
            return
        }
        marcarListo(pedido)
    }

    // "apartado 3 listo": marca como listo el apartado con ese numero.
    private fun procesarApartadoListo(resto: String) {
        val numero = extraerNumeroPedido(resto)
        if (numero == null) {
            mensaje = "Dime el numero del apartado, por ejemplo \"apartado 3 listo\""
            return
        }
        val apartado = apartados.filter { it.numero_apartado == numero }.maxByOrNull { it.id }
        if (apartado == null) {
            mensaje = "No hay un apartado pendiente #$numero"
            return
        }
        marcarListo(apartado)
    }

    private fun reabrirAgotado(nombrePlato: String) {
        viewModelScope.launch {
            try {
                val api = ApiClient.create(session.serverUrl)
                val response = api.reabrirAgotado(autorizacion(), AgotadoRequest(nombrePlato))
                if (response.code() == 401) claveRechazada()
                mensaje = when {
                    response.isSuccessful -> "Ya hay de nuevo: $nombrePlato"
                    response.code() == 404 -> "\"$nombrePlato\" no estaba agotado hoy"
                    else -> "No se pudo reabrir \"$nombrePlato\" (${response.code()})"
                }
            } catch (e: Exception) {
                mensaje = "No se pudo reabrir: ${e.message ?: e::class.simpleName}"
            }
        }
    }

    private fun marcarAgotado(nombrePlato: String) {
        viewModelScope.launch {
            try {
                val api = ApiClient.create(session.serverUrl)
                val response = api.marcarAgotado(autorizacion(), AgotadoRequest(nombrePlato))
                if (response.code() == 401) claveRechazada()
                if (response.isSuccessful && response.code() == 200) {
                    // 200 = el servidor ya lo tenia agotado hoy (no se duplica).
                    mensaje = "Ya estaba marcado como agotado: $nombrePlato"
                } else if (response.isSuccessful) {
                    mensaje = if (esAlmuerzoCompleto(nombrePlato)) "ALMUERZO AGOTADO: ya no se reciben pedidos"
                    else "Marcado como agotado: $nombrePlato"
                } else {
                    mensaje = "No se pudo marcar agotado \"$nombrePlato\" (${response.code()})"
                }
            } catch (e: Exception) {
                mensaje = "No se pudo marcar agotado: ${e.message ?: e::class.simpleName}"
            }
        }
    }

    fun marcarListo(pedido: PedidoResponse) {
        viewModelScope.launch {
            try {
                val api = ApiClient.create(session.serverUrl)
                val response = api.marcarListo(autorizacion(), pedido.id)
                if (response.code() == 401) claveRechazada()
                if (response.isSuccessful) {
                    mensaje = if (pedido.apartado) "Apartado #${pedido.numero_apartado} marcado como listo"
                    else "Pedido #${pedido.numero_turno} marcado como listo"
                    pendientes = pendientes.filter { it.id != pedido.id }
                    apartados = apartados.filter { it.id != pedido.id }
                } else {
                    mensaje = "No se pudo marcar el pedido #${pedido.numero_turno} (${response.code()})"
                }
            } catch (e: Exception) {
                mensaje = "No se pudo marcar el pedido: ${e.message ?: e::class.simpleName}"
            }
        }
    }

    override fun onCleared() {
        anunciador.apagar()
        super.onCleared()
    }

    companion object {
        private const val INTERVALO_RECORDATORIO_MS = 10 * 60 * 1000L
        private val TRIGGERS_AGOTADO = listOf(
            "se acabaron", "se acabo", "se terminaron", "se termino", "ya no hay", "no hay mas", "no quedan"
        )
        private val TRIGGERS_REABRIR = listOf("ya hay ", "volvio ", "volvieron ", "hay de nuevo ")

        // Quita muletillas que sobran al nombre del plato ("mas almuerzo", "el cerdo de nuevo").
        private fun limpiarPlato(texto: String): String =
            texto.trim()
                .removePrefix("mas ").removeSuffix(" de nuevo").removeSuffix(" otra vez")
                .trim()

        private fun esAlmuerzoCompleto(nombre: String): Boolean {
            val relleno = setOf("el", "los", "la", "las", "de", "mas", "todo", "todos", "todas", "completo", "completos", "hoy", "ya")
            val clave = nombre.split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() && it !in relleno }
            return clave.isNotEmpty() && clave.all { it == "almuerzo" || it == "almuerzos" }
        }

        private val NUMEROS_TEXTO = mapOf(
            "cero" to 0, "un" to 1, "uno" to 1, "una" to 1, "dos" to 2, "tres" to 3, "cuatro" to 4,
            "cinco" to 5, "seis" to 6, "siete" to 7, "ocho" to 8, "nueve" to 9, "diez" to 10,
            "once" to 11, "doce" to 12, "trece" to 13, "catorce" to 14, "quince" to 15,
            "dieciseis" to 16, "diecisiete" to 17, "dieciocho" to 18, "diecinueve" to 19,
            "veinte" to 20, "veintiuno" to 21, "veintidos" to 22, "veintitres" to 23,
            "veinticuatro" to 24, "veinticinco" to 25, "veintiseis" to 26, "veintisiete" to 27,
            "veintiocho" to 28, "veintinueve" to 29, "treinta" to 30
        )

        fun extraerNumeroPedido(texto: String): Int? {
            val normalizado = normalizarTexto(texto)

            Regex("\\d+").find(normalizado)?.let { return it.value.toIntOrNull() }

            for (palabra in normalizado.split(Regex("\\s+"))) {
                NUMEROS_TEXTO[palabra]?.let { return it }
            }
            return null
        }
    }
}
