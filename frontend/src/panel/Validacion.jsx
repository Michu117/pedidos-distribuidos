// E4: por pedido, el voto de cada validador, los reenvíos y la decisión.
import { useMemo, useState } from "react";
import { MENSAJES_ESPERADOS, VALIDADORES, resultado, validaciones } from "./validacion-datos.js";
import "./e4.css";

const TEXTO = { APROBAR: "Aprobar", RECHAZAR: "Rechazar" };

function Valor({ valor }) {
  if (!valor) return <span className="suave" title="No ha llegado">—</span>;
  return <span className={`voto ${valor === "APROBAR" ? "si" : "no"}`}>{TEXTO[valor] ?? valor}</span>;
}

function Nombre({ n, traidores }) {
  return (
    <>
      Validador {n}
      {traidores.has(n) && <span className="traidor">traidor</span>}
    </>
  );
}

export default function Validacion({ mensajes }) {
  const lista = useMemo(() => validaciones(mensajes), [mensajes]);
  const [pedido, setPedido] = useState("");
  const [vista, setVista] = useState(1);
  const v = lista.find((x) => x.pedido === pedido) ?? lista[0];

  if (!v) {
    return (
      <section className="tarjeta ancha">
        <h2>Validación</h2>
        <p className="suave">Todavía no hay validaciones. Aparecen al hacer una compra.</p>
      </section>
    );
  }
  const final = resultado(v);
  const otros = VALIDADORES.filter((n) => n !== vista);

  return (
    <section className="tarjeta ancha e4">
      <h2>Validación</h2>
      <div className="campos">
        <label>
          Pedido
          <select value={v.pedido} onChange={(e) => setPedido(e.target.value)}>
            {lista.map((x) => (
              <option key={x.pedido} value={x.pedido}>
                {x.pedido.slice(0, 8)} · {TEXTO[resultado(x)?.decision] ?? "en curso"}
                {x.traidores.size > 0 ? " · con traidor" : ""}
              </option>
            ))}
          </select>
        </label>
        <p>
          {final ? (
            <>
              Decisión: <Valor valor={final.decision} /> ({final.cuantos} de 4 validadores)
            </>
          ) : (
            "Decisión en curso"
          )}
          <br />
          <span className="suave">
            {v.enviados} de {MENSAJES_ESPERADOS} mensajes
          </span>
        </p>
      </div>

      <h3>Ronda 1: qué dijo cada validador</h3>
      <div className="tabla">
        <table>
          <thead>
            <tr>
              <th scope="col">General</th>
              <th scope="col">Su voto</th>
              {VALIDADORES.map((n) => <th scope="col" key={n}>Al {n}</th>)}
              <th scope="col">Decidió</th>
            </tr>
          </thead>
          <tbody>
            {VALIDADORES.map((g) => (
              <tr key={g}>
                <th scope="row"><Nombre n={g} traidores={v.traidores} /></th>
                <td><Valor valor={v.votos[g]} /></td>
                {VALIDADORES.map((d) => (
                  <td key={d}>{d === g ? <span className="suave">él mismo</span> : <Valor valor={v.valores[`${g}>${d}`]} />}</td>
                ))}
                <td><Valor valor={v.decisiones[g]?.decision} /></td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <h3>Ronda 2: qué le reenviaron a cada uno</h3>
      <div className="opciones" role="group" aria-label="Validador que recibe">
        {VALIDADORES.map((n) => (
          <button key={n} type="button" aria-pressed={n === vista} onClick={() => setVista(n)}>
            Validador {n}
          </button>
        ))}
      </div>
      <div className="tabla">
        <table>
          <thead>
            <tr>
              <th scope="col">Sobre el general</th>
              <th scope="col">Directo</th>
              <th scope="col">Reenviado por</th>
              <th scope="col">Reenviado por</th>
              <th scope="col">Acordado</th>
            </tr>
          </thead>
          <tbody>
            {otros.map((g) => (
              <tr key={g}>
                <th scope="row"><Nombre n={g} traidores={v.traidores} /></th>
                <td><Valor valor={v.valores[`${g}>${vista}`]} /></td>
                {otros.filter((t) => t !== g).map((t) => (
                  <td key={t}>
                    <span className="suave">{t}:</span> <Valor valor={v.reenvios[`${g}>${t}>${vista}`]} />
                  </td>
                ))}
                <td><Valor valor={v.decisiones[vista]?.votos?.[g]} /></td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      <p className="suave">
        {v.decisiones[vista]
          ? `El validador ${vista} decidió ${TEXTO[v.decisiones[vista].decision].toLowerCase()} en ${v.decisiones[vista].duracionMs} ms.`
          : `El validador ${vista} todavía no decide.`}
      </p>
    </section>
  );
}
