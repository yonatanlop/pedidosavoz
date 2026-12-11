const bcrypt = require('bcryptjs');
const crypto = require('crypto');
const pool = require('../db/pool');
const { exigirClaves, claveDe, claveCorrecta, firmarToken, firmarTokenSinClave } = require('../middleware/authMiddleware');
const limite = require('../utils/limiteIntentos');

const SALT_ROUNDS = 10;

// Token largo porque el autoregistro no tiene password: la mesera "inicia
// sesion" una sola vez al instalar la app y el token queda guardado en el
// dispositivo hasta que alguien presione "Salir".
function datosToken(mesera) {
  return { id: mesera.id, nombre: mesera.nombre, usuario: mesera.usuario };
}

function respuestaBloqueado(res) {
  return res.status(429).json({ error: 'Demasiados intentos con clave incorrecta, espera unos minutos', codigo: 'demasiados_intentos' });
}

function slugify(nombre) {
  const base = nombre
    .toLowerCase()
    .normalize('NFD')
    .replace(/[̀-ͯ]/g, '')
    .replace(/[^a-z0-9]+/g, '');
  return base.slice(0, 20) || 'mesera';
}

async function register(req, res) {
  const { nombre, usuario, password } = req.body;

  if (!nombre || !usuario || !password) {
    return res.status(400).json({ error: 'nombre, usuario y password son requeridos' });
  }

  try {
    const passwordHash = await bcrypt.hash(password, SALT_ROUNDS);
    const result = await pool.query(
      `INSERT INTO meseras (nombre, usuario, password_hash)
       VALUES ($1, $2, $3)
       RETURNING id, nombre, usuario, creado_en`,
      [nombre, usuario, passwordHash]
    );
    res.status(201).json(result.rows[0]);
  } catch (err) {
    if (err.code === '23505') {
      return res.status(409).json({ error: 'El usuario ya existe' });
    }
    console.error(err);
    res.status(500).json({ error: 'Error creando la mesera' });
  }
}

async function login(req, res) {
  const { usuario, password } = req.body;

  if (!usuario || !password) {
    return res.status(400).json({ error: 'usuario y password son requeridos' });
  }

  try {
    const result = await pool.query('SELECT * FROM meseras WHERE usuario = $1', [usuario]);
    const mesera = result.rows[0];

    if (!mesera) {
      return res.status(401).json({ error: 'Credenciales invalidas' });
    }

    const validPassword = await bcrypt.compare(password, mesera.password_hash);
    if (!validPassword) {
      return res.status(401).json({ error: 'Credenciales invalidas' });
    }

    const token = firmarToken('mesera', datosToken(mesera));

    res.json({
      token,
      mesera: { id: mesera.id, nombre: mesera.nombre, usuario: mesera.usuario },
    });
  } catch (err) {
    console.error(err);
    res.status(500).json({ error: 'Error iniciando sesion' });
  }
}

async function autoregistro(req, res) {
  const { nombre } = req.body;

  if (!nombre || !nombre.trim()) {
    return res.status(400).json({ error: 'nombre es requerido' });
  }

  // Clave de meseras: si viene, debe ser correcta. Si no viene, solo se acepta en
  // modo transicion (EXIGIR_CLAVES=false) y el token que se entrega no sirve
  // cuando se exijan las claves.
  const claveIngresada = String(req.body.clave == null ? '' : req.body.clave).trim();
  const conClave = claveIngresada !== '';
  if (conClave || exigirClaves()) {
    if (limite.bloqueado(req.ip)) return respuestaBloqueado(res);
    if (!conClave) {
      return res.status(403).json({ error: 'Falta la clave de meseras', codigo: 'clave_requerida' });
    }
    if (!claveCorrecta('mesera', claveIngresada)) {
      limite.registrarFallo(req.ip);
      return res.status(403).json({ error: 'Clave de meseras incorrecta', codigo: 'clave_incorrecta' });
    }
    limite.limpiar(req.ip);
  }

  const nombreLimpio = nombre.trim();
  const base = slugify(nombreLimpio);
  const passwordAleatoria = crypto.randomBytes(16).toString('hex');
  const passwordHash = await bcrypt.hash(passwordAleatoria, SALT_ROUNDS);

  for (let intento = 0; intento < 5; intento++) {
    const usuario = intento === 0 ? base : `${base}${Math.floor(1000 + Math.random() * 9000)}`;
    try {
      const result = await pool.query(
        `INSERT INTO meseras (nombre, usuario, password_hash)
         VALUES ($1, $2, $3)
         RETURNING id, nombre, usuario`,
        [nombreLimpio, usuario, passwordHash]
      );
      const mesera = result.rows[0];
      const token = conClave ? firmarToken('mesera', datosToken(mesera)) : firmarTokenSinClave(datosToken(mesera));
      return res.status(201).json({ token, mesera });
    } catch (err) {
      if (err.code === '23505') continue; // usuario duplicado, reintentar con sufijo
      console.error(err);
      return res.status(500).json({ error: 'Error registrando la mesera' });
    }
  }

  res.status(500).json({ error: 'No se pudo generar un usuario unico, intenta de nuevo' });
}

// Acceso del personal de cocina (tablero web, historial y Modo cocina de la app):
// cambia la clave de cocina por un token.
async function accesoCocina(req, res) {
  if (!claveDe('cocina')) {
    return res.status(503).json({ error: 'La clave de cocina no esta configurada en el servidor' });
  }
  if (limite.bloqueado(req.ip)) return respuestaBloqueado(res);

  if (!claveCorrecta('cocina', req.body.clave)) {
    limite.registrarFallo(req.ip);
    return res.status(403).json({ error: 'Clave de cocina incorrecta', codigo: 'clave_incorrecta' });
  }
  limite.limpiar(req.ip);
  res.json({ token: firmarToken('cocina', {}) });
}

// Publico: le dice a los clientes si el servidor ya exige las claves.
function estadoClaves(req, res) {
  res.json({ exigir_claves: exigirClaves() });
}

module.exports = { register, login, autoregistro, accesoCocina, estadoClaves };
