// E2: por producto, qué nodo está dentro y quién espera, con su marca. Sale de las trazas PIDE_SC,
// ENTRA_SC y SALE_SC, que solo existen con MUTEX_MODE=ricart.
import { useMemo } from "react";

const MOSTRAR = 6;

/** Los productos, del usado más recientemente al más antiguo. */
export function seccionesCriticas(mensajes) {
  const productos = new Map();
  for (const m of mensajes) {
    if (m.tipo !== "TRAZA") continue;
    const { evento, detalle } = m.datos;
    if (evento === "NODO_CAIDO") {
      for (const p of productos.values()) p.nodos.delete(`pedidos-${detalle.nodo}`);
      continue;
    }
    if (!["PIDE_SC", "ENTRA_SC", "SALE_SC"].includes(evento)) continue;
    const p = productos.get(detalle.recurso) ?? { recurso: detalle.recurso, nodos: new Map(), entradas: 0, espera: null };
    productos.delete(detalle.recurso);
    productos.set(detalle.recurso, p);
    if (evento === "SALE_SC") {
      p.nodos.delete(m.origen);
    } else {
      p.nodos.set(m.origen, { nodo: m.origen, marca: detalle.tsSolicitud, dentro: evento === "ENTRA_SC" });
    }
    if (evento === "ENTRA_SC") {
      p.entradas += 1;
      p.espera = detalle.esperaMs;
    }
  }
  return [...productos.values()].reverse().map((p) => {
    const nodos = [...p.nodos.values()].sort((a, b) => a.marca - b.marca || (a.nodo < b.nodo ? -1 : 1));
    return { ...p, dentro: nodos.filter((n) => n.dentro), esperan: nodos.filter((n) => !n.dentro) };
  });
}

const lista = (nodos) => nodos.map((n) => `${n.nodo} (${n.marca})`).join(", ");

export default function SeccionCritica({ mensajes }) {
  const productos = useMemo(() => seccionesCriticas(mensajes), [mensajes]);
  const juntos = productos.filter((p) => p.dentro.length > 1);

  return (
    <section className="tarjeta ancha">
      <h2>Sección crítica</h2>
      <p className="suave">Entre paréntesis, la marca de Lamport de cada solicitud. Entra primero la menor.</p>
      {juntos.length > 0 && (
        <p role="alert" className="aviso error">Hay más de un nodo dentro de {juntos.map((p) => p.recurso).join(", ")}</p>
      )}
      {productos.length === 0 ? (
        <p>Ningún nodo ha pedido permiso. Con MUTEX_MODE=ninguno esta sección queda vacía.</p>
      ) : (
        <div className="tabla">
          <table>
            <thead>
              <tr><th>Producto</th><th>Dentro</th><th>Esperan</th><th className="numero">Entradas</th><th className="numero">Última espera</th></tr>
            </thead>
            <tbody>
              {productos.slice(0, MOSTRAR).map((p) => (
                <tr key={p.recurso}>
                  <td>{p.recurso.replace("producto:", "")}</td>
                  <td><strong>{lista(p.dentro) || "Libre"}</strong></td>
                  <td>{lista(p.esperan) || "Nadie"}</td>
                  <td className="numero">{p.entradas}</td>
                  <td className="numero">{p.espera === null ? "" : `${p.espera} ms`}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </section>
  );
}
