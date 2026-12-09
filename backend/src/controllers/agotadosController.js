const pool = require('../db/pool');
const { esAlmuerzoCompleto, mismoPlato, estaAgotado, agotadosDeHoy, almuerzoAgotadoAhora } = require('../utils/agotados');

function serializeAgotado(row) {
  return {
    id: row.id,
    nombre_plato: row.nombre_plato,
    fecha: row.fecha,
    creado_en: row.creado_en,
  };
}

function marcarAgotado(io) {
  return async function (req, res) {
    const { nombre_plato } = req.body;

    if (!nombre_plato || !nombre_plato.trim()) {
      return res.status(400).json({ error: 'nombre_plato es requerido' });
    }

    try {
      // "se acabo el almuerzo" (en cualquier forma) se guarda siempre como "almuerzo"
      // y no se duplica si cocina lo repite.
      const almuerzo = esAlmuerzoCompleto(nombre_plato);
      // Si cocina lo repite ("ya no hay pollo frito" varias veces) no se duplica: queda el primero.
      const ya = (await agotadosDeHoy()).find((a) =>
        almuerzo ? esAlmuerzoCompleto(a.nombre_plato) : mismoPlato(a.nombre_plato, nombre_plato));
      if (ya) return res.status(200).json(serializeAgotado(ya));
      const result = await pool.query(
        `INSERT INTO agotados (nombre_plato)
         VALUES ($1)
         RETURNING id, nombre_plato, fecha, creado_en`,
        [almuerzo ? 'almuerzo' : nombre_plato.trim()]
      );

      const agotado = serializeAgotado(result.rows[0]);
      io.emit('agotado:nuevo', agotado);
      res.status(201).json(agotado);
    } catch (err) {
      console.error(err);
      res.status(500).json({ error: 'Error registrando el plato agotado' });
    }
  };
}

async function listarAgotados(req, res) {
  // Sin "fecha" se usa CURRENT_DATE de la sesion de Postgres (zona horaria
  // local del restaurante, ver pool.js) en vez de la fecha de Node, para no
  // desfasarse de dia cerca de la medianoche.
  const { fecha } = req.query;

  try {
    const result = await pool.query(
      fecha
        ? `SELECT id, nombre_plato, fecha, creado_en FROM agotados WHERE fecha = $1 ORDER BY creado_en DESC`
        : `SELECT id, nombre_plato, fecha, creado_en FROM agotados WHERE fecha = CURRENT_DATE ORDER BY creado_en DESC`,
      fecha ? [fecha] : []
    );
    res.json(result.rows.map(serializeAgotado));
  } catch (err) {
    console.error(err);
    res.status(500).json({ error: 'Error listando platos agotados' });
  }
}

// Estado para las apps de las meseras: lista del dia + si el almuerzo esta
// agotado ahora (bloquea los pedidos nuevos).
async function estadoAgotados(req, res) {
  try {
    const lista = await agotadosDeHoy();
    res.json({
      almuerzo_agotado: await almuerzoAgotadoAhora(pool, lista),
      agotados: lista.map(serializeAgotado),
    });
  } catch (err) {
    console.error(err);
    res.status(500).json({ error: 'Error consultando los agotados' });
  }
}

// Cocina corrige: "ya hay almuerzo" / "volvio el cerdo". Quita los agotados de hoy que coincidan.
function reabrirAgotado(io) {
  return async function (req, res) {
    const { nombre_plato } = req.body;
    if (!nombre_plato || !nombre_plato.trim()) {
      return res.status(400).json({ error: 'nombre_plato es requerido' });
    }
    try {
      const hoy = await agotadosDeHoy();
      const almuerzo = esAlmuerzoCompleto(nombre_plato);
      const ids = hoy
        .filter((a) => (almuerzo ? esAlmuerzoCompleto(a.nombre_plato) : estaAgotado(nombre_plato, [a.nombre_plato]) || estaAgotado(a.nombre_plato, [nombre_plato])))
        .map((a) => a.id);
      if (!ids.length) return res.status(404).json({ error: 'Ese plato no estaba agotado hoy' });
      await pool.query('DELETE FROM agotados WHERE id = ANY($1::int[])', [ids]);
      io.emit('agotado:reabierto', { nombre_plato: almuerzo ? 'almuerzo' : nombre_plato.trim() });
      res.json({ reabiertos: ids.length });
    } catch (err) {
      console.error(err);
      res.status(500).json({ error: 'Error reabriendo el plato' });
    }
  };
}

module.exports = { marcarAgotado, listarAgotados, estadoAgotados, reabrirAgotado };
