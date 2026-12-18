// Relevo HTTP sobre WebSocket para publicar la API local desde una red que
// bloquea el puerto 7844 de Cloudflare Tunnel (QUIC y HTTP/2 comparten puerto).
//
// El navegador/app llama a https://<script>.<subdominio>.workers.dev y el
// Durable Object reenvía la petición por WebSocket al agente que corre en el PC,
// que la ejecuta contra http://127.0.0.1:8000. La respuesta vuelve en streaming,
// así que funcionan las subidas por trozos y los Range/206 de los vídeos.

const HOP_BY_HOP = new Set([
  'host', 'connection', 'keep-alive', 'proxy-authenticate', 'proxy-authorization',
  'te', 'trailer', 'transfer-encoding', 'upgrade', 'content-length',
  'cf-connecting-ip', 'cf-ray', 'cf-visitor', 'cf-ipcountry', 'cf-worker',
  'x-forwarded-for', 'x-forwarded-proto', 'x-real-ip', 'x-coffi-ip', 'accept-encoding'
]);

// Los frames del WebSocket van limitados a 1 MiB; se envían trozos de 128 KiB.
const MAX_FRAME = 128 * 1024;
const HEAD_TIMEOUT_MS = 120000;
const TIPO_CUERPO_PETICION = 1;
const TIPO_CUERPO_RESPUESTA = 2;

function respuestaJson(datos, estado = 200) {
  return new Response(JSON.stringify(datos), {
    status: estado,
    headers: {
      'content-type': 'application/json; charset=utf-8',
      'cache-control': 'no-store',
      'access-control-allow-origin': '*'
    }
  });
}

export default {
  async fetch(request, env) {
    const id = env.RELAY.idFromName('coffi');
    return env.RELAY.get(id).fetch(request);
  }
};

export class Relay {
  constructor(state, env) {
    this.state = state;
    this.env = env;
    this.agent = null;
    this.pending = new Map();
    this.seq = 0;
  }

  async fetch(request) {
    const url = new URL(request.url);
    if (url.pathname === '/__agent') return this.upgrade(request, url);
    if (url.pathname === '/__status') {
      return respuestaJson({
        relay: 'ok',
        agente_conectado: Boolean(this.agent),
        peticiones_en_curso: this.pending.size
      });
    }
    return this.proxy(request, url);
  }

  // ---------------------------------------------------------------- agente

  upgrade(request, url) {
    if ((request.headers.get('Upgrade') || '').toLowerCase() !== 'websocket') {
      return new Response('Se esperaba una conexión WebSocket', { status: 426 });
    }
    const clave = url.searchParams.get('k') || '';
    if (!this.env.AGENT_KEY || clave !== this.env.AGENT_KEY) {
      return new Response('No autorizado', { status: 403 });
    }

    const [cliente, servidor] = Object.values(new WebSocketPair());
    servidor.accept();
    if (this.agent && this.agent !== servidor) {
      try { this.agent.close(1012, 'sustituido'); } catch (_) { /* ya cerrado */ }
    }
    this.agent = servidor;
    servidor.addEventListener('message', (evento) => this.recibirDelAgente(evento.data));

    const caida = () => {
      if (this.agent !== servidor) return;
      this.agent = null;
      for (const [id, pendiente] of this.pending) {
        if (!pendiente.cabecerasListas) pendiente.resolverCabeceras({ error: 'agente_desconectado' });
        try { pendiente.controlador.error(new Error('agente_desconectado')); } catch (_) { /* ya cerrado */ }
        this.pending.delete(id);
      }
    };
    servidor.addEventListener('close', caida);
    servidor.addEventListener('error', caida);

    return new Response(null, { status: 101, webSocket: cliente });
  }

  recibirDelAgente(datos) {
    if (typeof datos === 'string') {
      let mensaje;
      try { mensaje = JSON.parse(datos); } catch (_) { return; }
      this.procesarControl(mensaje);
      return;
    }

    const buffer = datos instanceof ArrayBuffer ? datos : datos.buffer;
    if (!buffer || buffer.byteLength < 5) return;
    const vista = new DataView(buffer);
    const tipo = vista.getUint8(0);
    const id = vista.getUint32(1);
    if (tipo !== TIPO_CUERPO_RESPUESTA) return;

    const pendiente = this.pending.get(id);
    if (!pendiente) return;
    const trozo = new Uint8Array(buffer, 5);
    try {
      pendiente.controlador.enqueue(trozo.slice(0));
    } catch (_) {
      this.pending.delete(id);
      return;
    }
    // Contrapresión: si el consumidor no ha leído, se pausa al agente.
    if (!pendiente.pausado && pendiente.controlador.desiredSize !== null &&
        pendiente.controlador.desiredSize <= 0) {
      pendiente.pausado = true;
      this.enviarAlAgente(JSON.stringify({ t: 'pause', id }));
    }
  }

  procesarControl(mensaje) {
    if (mensaje.t === 'ping') {
      this.enviarAlAgente(JSON.stringify({ t: 'pong' }));
      return;
    }

    const pendiente = this.pending.get(mensaje.id);
    if (!pendiente) return;

    if (mensaje.t === 'res') {
      if (pendiente.cabecerasListas) return;
      pendiente.cabecerasListas = true;
      clearTimeout(pendiente.temporizador);
      pendiente.resolverCabeceras({
        status: mensaje.status || 502,
        headers: Array.isArray(mensaje.headers) ? mensaje.headers : []
      });
      return;
    }

    if (mensaje.t === 'resend') {
      this.finalizar(pendiente, mensaje.id);
      return;
    }

    if (mensaje.t === 'error') {
      if (!pendiente.cabecerasListas) {
        pendiente.cabecerasListas = true;
        clearTimeout(pendiente.temporizador);
        pendiente.resolverCabeceras({ error: mensaje.message || 'error_del_agente' });
      }
      this.finalizar(pendiente, mensaje.id);
    }
  }

  finalizar(pendiente, id) {
    clearTimeout(pendiente.temporizador);
    try { pendiente.controlador.close(); } catch (_) { /* ya cerrado */ }
    this.pending.delete(id);
  }

  enviarAlAgente(datos) {
    if (!this.agent) return false;
    try { this.agent.send(datos); return true; } catch (_) { this.agent = null; return false; }
  }

  enviarBinario(tipo, id, bytes) {
    for (let posicion = 0; posicion < bytes.byteLength; posicion += MAX_FRAME) {
      const trozo = bytes.subarray(posicion, Math.min(posicion + MAX_FRAME, bytes.byteLength));
      const marco = new Uint8Array(5 + trozo.byteLength);
      marco[0] = tipo;
      new DataView(marco.buffer).setUint32(1, id);
      marco.set(trozo, 5);
      if (!this.enviarAlAgente(marco)) return false;
    }
    return true;
  }

  // ---------------------------------------------------------------- proxy

  async proxy(request, url) {
    if (!this.agent) {
      return respuestaJson({
        error: 'relay_agent_offline',
        detalle: 'El agente local no está conectado al relevo; la API no es alcanzable ahora mismo.'
      }, 503);
    }

    const id = ++this.seq;
    const cabeceras = [];
    for (const [nombre, valor] of request.headers) {
      if (!HOP_BY_HOP.has(nombre.toLowerCase())) cabeceras.push([nombre, valor]);
    }
    // Cloudflare fija esta IP; la API la usa para limitar a cada visitante por separado.
    const ip = request.headers.get('cf-connecting-ip');
    if (ip) cabeceras.push(['x-coffi-ip', ip]);

    let resolverCabeceras;
    const cabecerasListas = new Promise((resolver) => { resolverCabeceras = resolver; });

    const pendiente = {
      id,
      cabecerasListas: false,
      pausado: false,
      resolverCabeceras,
      controlador: null,
      temporizador: null
    };

    const flujo = new ReadableStream({
      start: (controlador) => { pendiente.controlador = controlador; },
      pull: () => {
        if (pendiente.pausado) {
          pendiente.pausado = false;
          this.enviarAlAgente(JSON.stringify({ t: 'resume', id }));
        }
      },
      cancel: () => {
        clearTimeout(pendiente.temporizador);
        this.pending.delete(id);
        this.enviarAlAgente(JSON.stringify({ t: 'abort', id }));
      }
    }, { highWaterMark: 4 });

    this.pending.set(id, pendiente);
    pendiente.temporizador = setTimeout(() => {
      if (pendiente.cabecerasListas) return;
      pendiente.cabecerasListas = true;
      resolverCabeceras({ error: 'sin_respuesta_del_agente' });
      this.finalizar(pendiente, id);
    }, HEAD_TIMEOUT_MS);

    const enviado = this.enviarAlAgente(JSON.stringify({
      t: 'req',
      id,
      method: request.method,
      path: url.pathname + url.search,
      headers: cabeceras
    }));
    if (!enviado) {
      this.finalizar(pendiente, id);
      return respuestaJson({ error: 'relay_agent_offline' }, 503);
    }

    if (request.body) {
      const lector = request.body.getReader();
      try {
        for (;;) {
          const { done, value } = await lector.read();
          if (done) break;
          if (value && value.byteLength) this.enviarBinario(TIPO_CUERPO_PETICION, id, value);
        }
      } catch (_) {
        try { await lector.cancel(); } catch (_) { /* ya cancelado */ }
      }
    }
    this.enviarAlAgente(JSON.stringify({ t: 'reqend', id }));

    const cabecera = await cabecerasListas;
    if (cabecera.error) {
      this.pending.delete(id);
      return respuestaJson({ error: 'relay_origin_error', detalle: cabecera.error }, 502);
    }

    const salida = new Headers();
    for (const [nombre, valor] of cabecera.headers) {
      const minusculas = nombre.toLowerCase();
      if (minusculas === 'content-encoding' || minusculas === 'transfer-encoding' ||
          minusculas === 'connection' || minusculas === 'keep-alive' ||
          minusculas === 'content-length') continue;
      salida.append(nombre, valor);
    }

    if (cabecera.status === 204 || cabecera.status === 304) {
      this.finalizar(pendiente, id);
      return new Response(null, { status: cabecera.status, headers: salida });
    }

    return new Response(flujo, { status: cabecera.status, headers: salida });
  }
}
