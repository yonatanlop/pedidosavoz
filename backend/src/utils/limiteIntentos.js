// Limite de intentos fallidos de clave por IP, en memoria (se reinicia con el
// backend). Frena la adivinanza de las claves de meseras y de cocina.
const VENTANA_MS = 15 * 60 * 1000;
const MAX_FALLOS = 10;

const fallos = new Map(); // ip -> { n, desde }

function vigente(ip) {
  const f = fallos.get(ip);
  if (f && Date.now() - f.desde > VENTANA_MS) {
    fallos.delete(ip);
    return null;
  }
  return f || null;
}

function bloqueado(ip) {
  const f = vigente(ip);
  return !!f && f.n >= MAX_FALLOS;
}

function registrarFallo(ip) {
  const f = vigente(ip);
  if (f) f.n += 1;
  else fallos.set(ip, { n: 1, desde: Date.now() });
}

function limpiar(ip) {
  fallos.delete(ip);
}

module.exports = { bloqueado, registrarFallo, limpiar, MAX_FALLOS, VENTANA_MS };
