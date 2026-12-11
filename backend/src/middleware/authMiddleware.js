const jwt = require('jsonwebtoken');
const crypto = require('crypto');

// Dos claves distintas, definidas en backend/.env:
//   CLAVE_MESERAS -> para registrar una mesera (app Android)
//   CLAVE_COCINA  -> para ver y despachar pedidos (tablero, historial, Modo cocina)
// EXIGIR_CLAVES=false es el modo de transicion: acepta las claves pero no las
// exige, para que las apps viejas sigan funcionando hasta actualizarlas.
const EXPIRA = '180d';

function exigirClaves() {
  return process.env.EXIGIR_CLAVES === 'true';
}

function normalizar(clave) {
  return String(clave == null ? '' : clave).trim().toLowerCase();
}

function claveDe(rol) {
  return normalizar(rol === 'cocina' ? process.env.CLAVE_COCINA : process.env.CLAVE_MESERAS);
}

// Comparacion en tiempo constante (compara los hashes, que tienen largo fijo).
function claveCorrecta(rol, ingresada) {
  const esperada = claveDe(rol);
  if (!esperada) return false;
  const a = crypto.createHash('sha256').update(normalizar(ingresada)).digest();
  const b = crypto.createHash('sha256').update(esperada).digest();
  return crypto.timingSafeEqual(a, b);
}

// Huella de la clave vigente: se guarda en el token. Si cambias la clave en
// .env, todos los tokens emitidos con la clave anterior dejan de servir.
function huella(rol) {
  return crypto
    .createHash('sha256')
    .update(`${rol}:${claveDe(rol)}:${process.env.JWT_SECRET}`)
    .digest('hex')
    .slice(0, 16);
}

function firmarToken(rol, datos) {
  return jwt.sign({ ...datos, rol, ck: huella(rol) }, process.env.JWT_SECRET, { expiresIn: EXPIRA });
}

// Token sin rol ni clave: el que se entrega en modo transicion a las apps viejas
// que se registran sin clave. Deja de valer cuando se exigen las claves.
function firmarTokenSinClave(datos) {
  return jwt.sign(datos, process.env.JWT_SECRET, { expiresIn: EXPIRA });
}

// Devuelve el contenido del token o null. Un token anterior a las claves
// (sin "rol") se trata como mesera "legacy".
function verificarToken(token) {
  if (!token) return null;
  let payload;
  try {
    payload = jwt.verify(token, process.env.JWT_SECRET);
  } catch (err) {
    return null;
  }
  if (!payload.rol) return { ...payload, rol: 'mesera', legacy: true };
  if (payload.ck !== huella(payload.rol)) return null;
  return payload;
}

function tokenDe(req) {
  const [scheme, token] = (req.headers.authorization || '').split(' ');
  return scheme === 'Bearer' ? token : null;
}

// Mesera con sesion (crear pedidos). Un token legacy solo sirve en transicion.
function requireMesera(req, res, next) {
  const token = tokenDe(req);
  if (!token) return res.status(401).json({ error: 'Token no provisto', codigo: 'sesion_invalida' });

  const payload = verificarToken(token);
  const valido = payload && payload.rol === 'mesera' && (!payload.legacy || !exigirClaves());
  if (!valido) {
    return res.status(401).json({ error: 'Token invalido o expirado', codigo: 'sesion_invalida' });
  }

  req.mesera = { id: payload.id, nombre: payload.nombre, usuario: payload.usuario };
  next();
}

// Personal de cocina (tablero, historial, Modo cocina). En transicion no exige nada.
function requireCocina(req, res, next) {
  if (!exigirClaves()) return next();

  const payload = verificarToken(tokenDe(req));
  if (!payload || payload.rol !== 'cocina') {
    return res.status(401).json({ error: 'Se requiere la clave de cocina', codigo: 'clave_cocina' });
  }
  next();
}

function requireAdminKey(req, res, next) {
  const key = req.headers['x-admin-key'];
  if (!key || key !== process.env.ADMIN_KEY) {
    return res.status(403).json({ error: 'Clave de administrador invalida' });
  }
  next();
}

module.exports = {
  exigirClaves,
  claveCorrecta,
  claveDe,
  firmarToken,
  firmarTokenSinClave,
  verificarToken,
  requireMesera,
  requireCocina,
  requireAdminKey,
};
