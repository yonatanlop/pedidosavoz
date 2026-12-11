const express = require('express');
const { marcarAgotado, listarAgotados, estadoAgotados, reabrirAgotado } = require('../controllers/agotadosController');
const { requireCocina } = require('../middleware/authMiddleware');

function agotadosRouter(io) {
  const router = express.Router();

  // Usado por el Modo cocina de la app Android (clave de cocina).
  router.post('/', requireCocina, marcarAgotado(io));

  // Publicos: los consulta la app de la mesera antes de enviar un pedido y la pagina de pedidos online.
  router.get('/', listarAgotados);

  // Lista del dia + bandera almuerzo_agotado (la app de la mesera la consulta cada pocos segundos).
  router.get('/estado', estadoAgotados);

  // Cocina corrige un agotado ("ya hay almuerzo"): clave de cocina.
  router.post('/reabrir', requireCocina, reabrirAgotado(io));

  return router;
}

module.exports = agotadosRouter;
