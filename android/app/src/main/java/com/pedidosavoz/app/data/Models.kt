package com.pedidosavoz.app.data

data class RegistroRequest(val nombre: String, val clave: String? = null)

data class ClaveRequest(val clave: String)

data class TokenResponse(val token: String)

data class Mesera(val id: Int, val nombre: String, val usuario: String)

data class RegistroResponse(val token: String, val mesera: Mesera)

data class PedidoRequest(val texto_pedido: String)

data class PedidoResponse(
    val id: Int,
    val texto_pedido: String,
    val estado: String,
    val fecha: String,
    val hora_creacion: String,
    val turno: String,
    val numero_turno: Int,
    val mesera: Mesera,
    val apartado: Boolean = false,
    val numero_apartado: Int? = null,
    val hora_para: String? = null,
    val cliente_nombre: String? = null
)

data class AgotadoRequest(val nombre_plato: String)

data class AgotadoResponse(val id: Int, val nombre_plato: String, val fecha: String, val creado_en: String)

data class EstadoAgotadosResponse(val almuerzo_agotado: Boolean, val agotados: List<AgotadoResponse>)

data class ReabrirResponse(val reabiertos: Int)
