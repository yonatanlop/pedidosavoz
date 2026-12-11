package com.pedidosavoz.app.data

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

interface ApiService {
    @POST("api/auth/registro")
    suspend fun registrar(@Body request: RegistroRequest): Response<RegistroResponse>

    // Cocina cambia la clave de cocina por un token.
    @POST("api/auth/cocina")
    suspend fun accesoCocina(@Body request: ClaveRequest): Response<TokenResponse>

    @POST("api/pedidos")
    suspend fun crearPedido(
        @Header("Authorization") authorization: String,
        @Body request: PedidoRequest
    ): Response<PedidoResponse>

    @GET("api/pedidos")
    suspend fun listarPedidos(
        @Header("Authorization") authorization: String?,
        @Query("estado") estado: String,
        @Query("apartado") apartado: Boolean? = null
    ): Response<List<PedidoResponse>>

    @PATCH("api/pedidos/{id}/listo")
    suspend fun marcarListo(
        @Header("Authorization") authorization: String?,
        @Path("id") id: Int
    ): Response<PedidoResponse>

    @POST("api/agotados")
    suspend fun marcarAgotado(
        @Header("Authorization") authorization: String?,
        @Body request: AgotadoRequest
    ): Response<AgotadoResponse>

    @GET("api/agotados")
    suspend fun listarAgotados(): Response<List<AgotadoResponse>>

    @GET("api/agotados/estado")
    suspend fun estadoAgotados(): Response<EstadoAgotadosResponse>

    @POST("api/agotados/reabrir")
    suspend fun reabrirAgotado(
        @Header("Authorization") authorization: String?,
        @Body request: AgotadoRequest
    ): Response<ReabrirResponse>
}
