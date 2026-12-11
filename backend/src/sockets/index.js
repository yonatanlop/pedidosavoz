const { exigirClaves, verificarToken } = require('../middleware/authMiddleware');

// Los eventos con datos de pedidos (pedido:nuevo, pedido:listo) se emiten solo a
// la sala "personal". Se entra con el token de cocina en el handshake
// (io({ auth: { token } })); en modo transicion (EXIGIR_CLAVES=false) entran todos.
// Los eventos publicos (agotado:*, menu:actualizado) llegan a cualquier conexion.
function registrarSockets(io) {
  io.on('connection', (socket) => {
    const payload = verificarToken(socket.handshake.auth && socket.handshake.auth.token);
    const personal = !exigirClaves() || (payload && payload.rol === 'cocina');
    if (personal) socket.join('personal');

    console.log(`Cliente conectado: ${socket.id}${personal ? ' (personal)' : ''}`);

    socket.on('disconnect', () => {
      console.log(`Cliente desconectado: ${socket.id}`);
    });
  });
}

module.exports = registrarSockets;
