package com.pedidosavoz.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import com.pedidosavoz.app.ui.CocinaScreen
import com.pedidosavoz.app.ui.DialogoActualizacion
import com.pedidosavoz.app.ui.PedidoScreen
import com.pedidosavoz.app.ui.RegistroScreen
import com.pedidosavoz.app.ui.theme.PedidosVozTheme
import com.pedidosavoz.app.voice.VoiceRecognizer
import com.pedidosavoz.app.voice.VoiceState

class MainActivity : ComponentActivity() {

    private val viewModel: PedidoViewModel by viewModels()
    private val cocinaViewModel: CocinaViewModel by viewModels()
    private val actualizacionViewModel: ActualizacionViewModel by viewModels()
    private var voiceRecognizer: VoiceRecognizer? = null
    private var onMicPermissionGranted: (() -> Unit)? = null

    private val requestMicPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) onMicPermissionGranted?.invoke() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            PedidosVozTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    when {
                        cocinaViewModel.activa -> CocinaScreen(
                            pendientes = cocinaViewModel.pendientes,
                            apartados = cocinaViewModel.apartados,
                            voiceState = cocinaViewModel.voiceState,
                            mensaje = cocinaViewModel.mensaje,
                            onMarcarListo = { cocinaViewModel.marcarListo(it) },
                            onSalir = { salirDeModoCocina() }
                        )

                        viewModel.loggedIn -> PedidoScreen(
                            meseraNombre = viewModel.meseraNombre,
                            voiceState = viewModel.voiceState,
                            textoPedido = viewModel.textoPedido,
                            onTextoPedidoChange = { viewModel.textoPedido = it },
                            enviando = viewModel.enviando,
                            mensaje = viewModel.mensaje,
                            advertenciaAgotado = viewModel.advertenciaAgotado,
                            almuerzoAgotado = viewModel.almuerzoAgotado,
                            agotadosHoy = viewModel.agotadosHoy,
                            onDictar = { solicitarPermisoYDictar() },
                            onEnviar = { viewModel.enviarPedido() },
                            onDescartar = { viewModel.descartarPedido() },
                            onCerrarSesion = {
                                voiceRecognizer?.detener()
                                viewModel.cerrarSesion()
                            },
                            onDescartarAdvertenciaAgotado = { viewModel.descartarAdvertenciaAgotado() }
                        )

                        else -> RegistroScreen(
                            serverUrl = viewModel.serverUrl,
                            onServerUrlChange = { viewModel.actualizarServerUrl(it) },
                            loading = viewModel.registroLoading,
                            errorMessage = viewModel.registroError,
                            onRegistrar = { nombre -> viewModel.registrarse(nombre) },
                            onModoCocina = { entrarModoCocina() }
                        )
                    }

                    // Encima de cualquier pantalla (mesera, cocina o registro).
                    actualizacionViewModel.disponible?.let { version ->
                        DialogoActualizacion(
                            versionName = version.versionName,
                            descargando = actualizacionViewModel.descargando,
                            aviso = actualizacionViewModel.aviso,
                            onInstalar = { actualizacionViewModel.instalar { startActivity(it) } },
                            onDespues = { actualizacionViewModel.posponer() }
                        )
                    }
                }
            }
        }
    }

    // Al abrir la app (o al volver a ella) pregunta si hay una version nueva.
    override fun onStart() {
        super.onStart()
        actualizacionViewModel.buscar()
    }

    private fun conPermisoDeMicrofono(accion: () -> Unit) {
        val tienePermiso = ContextCompat.checkSelfPermission(
            this, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (tienePermiso) {
            accion()
        } else {
            onMicPermissionGranted = accion
            requestMicPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun solicitarPermisoYDictar() = conPermisoDeMicrofono { iniciarDictado() }

    private fun iniciarDictado() {
        voiceRecognizer?.detener()
        voiceRecognizer = VoiceRecognizer(this) { state ->
            viewModel.voiceState = state
            if (state is VoiceState.Result) {
                viewModel.textoPedido = state.texto
            }
        }
        voiceRecognizer?.start()
    }

    private fun entrarModoCocina() = conPermisoDeMicrofono {
        cocinaViewModel.activar()
        voiceRecognizer?.detener()
        voiceRecognizer = VoiceRecognizer(this, continuo = true) { state ->
            cocinaViewModel.voiceState = state
            if (state is VoiceState.Result) {
                cocinaViewModel.procesarFrase(state.texto)
            }
        }
        voiceRecognizer?.start()
    }

    private fun salirDeModoCocina() {
        voiceRecognizer?.detener()
        voiceRecognizer = null
        cocinaViewModel.desactivar()
    }

    override fun onDestroy() {
        voiceRecognizer?.detener()
        super.onDestroy()
    }
}
