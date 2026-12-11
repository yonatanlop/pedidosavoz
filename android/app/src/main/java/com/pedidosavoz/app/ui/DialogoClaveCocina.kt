package com.pedidosavoz.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

// El servidor exige la clave de cocina para ver pedidos y marcarlos listos.
@Composable
fun DialogoClaveCocina(
    error: String?,
    verificando: Boolean,
    onEnviar: (String) -> Unit,
    onSalir: () -> Unit
) {
    var clave by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = {},
        title = { Text("Clave de cocina") },
        text = {
            Column {
                Text("Escribe la clave para ver los pedidos y marcarlos listos.")
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = clave,
                    onValueChange = { clave = it },
                    label = { Text("Clave") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )
                if (error != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(error, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onEnviar(clave) }, enabled = !verificando && clave.isNotBlank()) {
                Text(if (verificando) "Comprobando..." else "Entrar")
            }
        },
        dismissButton = {
            TextButton(onClick = onSalir) { Text("Salir") }
        }
    )
}
