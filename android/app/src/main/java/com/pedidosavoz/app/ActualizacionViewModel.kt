package com.pedidosavoz.app

import android.app.Application
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pedidosavoz.app.data.Actualizador
import com.pedidosavoz.app.data.VersionDisponible
import kotlinx.coroutines.launch

class ActualizacionViewModel(application: Application) : AndroidViewModel(application) {

    // null = no hay nada que ofrecer.
    var disponible by mutableStateOf<VersionDisponible?>(null)
        private set
    var descargando by mutableStateOf(false)
        private set
    var aviso by mutableStateOf<String?>(null)
        private set

    private var consultando = false

    fun buscar() {
        if (consultando || disponible != null) return
        consultando = true
        viewModelScope.launch {
            // Silencioso: sin conexion o sin version publicada, la app sigue igual.
            runCatching { Actualizador.consultar() }
                .getOrNull()
                ?.takeIf { it.versionCode > BuildConfig.VERSION_CODE }
                ?.let { disponible = it }
            consultando = false
        }
    }

    // "abrir" lanza la pantalla de Android que corresponda (permiso o instalador).
    fun instalar(abrir: (Intent) -> Unit) {
        val version = disponible ?: return
        val context = getApplication<Application>()

        if (!Actualizador.puedeInstalar(context)) {
            aviso = "Activa el permiso para instalar, regresa y toca Instalar otra vez."
            abrir(Actualizador.intentPermiso(context))
            return
        }

        descargando = true
        aviso = null
        viewModelScope.launch {
            try {
                val apk = Actualizador.descargar(context, version)
                abrir(Actualizador.intentInstalar(context, apk))
            } catch (e: Exception) {
                aviso = "No se pudo actualizar: ${e.message ?: e::class.simpleName}"
            } finally {
                descargando = false
            }
        }
    }

    fun posponer() {
        disponible = null
        aviso = null
    }
}
