package com.pedidosavoz.app

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pedidosavoz.app.data.ApiClient
import com.pedidosavoz.app.data.PedidoRequest
import com.pedidosavoz.app.data.RegistroRequest
import com.pedidosavoz.app.data.SessionManager
import com.pedidosavoz.app.voice.Anunciador
import com.pedidosavoz.app.voice.VoiceState
import com.pedidosavoz.app.voice.normalizarTexto
import com.pedidosavoz.app.voice.pedidoMencionaPlato
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class PedidoViewModel(application: Application) : AndroidViewModel(application) {

    val session = SessionManager(application)
    private val anunciador = Anunciador(application)

    var loggedIn by mutableStateOf(session.isLoggedIn())
        private set
    var meseraNombre by mutableStateOf(session.meseraNombre.orEmpty())
        private set
    var serverUrl by mutableStateOf(session.serverUrl)
        private set
    var registroLoading by mutableStateOf(false)
        private set
    var registroError by mutableStateOf<String?>(null)
        private set

    // Pantalla "Configurar telefono": aqui se escriben (una vez) las claves del personal.
    var configurando by mutableStateOf(false)
        private set
    var hayClaveMeseras by mutableStateOf(!session.claveMeseras.isNullOrBlank())
        private set
    var hayClaveCocina by mutableStateOf(!session.claveCocina.isNullOrBlank())
        private set

    var voiceState by mutableStateOf<VoiceState>(VoiceState.Idle)
    var textoPedido by mutableStateOf("")
    var enviando by mutableStateOf(false)
        private set
    var mensaje by mutableStateOf<String?>(null)
    var advertenciaAgotado by mutableStateOf<String?>(null)
        private set

    // Estado compartido con cocina (se consulta cada pocos segundos, asi todas las
    // meseras se enteran aunque estuvieran tomando un pedido cuando se acabo algo).
    var almuerzoAgotado by mutableStateOf(false)
        private set
    var agotadosHoy by mutableStateOf<List<String>>(emptyList())
        private set

    private var vigilanciaJob: Job? = null
    private var idsVistos: Set<Int>? = null

    init {
        if (loggedIn) iniciarVigilancia()
    }

    private fun iniciarVigilancia() {
        if (vigilanciaJob?.isActive == true) return
        idsVistos = null
        vigilanciaJob = viewModelScope.launch {
            while (true) {
                revisarAgotados()
                delay(INTERVALO_AGOTADOS_MS)
            }
        }
    }

    private fun detenerVigilancia() {
        vigilanciaJob?.cancel()
        vigilanciaJob = null
        almuerzoAgotado = false
        agotadosHoy = emptyList()
    }

    // Consulta el estado de agotados y avisa por voz/dialogo si afecta a lo que la mesera esta haciendo.
    private suspend fun revisarAgotados() {
        val estado = try {
            ApiClient.create(session.serverUrl).estadoAgotados().body()
        } catch (e: Exception) {
            null
        } ?: return

        val eraAgotado = almuerzoAgotado
        almuerzoAgotado = estado.almuerzo_agotado
        agotadosHoy = estado.agotados.map { it.nombre_plato }.filter { !esAlmuerzo(it) }
            .distinctBy { normalizarTexto(it).replace(Regex("^(el|la|los|las) "), "").trim() }

        val vistos = idsVistos
        idsVistos = estado.agotados.map { it.id }.toSet()
        // La primera lectura solo fija la base: no se anuncia lo que ya estaba agotado.
        if (vistos != null) {
            val nuevos = estado.agotados.filter { it.id !in vistos }
            if (estado.almuerzo_agotado && !eraAgotado && nuevos.any { esAlmuerzo(it.nombre_plato) }) {
                anunciador.decir("$meseraNombre, atencion, se acabo el almuerzo. Ya no se pueden tomar mas pedidos")
            } else {
                // Un plato nuevo que aparece en el pedido que esta dictando.
                val afecta = nuevos.firstOrNull {
                    !esAlmuerzo(it.nombre_plato) && pedidoMencionaPlato(textoPedido, it.nombre_plato)
                }
                if (afecta != null) {
                    advertenciaAgotado = afecta.nombre_plato
                    anunciador.decir("$meseraNombre, ya no hay ${afecta.nombre_plato}")
                }
            }
        }
    }

    private fun esAlmuerzo(nombre: String): Boolean {
        val palabras = normalizarTexto(nombre).split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() }
        val relleno = setOf("el", "los", "la", "las", "de", "mas", "todo", "todos", "todas", "completo", "completos", "hoy", "ya", "no", "hay")
        val clave = palabras.filter { it !in relleno }
        return clave.isNotEmpty() && clave.all { it == "almuerzo" || it == "almuerzos" }
    }

    fun actualizarServerUrl(url: String) {
        serverUrl = url
        session.serverUrl = url
    }

    fun abrirConfig() {
        configurando = true
    }

    fun cerrarConfig() {
        configurando = false
    }

    // Una clave vacia conserva la que ya estaba guardada.
    fun guardarClaves(meseras: String, cocina: String) {
        if (meseras.isNotBlank()) session.claveMeseras = meseras.trim()
        if (cocina.isNotBlank()) {
            session.claveCocina = cocina.trim()
            session.tokenCocina = null // el proximo acceso de cocina usa la clave nueva
        }
        actualizarEstadoClaves()
        registroError = null
        configurando = false
    }

    fun borrarClaves() {
        session.claveMeseras = null
        session.claveCocina = null
        session.tokenCocina = null
        actualizarEstadoClaves()
    }

    private fun actualizarEstadoClaves() {
        hayClaveMeseras = !session.claveMeseras.isNullOrBlank()
        hayClaveCocina = !session.claveCocina.isNullOrBlank()
    }

    // La mesera solo escribe su nombre: la clave de meseras es la guardada en este telefono.
    fun registrarse(nombre: String) {
        if (nombre.isBlank()) return
        val clave = session.claveMeseras
        if (clave.isNullOrBlank()) {
            registroError = MSG_SIN_CLAVE_TELEFONO
            return
        }

        registroLoading = true
        registroError = null
        viewModelScope.launch {
            try {
                val api = ApiClient.create(session.serverUrl)
                val response = api.registrar(RegistroRequest(nombre, clave))
                val body = response.body()
                if (response.isSuccessful && body != null) {
                    session.token = body.token
                    session.meseraNombre = body.mesera.nombre
                    meseraNombre = body.mesera.nombre
                    loggedIn = true
                    iniciarVigilancia()
                } else {
                    registroError = when (response.code()) {
                        403 -> MSG_CLAVE_RECHAZADA
                        429 -> "Demasiados intentos con clave incorrecta. Espera unos minutos."
                        else -> "No se pudo registrar, intenta de nuevo"
                    }
                }
            } catch (e: Exception) {
                registroError = "No se pudo conectar: ${e.message ?: e::class.simpleName}"
            } finally {
                registroLoading = false
            }
        }
    }

    fun enviarPedido() {
        val texto = textoPedido.trim()
        if (texto.isEmpty() || session.token == null) return

        enviando = true
        mensaje = null
        advertenciaAgotado = null
        viewModelScope.launch {
            val api = ApiClient.create(session.serverUrl)

            // Revalida justo antes de enviar: el sondeo puede ir unos segundos atrasado.
            runCatching { api.estadoAgotados().body() }.getOrNull()?.let { estado ->
                almuerzoAgotado = estado.almuerzo_agotado
                if (estado.almuerzo_agotado) {
                    anunciador.decir("$meseraNombre, se acabo el almuerzo. No se pueden tomar mas pedidos")
                    enviando = false
                    return@launch
                }
            }

            // Si falla consultar agotados (ej. sin conexion momentanea), no bloqueamos
            // el envio del pedido por un chequeo secundario: se trata como "sin coincidencia".
            val coincidencia = runCatching { api.listarAgotados().body() }
                .getOrNull()
                .orEmpty()
                .firstOrNull { pedidoMencionaPlato(texto, it.nombre_plato) }

            if (coincidencia != null) {
                advertenciaAgotado = coincidencia.nombre_plato
                anunciador.decir("$meseraNombre, ya no hay ${coincidencia.nombre_plato}")
                enviando = false
                return@launch
            }

            enviarAhora(texto)
        }
    }

    fun descartarAdvertenciaAgotado() {
        advertenciaAgotado = null
    }

    private sealed interface Renovacion {
        object Lista : Renovacion
        class Cerrar(val texto: String) : Renovacion // la clave guardada falta o ya no sirve
        class Falla(val texto: String) : Renovacion // problema pasajero: no se cierra la sesion
    }

    // El servidor rechazo la sesion (anterior a las claves, o cambiaron la clave): se vuelve a
    // registrar a la misma mesera en silencio con la clave guardada en el telefono.
    private suspend fun renovarSesion(): Renovacion {
        val clave = session.claveMeseras
        if (clave.isNullOrBlank() || meseraNombre.isBlank()) return Renovacion.Cerrar(MSG_SESION_SIN_CLAVE)
        return try {
            val response = ApiClient.create(session.serverUrl).registrar(RegistroRequest(meseraNombre, clave))
            val body = response.body()
            when {
                response.isSuccessful && body != null -> {
                    session.token = body.token
                    session.meseraNombre = body.mesera.nombre
                    meseraNombre = body.mesera.nombre
                    Renovacion.Lista
                }
                response.code() == 403 -> Renovacion.Cerrar(MSG_CLAVE_RECHAZADA)
                response.code() == 429 -> Renovacion.Falla("Demasiados intentos con clave incorrecta. Espera unos minutos.")
                else -> Renovacion.Falla("No se pudo renovar la sesión (${response.code()})")
            }
        } catch (e: Exception) {
            Renovacion.Falla("No se pudo conectar: ${e.message ?: e::class.simpleName}")
        }
    }

    // Vuelve a la pantalla de registro. El texto del pedido se conserva para no perder lo dictado.
    private fun cerrarSesionPorRechazo(texto: String) {
        detenerVigilancia()
        session.clearSession()
        loggedIn = false
        voiceState = VoiceState.Idle
        registroError = texto
    }

    private suspend fun enviarAhora(texto: String, reintento: Boolean = false) {
        val token = session.token ?: return
        try {
            val api = ApiClient.create(session.serverUrl)
            val response = api.crearPedido("Bearer $token", PedidoRequest(texto))
            val body = response.body()
            if (response.isSuccessful && body != null) {
                mensaje = if (body.apartado) "Apartado #${body.numero_apartado} enviado" else "Pedido #${body.numero_turno} enviado"
                textoPedido = ""
                voiceState = VoiceState.Idle
            } else if (response.code() == 401) {
                if (reintento) {
                    cerrarSesionPorRechazo(MSG_SESION_SIN_CLAVE)
                } else {
                    when (val r = renovarSesion()) {
                        is Renovacion.Lista -> {
                            enviarAhora(texto, reintento = true)
                            return
                        }
                        is Renovacion.Cerrar -> cerrarSesionPorRechazo(r.texto)
                        is Renovacion.Falla -> mensaje = r.texto
                    }
                }
            } else if (response.code() == 409) {
                // El servidor tiene la ultima palabra: cocina acaba de decir que se acabo el almuerzo.
                almuerzoAgotado = true
                anunciador.decir("$meseraNombre, se acabo el almuerzo. No se pueden tomar mas pedidos")
            } else {
                mensaje = "No se pudo enviar el pedido (${response.code()})"
            }
        } catch (e: Exception) {
            mensaje = "No se pudo enviar el pedido: ${e.message ?: e::class.simpleName}"
        } finally {
            enviando = false
        }
    }

    fun descartarPedido() {
        textoPedido = ""
        voiceState = VoiceState.Idle
        mensaje = null
        advertenciaAgotado = null
    }

    fun cerrarSesion() {
        detenerVigilancia()
        session.clearSession()
        loggedIn = false
        textoPedido = ""
        voiceState = VoiceState.Idle
        mensaje = null
        advertenciaAgotado = null
    }

    companion object {
        private const val INTERVALO_AGOTADOS_MS = 4000L
        private const val MSG_SIN_CLAVE_TELEFONO =
            "Este teléfono todavía no tiene la clave de meseras. Toca \"Configurar teléfono\" y escríbela."
        private const val MSG_CLAVE_RECHAZADA =
            "La clave de meseras guardada ya no sirve. Escribe la nueva en \"Configurar teléfono\"."
        private const val MSG_SESION_SIN_CLAVE =
            "Tu sesión ya no es válida. Configura la clave de este teléfono y escribe tu nombre."
    }

    override fun onCleared() {
        anunciador.apagar()
        super.onCleared()
    }
}
