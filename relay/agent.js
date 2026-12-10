// Agente local del relevo: abre un WebSocket saliente (puerto 443, que esta red
// sí permite) hacia el Worker de Cloudflare y ejecuta contra la API local cada
// petición que llega por el túnel. Pensado para correr con Bun:
//
//   bun relay/agent.js
//
// Variables: RELAY_PUBLIC (https://...workers.dev) y RELAY_KEY, o bien los
// archivos data/relay-public.txt y data/relay-key.txt.

import { readFileSync, existsSync } from 'node:fs';
import { join } from 'node:path';

const raiz = join(import.meta.dir, '..');
const local = process.env.RELAY_LOCAL || 'http://127.0.0.1:8000';

function leerArchivo(nombre) {
  const ruta = join(raiz, 'data', nombre);
  return existsSync(ruta) ? readFileSync(ruta, 'utf8').trim() : '';
}

const publico = (process.env.RELAY_PUBLIC || leerArchivo('relay-public.txt')).replace(/\/+$/, '');
const clave = process.env.RELAY_KEY || leerArchivo('relay-key.txt');

if (!publico || !clave) {
  console.error('Falta RELAY_PUBLIC o RELAY_KEY (o data/relay-public.txt y data/relay-key.txt).');
  process.exit(1);
}

const urlAgente = `${publico.replace(/^https:/, 'wss:')}/__agent?k=${encodeURIComponent(clave)}`;
const pendientes = new Map();
let socket = null;
let latido = null;
let reconexion = null;

function log(...partes) {
  console.log(new Date().toISOString(), ...partes);
}

function marco(tipo, id, bytes) {
  const salida = new Uint8Array(5 + bytes.byteLength);
  salida[0] = tipo;
  new DataView(salida.buffer).setUint32(1, id);
  salida.set(bytes, 5);
  return salida;
}

function enviar(datos) {
  if (!socket || socket.readyState !== WebSocket.OPEN) return false;
  try { socket.send(datos); return true; } catch (error) { log('envío fallido:', error.message); return false; }
}

function enviarJson(datos) {
  return enviar(JSON.stringify(datos));
}

// ------------------------------------------------------------------ petición

function nuevaPeticion(mensaje) {
  const cabeceras = new Headers();
  for (const [nombre, valor] of mensaje.headers || []) {
    try { cabeceras.append(nombre, valor); } catch (_) { /* cabecera no válida */ }
  }
  // El Worker quita `Host` y aquí se pide a 127.0.0.1. La API necesita el host público
  // para devolver retrato_url y video_url que un móvil pueda abrir.
  try {
    const destino = new URL(publico);
    cabeceras.set('x-forwarded-host', destino.host);
    cabeceras.set('x-forwarded-proto', destino.protocol.replace(':', ''));
  } catch (_) { /* RELAY_PUBLIC no es una URL: la API usará su propio host */ }
  const estado = {
    id: mensaje.id,
    method: mensaje.method,
    path: mensaje.path,
    cabeceras,
    trozos: [],
    pausado: false,
    abortado: false,
    esperas: []
  };
  pendientes.set(mensaje.id, estado);
  return estado;
}

async function esperarSiPausado(estado) {
  while (estado.pausado && !estado.abortado) {
    await new Promise((resolver) => estado.esperas.push(resolver));
  }
}

async function ejecutar(mensaje) {
  const estado = pendientes.get(mensaje.id);
  if (!estado) return;

  let cuerpo;
  if (estado.trozos.length) {
    const total = estado.trozos.reduce((suma, trozo) => suma + trozo.byteLength, 0);
    cuerpo = new Uint8Array(total);
    let posicion = 0;
    for (const trozo of estado.trozos) {
      cuerpo.set(trozo, posicion);
      posicion += trozo.byteLength;
    }
    estado.trozos = [];
  }

  let respuesta;
  try {
    respuesta = await fetch(local + estado.path, {
      method: estado.method,
      headers: estado.cabeceras,
      body: cuerpo,
      redirect: 'manual'
    });
  } catch (error) {
    enviarJson({ t: 'error', id: estado.id, message: `origen_inaccesible: ${error.message}` });
    pendientes.delete(estado.id);
    return;
  }

  enviarJson({ t: 'res', id: estado.id, status: respuesta.status, headers: [...respuesta.headers] });

  if (respuesta.body) {
    const lector = respuesta.body.getReader();
    try {
      for (;;) {
        if (estado.abortado) { try { await lector.cancel(); } catch (_) { /* ya cancelado */ } break; }
        const { done, value } = await lector.read();
        if (done) break;
        if (!value || !value.byteLength) continue;
        await esperarSiPausado(estado);
        if (estado.abortado) break;
        for (let posicion = 0; posicion < value.byteLength; posicion += 65536) {
          const trozo = value.subarray(posicion, Math.min(posicion + 65536, value.byteLength));
          if (!enviar(marco(2, estado.id, trozo))) { estado.abortado = true; break; }
          await esperarSiPausado(estado);
        }
      }
    } catch (error) {
      log(`lectura de respuesta ${estado.id} interrumpida:`, error.message);
    }
  }

  enviarJson({ t: 'resend', id: estado.id });
  pendientes.delete(estado.id);
}

// ------------------------------------------------------------------ mensajes

function alRecibir(datos) {
  if (typeof datos === 'string') {
    let mensaje;
    try { mensaje = JSON.parse(datos); } catch (_) { return; }
    if (mensaje.t === 'req') { nuevaPeticion(mensaje); return; }
    if (mensaje.t === 'reqend') { void ejecutar(mensaje); return; }
    if (mensaje.t === 'pong') return;
    const estado = pendientes.get(mensaje.id);
    if (!estado) return;
    if (mensaje.t === 'pause') { estado.pausado = true; return; }
    if (mensaje.t === 'resume') {
      estado.pausado = false;
      estado.esperas.splice(0).forEach((resolver) => resolver());
      return;
    }
    if (mensaje.t === 'abort') {
      estado.abortado = true;
      estado.esperas.splice(0).forEach((resolver) => resolver());
    }
    return;
  }

  const buffer = datos instanceof ArrayBuffer ? datos : datos.buffer;
  if (!buffer || buffer.byteLength < 5) return;
  const vista = new DataView(buffer);
  if (vista.getUint8(0) !== 1) return;
  const estado = pendientes.get(vista.getUint32(1));
  if (!estado) return;
  estado.trozos.push(new Uint8Array(buffer, 5).slice(0));
}

// ------------------------------------------------------------------ conexión

function conectar() {
  clearTimeout(reconexion);
  log('conectando con', publico);
  socket = new WebSocket(urlAgente);
  socket.binaryType = 'arraybuffer';

  socket.addEventListener('open', () => {
    log('conectado: la API ya es pública en', publico);
    clearInterval(latido);
    latido = setInterval(() => enviarJson({ t: 'ping' }), 25000);
  });

  socket.addEventListener('message', (evento) => alRecibir(evento.data));

  socket.addEventListener('close', (evento) => {
    clearInterval(latido);
    log(`conexión cerrada (${evento.code}); reintento en 2 s`);
    for (const estado of pendientes.values()) {
      estado.abortado = true;
      estado.esperas.splice(0).forEach((resolver) => resolver());
    }
    pendientes.clear();
    reconexion = setTimeout(conectar, 2000);
  });

  socket.addEventListener('error', () => {
    try { socket.close(); } catch (_) { /* ya cerrado */ }
  });
}

conectar();
