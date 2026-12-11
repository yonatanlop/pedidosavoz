package com.pedidosavoz.app.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable

@Composable
fun DialogoActualizacion(
    versionName: String,
    descargando: Boolean,
    aviso: String?,
    onInstalar: () -> Unit,
    onDespues: () -> Unit
) {
    AlertDialog(
        // No se cierra tocando fuera: hay que elegir.
        onDismissRequest = {},
        title = { Text("Hay una versión nueva") },
        text = {
            Text(
                when {
                    descargando -> "Descargando la versión $versionName..."
                    aviso != null -> aviso
                    else -> "Está disponible la versión $versionName. Toca Instalar para actualizar."
                }
            )
        },
        confirmButton = {
            TextButton(onClick = onInstalar, enabled = !descargando) { Text("Instalar") }
        },
        dismissButton = {
            TextButton(onClick = onDespues, enabled = !descargando) { Text("Más tarde") }
        }
    )
}
