package com.pedidosavoz.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

// Pantalla para preparar el telefono: las claves se escriben UNA vez aqui y la app las guarda
// cifradas. Despues las meseras solo escriben su nombre.
@Composable
fun ConfigScreen(
    hayClaveMeseras: Boolean,
    hayClaveCocina: Boolean,
    onGuardar: (meseras: String, cocina: String) -> Unit,
    onBorrar: () -> Unit,
    onVolver: () -> Unit
) {
    var meseras by remember { mutableStateOf("") }
    var cocina by remember { mutableStateOf("") }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.verticalScroll(rememberScrollState())
        ) {
            Text("Configurar teléfono", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(12.dp))
            Text(
                "Escribe las claves una sola vez. Quedan guardadas en este teléfono y las meseras solo tendrán que escribir su nombre.",
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(24.dp))

            OutlinedTextField(
                value = meseras,
                onValueChange = { meseras = it },
                label = { Text("Clave de meseras") },
                supportingText = { Text(if (hayClaveMeseras) "Ya hay una guardada. Déjalo vacío para conservarla." else "Aún no hay una guardada.") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = cocina,
                onValueChange = { cocina = it },
                label = { Text("Clave de cocina (solo si usa Modo cocina)") },
                supportingText = { Text(if (hayClaveCocina) "Ya hay una guardada. Déjalo vacío para conservarla." else "Aún no hay una guardada.") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(20.dp))

            Button(
                onClick = { onGuardar(meseras, cocina) },
                enabled = meseras.isNotBlank() || cocina.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Guardar")
            }

            if (hayClaveMeseras || hayClaveCocina) {
                Spacer(Modifier.height(12.dp))
                TextButton(onClick = onBorrar) { Text("Borrar las claves guardadas") }
            }
            TextButton(onClick = onVolver) { Text("Volver") }
        }
    }
}
