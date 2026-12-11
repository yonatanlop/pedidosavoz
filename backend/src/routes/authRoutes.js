const express = require('express');
const { register, login, autoregistro, accesoCocina, estadoClaves } = require('../controllers/authController');
const { requireAdminKey } = require('../middleware/authMiddleware');

const router = express.Router();

router.post('/register', requireAdminKey, register);
router.post('/login', login);

// Usado por la app Android: la mesera escribe su nombre y la clave de meseras.
router.post('/registro', autoregistro);

// Cocina (tablero web, historial y Modo cocina) cambia la clave de cocina por un token.
router.post('/cocina', accesoCocina);

// Publico: indica si el servidor ya exige las claves.
router.get('/estado', estadoClaves);

module.exports = router;
