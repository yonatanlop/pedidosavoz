(function () {
  const grid = document.getElementById('grid');
  const emptyMsg = document.getElementById('empty');
  const statusEl = document.getElementById('conn-status');
  const fechaInput = document.getElementById('fecha');
  const btnHoy = document.getElementById('btn-hoy');

  function fechaHoy() {
    const hoy = new Date();
    const offset = hoy.getTimezoneOffset();
    const local = new Date(hoy.getTime() - offset * 60 * 1000);
    return local.toISOString().slice(0, 10);
  }

  function formatHora(horaStr) {
    return formatHora12(horaStr);
  }

  function escapeHtml(str) {
    const div = document.createElement('div');
    div.textContent = str;
    return div.innerHTML;
  }

  function tituloTurno(turno) {
    return turno === 'almuerzo' ? 'Almuerzo' : 'Desayuno';
  }

  function renderPedido(pedido) {
    const card = document.createElement('article');
    card.className = 'card card-historial';
    card.dataset.id = pedido.id;
    card.innerHTML = `
      <div class="card-header">
        <span class="numero">${pedido.apartado ? 'Apartado #' + pedido.numero_apartado : tituloTurno(pedido.turno) + ' #' + pedido.numero_turno}</span>
        <span class="hora">${formatHora(pedido.hora_creacion)} → ${formatHora(pedido.listo_en ? pedido.listo_en.slice(11) : '')}</span>
      </div>
      <div class="card-mesera">${escapeHtml(pedido.mesera.nombre)}</div>
      <p class="texto">${escapeHtml(pedido.texto_pedido)}</p>
    `;
    return card;
  }

  async function cargarHistorial() {
    grid.innerHTML = '';
    const fecha = fechaInput.value;
    try {
      const res = await PedidosAuth.fetch(`/api/pedidos?estado=listo&fecha=${fecha}`);
      if (!res.ok) throw new Error(`HTTP ${res.status}`);
      const lista = await res.json();
      lista
        .slice()
        .reverse()
        .forEach((pedido) => grid.appendChild(renderPedido(pedido)));
      emptyMsg.hidden = lista.length > 0;
    } catch (err) {
      console.error('Error cargando historial:', err);
      emptyMsg.hidden = false;
      emptyMsg.textContent = 'No se pudo cargar el historial';
    }
  }

  function setStatus(connected) {
    statusEl.textContent = connected ? 'En vivo' : 'Sin conexion';
    statusEl.className = connected ? 'status ok' : 'status error';
  }

  fechaInput.value = fechaHoy();
  fechaInput.addEventListener('change', cargarHistorial);
  btnHoy.addEventListener('click', () => {
    fechaInput.value = fechaHoy();
    cargarHistorial();
  });

  // Si el servidor exige la clave de cocina, la pide antes de cargar.
  PedidosAuth.iniciar().then(() => {
    const socket = io({ auth: (cb) => cb({ token: PedidosAuth.token() }) });
    socket.on('connect', () => setStatus(true));
    socket.on('disconnect', () => setStatus(false));
    socket.on('connect_error', () => setStatus(false));
    socket.on('pedido:listo', () => {
      if (fechaInput.value === fechaHoy()) cargarHistorial();
    });

    cargarHistorial();
  });
})();
