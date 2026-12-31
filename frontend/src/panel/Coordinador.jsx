// E3: los cuatro nodos de Pedidos, cuáles están vivos, quién coordina y las últimas elecciones.
import { useMemo } from "react";

const NODOS = ["pedidos-1", "pedidos-2", "pedidos-3", "pedidos-4"];

export default function Coordinador({ mensajes }) {
  // Estado de cada nodo: caído si la última traza NODO_CAIDO no tiene NODO_VUELVE después
  const caidos = useMemo(() => {
    const set = new Set();
    for (const m of mensajes) {
      if (m.tipo !== "TRAZA") continue;
      const detalle = m.datos?.detalle;
      if (m.datos.evento === "NODO_CAIDO") set.add(detalle.nodo);
      if (m.datos.evento === "NODO_VUELVE") set.delete(detalle.nodo);
    }
    return set;
  }, [mensajes]);

  // Coordinador actual: último LATIDO con coordinador > 0, o traza COORDINADOR
  const coordinador = useMemo(() => {
    let c = null;
    for (const m of mensajes) {
      if (m.tipo === "LATIDO" && m.datos?.coordinador && m.datos.coordinador > 0) {
        c = m.datos.coordinador;
      }
      if (m.tipo === "TRAZA" && m.datos.evento === "COORDINADOR") {
        c = m.datos.detalle.coordinador;
      }
    }
    return c;
  }, [mensajes]);

  // Últimas elecciones: BULLY_ELECTION, BULLY_OK, BULLY_COORDINATOR
  const elecciones = useMemo(() => {
    return mensajes
      .filter((m) => m.tipo === "BULLY_ELECTION" || m.tipo === "BULLY_OK" || m.tipo === "BULLY_COORDINATOR")
      .slice(-6);
  }, [mensajes]);

  return (
    <section className="tarjeta">
      <h2>Coordinador</h2>
      <div className="suave">
        Coordinador actual:{coordinador ? ` pedidos-${coordinador}` : " ninguno aún"}
      </div>
      <table>
        <thead>
          <tr><th>Nodo</th><th>Estado</th></tr>
        </thead>
        <tbody>
          {NODOS.map((n) => {
            const numero = n.replace("pedidos-", "");
            return (
              <tr key={n}>
                <td>{n}</td>
                <td>{caidos.has(Number(numero)) ? "Caído" : "Vivo"}</td>
              </tr>
            );
          })}
        </tbody>
      </table>
      {elecciones.length > 0 && (
        <>
          <h3 style={{ marginTop: 16, fontSize: "0.95rem" }}>Últimas elecciones</h3>
          <ul style={{ paddingLeft: 18, margin: 0 }}>
            {elecciones.map((m, i) => (
              <li key={i}>{m.tipo.replace("BULLY_", "")} → {m.origen}</li>
            ))}
          </ul>
        </>
      )}
    </section>
  );
}
