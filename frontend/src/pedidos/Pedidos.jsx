// E3: lista de pedidos con su estado, actualizada en vivo con las trazas ESTADO_PEDIDO del monitor.
import { useEffect, useState } from "react";
import { get } from "../comun/api.js";
import { useMonitor } from "../comun/useMonitor.js";

export default function Pedidos() {
  const [pedidos, setPedidos] = useState([]);
  const [error, setError] = useState(null);
  const { mensajes } = useMonitor();

  useEffect(() => {
    let montado = true;
    get("/pedidos")
      .then((lista) => { if (montado) setPedidos(lista); })
      .catch((e) => { if (montado) setError(e.message); });
    return () => { montado = false; };
  }, []);

  // Las trazas ESTADO_PEDIDO llevan correlacion = id del pedido y detalle.estado
  useEffect(() => {
    if (mensajes.length === 0) return;
    setPedidos((previos) =>
      previos.map((p) => {
        const trazasPedido = mensajes.filter(
          (m) => m.tipo === "TRAZA" && m.datos?.evento === "ESTADO_PEDIDO" && m.correlacion === p.id
        );
        if (trazasPedido.length === 0) return p;
        const ultima = trazasPedido[trazasPedido.length - 1];
        const estado = ultima.datos.detalle.estado;
        if (estado === p.estado) return p;
        return { ...p, estado };
      })
    );
  }, [mensajes]);

  return (
    <>
      <h1>Pedidos</h1>
      {error && <p role="alert" className="aviso error">{error}</p>}
      <div className="tabla">
        <table>
          <thead>
            <tr>
              <th>Pedido</th>
              <th>Estado</th>
              <th>Nodo</th>
              <th>Pago</th>
              <th className="numero">Total</th>
            </tr>
          </thead>
          <tbody>
            {pedidos.length === 0 && (
              <tr><td colSpan={5} className="suave">Sin pedidos</td></tr>
            )}
            {pedidos.map((p) => (
              <tr key={p.id}>
                <td><code>{p.id.slice(0, 8)}</code></td>
                <td>{p.estado}</td>
                <td>pedidos-{p.nodoResponsable}</td>
                <td>{p.metodoPago ?? "-"}</td>
                <td className="numero">${p.total?.toFixed(2) ?? "0,00"}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </>
  );
}
