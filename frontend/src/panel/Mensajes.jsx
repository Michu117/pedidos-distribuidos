import { useMemo, useState } from "react";

const POR_PAGINA = 50;

const estiloFiltros = {
  display: "flex",
  flexWrap: "wrap",
  alignItems: "end",
  gap: "12px",
  marginBottom: "16px",
};

const estiloCampo = {
  display: "flex",
  flexDirection: "column",
  gap: "4px",
  fontSize: "0.9rem",
};

const estiloControl = {
  minHeight: "36px",
  padding: "6px 10px",
  border: "1px solid var(--borde)",
  borderRadius: "6px",
  background: "var(--papel)",
  color: "var(--texto)",
  font: "inherit",
};

export function compararLamport(a, b) {
  const diferencia = a.lamport - b.lamport;

  if (diferencia !== 0) return diferencia;

  if (a.origen < b.origen) return -1;
  if (a.origen > b.origen) return 1;

  return 0;
}

export function filtrarMensajes(
  mensajes,
  { tipo = "", pedido = "", latidos = false, orden = "lamport" } = {}
) {
  const filtrados = mensajes.filter((m) => {
    if (!latidos && m.tipo === "LATIDO") return false;
    if (tipo && m.tipo !== tipo) return false;
    if (pedido && m.correlacion !== pedido) return false;

    return true;
  });

  if (orden === "lamport") {
    filtrados.sort(compararLamport);
  }

  return filtrados;
}

function fecha(valor) {
  if (!valor) return "—";

  const instante = new Date(valor);

  return Number.isNaN(instante.getTime())
    ? String(valor)
    : instante.toISOString();
}

export default function Mensajes({ mensajes = [] }) {
  const [tipo, setTipo] = useState("");
  const [pedido, setPedido] = useState("");
  const [latidos, setLatidos] = useState(false);
  const [orden, setOrden] = useState("lamport");
  const [pagina, setPagina] = useState(1);

  const tipos = useMemo(
    () => [...new Set(mensajes.map((m) => m.tipo))]
      .filter(Boolean)
      .sort(),
    [mensajes]
  );

  const pedidos = useMemo(
    () => [...new Set(mensajes.map((m) => m.correlacion))]
      .filter(Boolean)
      .sort(),
    [mensajes]
  );

  const filtrados = useMemo(
    () => filtrarMensajes(
      mensajes,
      { tipo, pedido, latidos, orden }
    ),
    [mensajes, tipo, pedido, latidos, orden]
  );

  const totalPaginas = Math.max(
    1,
    Math.ceil(filtrados.length / POR_PAGINA)
  );

  const paginaActual = Math.min(pagina, totalPaginas);

  const inicio = (paginaActual - 1) * POR_PAGINA;

  const visibles = filtrados.slice(
    inicio,
    inicio + POR_PAGINA
  );

  function cambiarFiltro(setter, valor) {
    setter(valor);
    setPagina(1);
  }

  function limpiarFiltros() {
    setTipo("");
    setPedido("");
    setLatidos(false);
    setOrden("lamport");
    setPagina(1);
  }

  const parametros = new URLSearchParams();

  if (pedido) {
    parametros.set("correlacion", pedido);
  }

  const consulta = parametros.toString();

  const urlCsv = "/api/monitor/exportar"
    + (consulta ? `?${consulta}` : "");

  return (
    <section className="tarjeta ancha">
      <h2>Mensajes distribuidos</h2>

      <p className="suave">
        Observacion de mensajes y trazas del sistema.
        El orden logico se establece mediante Lamport
        y el identificador del proceso de origen.
      </p>

      <div style={estiloFiltros}>
        <label style={estiloCampo}>
          Tipo de mensaje
          <select
            style={estiloControl}
            value={tipo}
            onChange={(e) => {
              cambiarFiltro(setTipo, e.target.value);

              if (e.target.value === "LATIDO") {
                setLatidos(true);
              }
            }}
          >
            <option value="">Todos</option>

            {tipos.map((valor) => (
              <option key={valor} value={valor}>
                {valor}
              </option>
            ))}
          </select>
        </label>

        <label style={estiloCampo}>
          Pedido / correlacion
          <select
            style={{ ...estiloControl, maxWidth: "280px" }}
            value={pedido}
            onChange={(e) =>
              cambiarFiltro(setPedido, e.target.value)
            }
          >
            <option value="">Todos</option>

            {pedidos.map((valor) => (
              <option key={valor} value={valor}>
                {valor}
              </option>
            ))}
          </select>
        </label>

        <label style={estiloCampo}>
          Orden
          <select
            style={estiloControl}
            value={orden}
            onChange={(e) =>
              cambiarFiltro(setOrden, e.target.value)
            }
          >
            <option value="lamport">
              Lamport + origen
            </option>
            <option value="llegada">
              Orden de llegada
            </option>
          </select>
        </label>

        <label style={{ paddingBottom: "8px" }}>
          <input
            type="checkbox"
            checked={latidos}
            onChange={(e) => {
              cambiarFiltro(setLatidos, e.target.checked);

              if (!e.target.checked && tipo === "LATIDO") {
                setTipo("");
              }
            }}
          />
          {" "}Mostrar latidos
        </label>

        <button
          type="button"
          className="boton"
          onClick={limpiarFiltros}
        >
          Limpiar filtros
        </button>
      </div>

      <p className="suave">
        {filtrados.length} de {mensajes.length} mensajes.
        {" "}
        {orden === "lamport"
          ? "Orden logico ascendente."
          : "Orden de recepcion en el monitor."}
      </p>

      {visibles.length === 0 ? (
        <p role="status">
          No hay mensajes que coincidan con los filtros.
        </p>
      ) : (
        <div className="tabla">
          <table>
            <thead>
              <tr>
                <th scope="col" className="numero">Lamport</th>
                <th scope="col">Tipo</th>
                <th scope="col">Origen</th>
                <th scope="col">Destino</th>
                <th scope="col">Correlacion</th>
                <th scope="col">Fecha de envio (UTC)</th>
                <th scope="col">Recepcion (UTC)</th>
                <th scope="col">Datos</th>
              </tr>
            </thead>

            <tbody>
              {visibles.map((m, indice) => (
                <tr key={`${m.id}-${inicio + indice}`}>
                  <td className="numero">
                    <strong>{m.lamport}</strong>
                  </td>
                  <td>{m.tipo}</td>
                  <td>{m.origen}</td>
                  <td>{m.destino ?? "—"}</td>
                  <td>
                    <span title={m.correlacion ?? ""}>
                      {m.correlacion ?? "—"}
                    </span>
                  </td>
                  <td>{fecha(m.fechaHora)}</td>
                  <td>{fecha(m.recibidoEn)}</td>
                  <td>
                    <details>
                      <summary>Ver JSON</summary>
                      <pre
                        style={{
                          whiteSpace: "pre-wrap",
                          overflowWrap: "anywhere",
                          maxWidth: "360px",
                          maxHeight: "240px",
                          overflow: "auto",
                          fontSize: "0.8rem",
                        }}
                      >
                        {JSON.stringify(m.datos ?? {}, null, 2)}
                      </pre>
                    </details>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      <div
        style={{
          display: "flex",
          flexWrap: "wrap",
          alignItems: "center",
          gap: "12px",
          marginTop: "16px",
        }}
      >
        <button
          type="button"
          className="boton"
          disabled={paginaActual <= 1}
          onClick={() => setPagina(paginaActual - 1)}
        >
          Anterior
        </button>

        <span className="suave">
          Pagina {paginaActual} de {totalPaginas}
        </span>

        <button
          type="button"
          className="boton"
          disabled={paginaActual >= totalPaginas}
          onClick={() => setPagina(paginaActual + 1)}
        >
          Siguiente
        </button>

        <a
          className="boton"
          href={urlCsv}
          style={{
            textDecoration: "none",
            marginLeft: "auto",
          }}
        >
          Exportar CSV del monitor
        </a>
      </div>

      <p
        className="suave"
        style={{ marginTop: "12px", fontSize: "0.85rem" }}
      >
        El CSV conserva el orden de llegada y admite el
        filtro por pedido. Los filtros visuales de tipo,
        latidos y orden no modifican la exportacion.
      </p>
    </section>
  );
}
