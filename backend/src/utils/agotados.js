const pool = require('../db/pool');

const STOPWORDS = new Set(['de', 'del', 'la', 'el', 'los', 'las', 'con', 'y', 'en', 'un', 'una']);
// Palabras que acompanan a "almuerzo" cuando cocina dice "se acabo el almuerzo",
// "ya no hay mas almuerzos", "se acabaron todos los almuerzos"...
const RELLENO_ALMUERZO = new Set(['mas', 'todo', 'todos', 'todas', 'completo', 'completos', 'hoy', 'ya', 'no', 'hay']);

class AlmuerzoAgotadoError extends Error {
  constructor() {
    super('Se acabo el almuerzo, ya no se pueden tomar mas pedidos');
    this.codigo = 'almuerzo_agotado';
  }
}

function normalizar(texto) {
  return String(texto || '')
    .normalize('NFD')
    .replace(/[̀-ͯ]/g, '')
    .toLowerCase()
    .replace(/[^a-z0-9\s]/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

function palabras(texto) {
  return normalizar(texto).split(' ').filter((p) => p.length > 1 && !STOPWORDS.has(p));
}

// true si el "plato" agotado es en realidad el almuerzo completo
// ("el almuerzo", "los almuerzos", "todos los almuerzos").
function esAlmuerzoCompleto(nombre) {
  const p = palabras(nombre).filter((w) => !RELLENO_ALMUERZO.has(w));
  return p.length > 0 && p.every((w) => w === 'almuerzo' || w === 'almuerzos');
}

// true si dos nombres son el mismo plato ("pollo frito" = "el pollo frito").
function mismoPlato(a, b) {
  const pa = [...new Set(palabras(a))].sort().join(' ');
  const pb = [...new Set(palabras(b))].sort().join(' ');
  return pa !== '' && pa === pb;
}

// Un item esta agotado si algun plato agotado hoy comparte >= 60% de las
// palabras de la lista mas corta ("cerdo" agota "Carne de cerdo"). El agotado
// "almuerzo" no cuenta aqui: bloquea todo y se maneja aparte.
function estaAgotado(nombreItem, nombresAgotados) {
  const a = palabras(nombreItem);
  if (!a.length) return false;
  return nombresAgotados.some((nombre) => {
    if (esAlmuerzoCompleto(nombre)) return false;
    const b = palabras(nombre);
    if (!b.length) return false;
    const comunes = a.filter((p) => b.includes(p)).length;
    return comunes / Math.min(a.length, b.length) >= 0.6;
  });
}

async function agotadosDeHoy(db = pool) {
  const r = await db.query('SELECT id, nombre_plato, fecha, creado_en FROM agotados WHERE fecha = CURRENT_DATE ORDER BY creado_en DESC');
  return r.rows;
}

// El almuerzo solo bloquea pedidos mientras el turno actual es "almuerzo"
// (misma regla de corte que usa insertarPedido).
async function almuerzoAgotadoAhora(db = pool, agotados = null) {
  const lista = agotados || await agotadosDeHoy(db);
  if (!lista.some((a) => esAlmuerzoCompleto(a.nombre_plato))) return false;
  const corte = process.env.TURNO_ALMUERZO_DESDE || '11:00';
  const r = await db.query('SELECT (CURRENT_TIME >= $1::time) AS almuerzo', [corte]);
  return r.rows[0].almuerzo;
}

module.exports = { AlmuerzoAgotadoError, normalizar, palabras, esAlmuerzoCompleto, mismoPlato, estaAgotado, agotadosDeHoy, almuerzoAgotadoAhora };
