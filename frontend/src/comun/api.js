// Cliente REST. El navegador solo habla con el gateway, siempre en /api.
//
//   const productos = await get("/productos");
//   const { pedidoId } = await post("/pedidos", { items, metodo }, { "Idempotency-Key": clave });
//
// Si algo falla lanza un Error con .codigo y .estado, tomados de {"error", "mensaje"}.
// Con VITE_DATOS_EJEMPLO=true responde desde datos-ejemplo.json, sin servicios.
import ejemplo from "./datos-ejemplo.json";

export const DATOS_EJEMPLO = import.meta.env.VITE_DATOS_EJEMPLO === "true";

let avisarSinSesion = () => {};

/** Registra qué hacer si un servicio responde que la sesión venció. Devuelve cómo quitarlo. */
export function alPerderSesion(accion) {
  avisarSinSesion = accion;
  return () => {
    avisarSinSesion = () => {};
  };
}

export const get = (ruta) => pedir("GET", ruta);
export const post = (ruta, cuerpo, encabezados) => pedir("POST", ruta, cuerpo, encabezados);

/**
 * Clave nueva para Idempotency-Key. No usa crypto.randomUUID porque el navegador solo la ofrece
 * en localhost o con https, y en las 4 PCs se entra por http con la IP.
 */
export function nuevaClave() {
  const bytes = crypto.getRandomValues(new Uint8Array(16));
  return Array.from(bytes, (b) => b.toString(16).padStart(2, "0")).join("");
}

async function pedir(metodo, ruta, cuerpo, encabezados = {}) {
  if (DATOS_EJEMPLO) return responderEjemplo(metodo, ruta, cuerpo);

  const opciones = { method: metodo, headers: { Accept: "application/json", ...encabezados } };
  if (cuerpo !== undefined) {
    opciones.headers["Content-Type"] = "application/json";
    opciones.body = JSON.stringify(cuerpo);
  }
  let respuesta;
  try {
    respuesta = await fetch("/api" + ruta, opciones);
  } catch {
    throw error(0, "SIN_CONEXION", "No hay conexión con el servidor");
  }
  const datos = await respuesta.json().catch(() => null);
  if (!respuesta.ok) {
    if (datos?.error === "SIN_SESION") avisarSinSesion();
    throw error(respuesta.status, datos?.error ?? "ERROR", datos?.mensaje ?? `Error ${respuesta.status}`);
  }
  return datos;
}

function error(estado, codigo, mensaje) {
  return Object.assign(new Error(mensaje), { estado, codigo });
}

// ---------------------------------------------------------------- Modo de ejemplo

const memoria = structuredClone({ productos: ejemplo.productos, pedidos: ejemplo.pedidos, nodos: ejemplo.nodos });

async function responderEjemplo(metodo, ruta, cuerpo) {
  await new Promise((listo) => setTimeout(listo, 150));
  const [recurso, id] = ruta.split("?")[0].split("/").filter(Boolean);
  const copia = (x) => structuredClone(x);

  if (metodo === "GET" && ruta === "/monitor/nodos") return copia(memoria.nodos);
  if (metodo === "GET" && recurso === "productos" && !id) return copia(memoria.productos);
  if (metodo === "GET" && recurso === "pedidos") {
    if (!id) return copia(memoria.pedidos);
    const pedido = memoria.pedidos.find((p) => p.id === id);
    if (pedido) return copia(pedido);
  }
  if (metodo === "POST" && ruta === "/pedidos") return crearPedido(cuerpo);
  if (metodo === "POST" && ruta === `/productos/${id}/reiniciar`) {
    const producto = memoria.productos.find((p) => String(p.id) === id);
    if (producto) {
      producto.stockInicial = producto.disponible = cuerpo.stock;
      return copia(producto);
    }
  }
  if (metodo === "POST" && ruta === "/monitor/fallas") return {};
  throw error(404, "NO_ENCONTRADO", `No hay datos de ejemplo para ${metodo} ${ruta}`);
}

/** Queda confirmado al instante. Solo sirve para dibujar las pantallas. */
function crearPedido({ items, metodo }) {
  const conPrecio = items.map((i) => ({
    ...i,
    precioUnitario: memoria.productos.find((p) => p.id === i.productoId).precio,
  }));
  const ahora = new Date().toISOString();
  const pedido = {
    id: nuevaClave(),
    usuario: "ejemplo",
    estado: "CONFIRMADO",
    nodoResponsable: 1,
    total: conPrecio.reduce((suma, i) => suma + i.cantidad * i.precioUnitario, 0),
    metodoPago: metodo,
    pagoId: nuevaClave(),
    motivo: null,
    creadoEn: ahora,
    actualizadoEn: ahora,
    items: conPrecio,
  };
  memoria.pedidos.unshift(pedido);
  return { pedidoId: pedido.id, estado: "RECIBIDO" };
}
