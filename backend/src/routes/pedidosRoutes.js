const express = require('express');
const { crearPedido, listarPedidos, marcarListo } = require('../controllers/pedidosController');
const { requireMesera, requireCocina } = require('../middleware/authMiddleware');

function pedidosRouter(io) {
  const router = express.Router();

  // Creado desde la app Android (requiere sesion de mesera)
  router.post('/', requireMesera, crearPedido(io));

  // Tablero web, historial y Modo cocina (requieren la clave de cocina cuando se exigen las claves)
  router.get('/', requireCocina, listarPedidos);
  router.patch('/:id/listo', requireCocina, marcarListo(io));

  return router;
}

module.exports = pedidosRouter;
