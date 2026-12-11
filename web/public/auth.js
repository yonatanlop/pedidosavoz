// Acceso del personal de cocina (tablero y historial). Pide la clave de cocina,
// la cambia por un token en /api/auth/cocina y lo guarda en este navegador.
// Si el servidor aun no exige las claves (modo transicion), no pregunta nada.
window.PedidosAuth = (function () {
  const LLAVE = 'pedidosavoz.tokenCocina';

  function token() {
    try { return localStorage.getItem(LLAVE) || ''; } catch (e) { return ''; }
  }

  function guardar(valor) {
    try {
      if (valor) localStorage.setItem(LLAVE, valor);
      else localStorage.removeItem(LLAVE);
    } catch (e) { /* sin almacenamiento: pedira la clave en cada visita */ }
  }

  async function exigeClaves() {
    try {
      const res = await fetch('/api/auth/estado');
      return (await res.json()).exigir_claves === true;
    } catch (e) {
      return false;
    }
  }

  function el(tag, clase, texto) {
    const e = document.createElement(tag);
    if (clase) e.className = clase;
    if (texto !== undefined) e.textContent = texto;
    return e;
  }

  // Muestra el formulario de la clave; resuelve con el token cuando es correcta.
  function mostrarLogin(aviso) {
    return new Promise((resolve) => {
      const fondo = el('div', 'login-clave');
      const caja = el('form', 'login-clave-caja');
      const titulo = el('h2', '', 'Clave de cocina');
      const ayuda = el('p', 'login-clave-ayuda', aviso || 'Escribe la clave para ver los pedidos.');
      const campo = el('input');
      campo.type = 'password';
      campo.autocomplete = 'current-password';
      campo.placeholder = 'Clave';
      campo.setAttribute('autocapitalize', 'none');
      const error = el('p', 'login-clave-error');
      error.hidden = true;
      const boton = el('button', 'btn-listo', 'Entrar');
      boton.type = 'submit';
      caja.append(titulo, ayuda, campo, error, boton);
      fondo.appendChild(caja);
      document.body.appendChild(fondo);
      campo.focus();

      caja.addEventListener('submit', async (ev) => {
        ev.preventDefault();
        if (!campo.value.trim()) return;
        boton.disabled = true;
        error.hidden = true;
        try {
          const res = await fetch('/api/auth/cocina', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ clave: campo.value }),
          });
          const datos = await res.json().catch(() => ({}));
          if (res.ok && datos.token) {
            guardar(datos.token);
            fondo.remove();
            resolve(datos.token);
            return;
          }
          error.textContent = res.status === 429
            ? 'Demasiados intentos. Espera unos minutos.'
            : res.status === 403 ? 'Clave incorrecta.' : 'No se pudo comprobar la clave.';
        } catch (e) {
          error.textContent = 'No se pudo conectar con el servidor.';
        }
        error.hidden = false;
        boton.disabled = false;
        campo.select();
      });
    });
  }

  // Llamar antes de arrancar la pagina: resuelve cuando se puede continuar.
  async function iniciar() {
    if (token()) return token();
    if (!(await exigeClaves())) return '';
    return mostrarLogin();
  }

  // fetch con el token. Si el servidor responde 401 (clave cambiada o token
  // vencido) borra el token, pide la clave de nuevo y recarga la pagina.
  async function fetchAuth(url, opciones) {
    const cabeceras = Object.assign({}, (opciones && opciones.headers) || {});
    const t = token();
    if (t) cabeceras.Authorization = 'Bearer ' + t;
    const res = await fetch(url, Object.assign({}, opciones, { headers: cabeceras }));
    if (res.status === 401) {
      guardar('');
      await mostrarLogin('La clave ya no es válida. Escríbela de nuevo.');
      location.reload();
      return new Promise(() => {}); // la pagina se esta recargando
    }
    return res;
  }

  return { iniciar, token, fetch: fetchAuth };
})();
