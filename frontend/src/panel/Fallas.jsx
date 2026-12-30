// E4: controles de pérdida, retraso y traidor. Las caídas se provocan de verdad, con docker kill.
import { useMemo, useState } from "react";
import { post } from "../comun/api.js";
import "./e4.css";

const PEDIDOS = [1, 2, 3, 4].map((n) => `pedidos-${n}`);
const VALIDADORES = [1, 2, 3, 4].map((n) => `validacion-${n}`);
const GRUPOS = { "todos-pedidos": PEDIDOS, "todos-validacion": VALIDADORES };

export default function Fallas({ mensajes }) {
  const [destino, setDestino] = useState("todos-pedidos");
  const [perdida, setPerdida] = useState(20);
  const [retrasoMs, setRetrasoMs] = useState(0);
  const [aviso, setAviso] = useState(null);
  const [ocupado, setOcupado] = useState(false);

  const perdidos = useMemo(() => {
    const cuenta = {};
    for (const m of mensajes) {
      if (m.datos?.evento === "MENSAJE_PERDIDO") cuenta[m.origen] = (cuenta[m.origen] ?? 0) + 1;
    }
    return Object.entries(cuenta).sort();
  }, [mensajes]);

  // Cada VOTO dice si su validador miente: el último de cada uno es el estado que se conoce
  const traidores = useMemo(() => {
    const estado = {};
    for (const m of mensajes) {
      if (m.datos?.evento === "VOTO" && VALIDADORES.includes(m.origen)) estado[m.origen] = m.datos.detalle.traidor;
    }
    return estado;
  }, [mensajes]);

  async function enviar(ordenes, texto) {
    setOcupado(true);
    setAviso(null);
    const respuestas = await Promise.allSettled(ordenes.map((o) => post("/monitor/fallas", o)));
    const fallidas = ordenes.filter((_, i) => respuestas[i].status === "rejected");
    setAviso(
      fallidas.length === 0
        ? { texto }
        : {
            error: true,
            texto: `No se aplicó en ${fallidas.map((o) => o.proceso).join(", ")}: ${
              respuestas.find((r) => r.status === "rejected").reason.message
            }`,
          },
    );
    setOcupado(false);
  }

  const red = (procesos, p, r) =>
    procesos.map((proceso) => ({ proceso, tipo: "CTRL_RED", perdida: p / 100, retrasoMs: r }));

  function aplicarRed(e) {
    e.preventDefault();
    const procesos = GRUPOS[destino] ?? [destino];
    enviar(red(procesos, perdida, retrasoMs), `${perdida} % de pérdida y ${retrasoMs} ms de retraso en ${procesos.join(", ")}.`);
  }

  const traidor = (proceso, activo) =>
    enviar([{ proceso, tipo: "CTRL_TRAIDOR", activo }], `${proceso} ${activo ? "ahora miente" : "vuelve a ser leal"}.`);

  const quitarTodo = () =>
    enviar(
      [...red([...PEDIDOS, ...VALIDADORES], 0, 0), ...VALIDADORES.map((proceso) => ({ proceso, tipo: "CTRL_TRAIDOR", activo: false }))],
      "Se quitaron todas las fallas.",
    );

  return (
    <section className="tarjeta e4">
      <h2>Fallas</h2>
      <form onSubmit={aplicarRed}>
        <h3>Red</h3>
        <p className="suave">Afecta solo a los mensajes de los algoritmos que envía el proceso.</p>
        <div className="campos">
          <label>
            Proceso
            <select value={destino} onChange={(e) => setDestino(e.target.value)}>
              <option value="todos-pedidos">Todos los Pedidos</option>
              <option value="todos-validacion">Todos los validadores</option>
              {[...PEDIDOS, ...VALIDADORES].map((p) => <option key={p}>{p}</option>)}
            </select>
          </label>
          <label>
            Pérdida (%)
            <input type="number" min="0" max="100" required value={perdida}
              onChange={(e) => setPerdida(e.target.valueAsNumber)} />
          </label>
          <label>
            Retraso (ms)
            <input type="number" min="0" max="5000" required value={retrasoMs}
              onChange={(e) => setRetrasoMs(e.target.valueAsNumber)} />
          </label>
        </div>
        <button className="boton" disabled={ocupado}>Aplicar</button>
      </form>

      <h3>Validador traidor</h3>
      <p className="suave">OM(1) con cuatro validadores tolera uno. El estado es el de su último voto.</p>
      <ul className="lista">
        {VALIDADORES.map((p) => (
          <li key={p}>
            <span>
              {p}{" "}
              {p in traidores
                ? <span className={traidores[p] ? "traidor" : "suave"}>{traidores[p] ? "traidor" : "leal"}</span>
                : <span className="suave">sin votos</span>}
            </span>
            <span className="opciones">
              <button type="button" disabled={ocupado} onClick={() => traidor(p, true)} aria-label={`${p}: hacer traidor`}>Traidor</button>
              <button type="button" disabled={ocupado} onClick={() => traidor(p, false)} aria-label={`${p}: hacer leal`}>Leal</button>
            </span>
          </li>
        ))}
      </ul>

      <h3>Mensajes perdidos</h3>
      <p>{perdidos.length === 0 ? "Ninguno" : perdidos.map(([p, n]) => `${p}: ${n}`).join(", ")}</p>

      <button type="button" className="boton" disabled={ocupado} onClick={quitarTodo}>Quitar todas las fallas</button>
      <p role="status" className={`aviso ${aviso ? "" : "vacio"} ${aviso?.error ? "error" : ""}`}>{aviso?.texto}</p>
    </section>
  );
}
