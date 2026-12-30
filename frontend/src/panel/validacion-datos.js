// Junta los mensajes de OM(1) de cada pedido para dibujarlos. No calcula ningún acuerdo: los votos
// acordados y la decisión son los que publicó cada validador en su traza DECISION.

export const VALIDADORES = [1, 2, 3, 4];
export const MENSAJES_ESPERADOS = 36; // 4 generales x (3 valores + 6 reenvíos)

const numero = (proceso) => Number(/^validacion-([1-4])$/.exec(proceso)?.[1] ?? 0);

/** Lista de validaciones, la más reciente primero. */
export function validaciones(mensajes) {
  const porPedido = new Map();
  for (const m of mensajes) {
    const origen = numero(m.origen);
    // PedidosSimulado también publica VOTO y DECISION de ejemplo: solo cuentan los validadores
    if (!origen || !m.correlacion) continue;
    if (!porPedido.has(m.correlacion)) {
      porPedido.set(m.correlacion, {
        pedido: m.correlacion, votos: {}, valores: {}, reenvios: {}, decisiones: {}, traidores: new Set(), enviados: 0,
      });
    }
    const v = porPedido.get(m.correlacion);
    const destino = numero(m.destino);
    const { general, valor, evento, detalle } = m.datos;
    if (m.tipo === "OM_VALOR") {
      v.enviados++;
      v.valores[`${general}>${destino}`] ??= valor;
    } else if (m.tipo === "OM_REENVIO") {
      v.enviados++;
      v.reenvios[`${general}>${origen}>${destino}`] ??= valor;
    } else if (evento === "VOTO") {
      if (detalle.traidor) v.traidores.add(origen);
      if (detalle.ronda === 1 && detalle.general === origen) v.votos[origen] = detalle.valor;
    } else if (evento === "DECISION") {
      v.decisiones[origen] = detalle;
    }
  }
  return [...porPedido.values()]
    .filter((v) => v.enviados > 0 || Object.keys(v.decisiones).length > 0)
    .reverse();
}

/** Resultado para Pedidos: hacen falta 2 decisiones iguales de validadores distintos. */
export function resultado(validacion) {
  const cuenta = {};
  for (const { decision } of Object.values(validacion.decisiones)) cuenta[decision] = (cuenta[decision] ?? 0) + 1;
  const [mayor] = Object.entries(cuenta).sort((a, b) => b[1] - a[1]);
  return mayor && mayor[1] >= 2 ? { decision: mayor[0], cuantos: mayor[1] } : null;
}
