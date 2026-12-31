// E3: los cuatro nodos de Pedidos, cuáles están vivos, a quién reconocen y las últimas elecciones.
import { useEffect, useMemo, useState } from "react";
import { get } from "../comun/api.js";

const TIPOS = { BULLY_ELECTION: "ELECTION", BULLY_OK: "OK", BULLY_COORDINATOR: "COORDINATOR" };
const ESTADOS = { vivo: "Vivo", caido: "Caído" };

export default function Coordinador({ mensajes }) {
  const [nodos, setNodos] = useState([]);
  const [error, setError] = useState(null);

  // El monitor guarda el estado de cada nodo: sirve aunque el panel se abra después de una caída
  useEffect(() => {
    let montado = true;
    const leer = () =>
      get("/monitor/nodos")
        .then((lista) => {
          if (!montado) return;
          setNodos(lista.filter((n) => n.proceso.startsWith("pedidos-")));
          setError(null);
        })
        .catch((e) => montado && setError(e.message));
    leer();
    const reloj = setInterval(leer, 1500);
    return () => {
      montado = false;
      clearInterval(reloj);
    };
  }, []);

  const eleccion = useMemo(() => mensajes.filter((m) => TIPOS[m.tipo]).slice(-8).reverse(), [mensajes]);
  const cambios = useMemo(
    () => mensajes.filter((m) => m.datos?.evento === "COORDINADOR" && m.origen === `pedidos-${m.datos.detalle.coordinador}`)
      .slice(-4).reverse(),
    [mensajes],
  );

  const reconocidos = new Set(nodos.filter((n) => n.estado === "vivo").map((n) => n.coordinador ?? null));
  const [unico] = reconocidos;
  let resumen = "Eligiendo coordinador";
  if (nodos.length === 0) resumen = "Sin datos todavía";
  else if (reconocidos.size === 1 && unico) resumen = `Coordina pedidos-${unico}`;

  return (
    <section className="tarjeta">
      <h2>Coordinador</h2>
      {error && <p role="alert" className="aviso error">{error}</p>}
      <p role="status"><strong>{resumen}</strong></p>
      <table>
        <thead>
          <tr><th>Nodo</th><th>Estado</th><th>Reconoce a</th></tr>
        </thead>
        <tbody>
          {nodos.map((n) => (
            <tr key={n.proceso}>
              <td>{n.proceso}</td>
              <td style={n.estado === "caido" ? { color: "var(--error)", fontWeight: 600 } : undefined}>
                {ESTADOS[n.estado] ?? "Sin noticias"}
              </td>
              <td>{n.estado === "vivo" && n.coordinador ? `pedidos-${n.coordinador}` : "Nadie"}</td>
            </tr>
          ))}
        </tbody>
      </table>
      {cambios.length > 0 && (
        <>
          <h3>Últimas elecciones</h3>
          <ul>
            {cambios.map((m) => (
              <li key={m.id}>Ganó {m.origen} en {m.datos.detalle.eleccionMs} ms</li>
            ))}
          </ul>
        </>
      )}
      {eleccion.length > 0 && (
        <>
          <h3>Mensajes de Bully</h3>
          <ul>
            {eleccion.map((m) => (
              <li key={m.id}>{TIPOS[m.tipo]}: {m.origen} a {m.destino}</li>
            ))}
          </ul>
        </>
      )}
    </section>
  );
}
