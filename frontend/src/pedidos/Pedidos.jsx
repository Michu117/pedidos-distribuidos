// E3: esta pantalla es provisional. Falta que el estado se actualice solo con las trazas ESTADO_PEDIDO.
import { useEffect, useState } from "react";
import { get } from "../comun/api.js";
import Pendiente from "../comun/Pendiente.jsx";

export default function Pedidos() {
  const [pedidos, setPedidos] = useState([]);
  const [error, setError] = useState(null);

  useEffect(() => {
    get("/pedidos").then(setPedidos).catch((e) => setError(e.message));
  }, []);

  return (
    <>
      <h1>Pedidos</h1>
      <Pendiente responsable="E3">actualizar el estado en vivo.</Pendiente>
      {error && <p role="alert" className="aviso error">{error}</p>}
      <div className="tabla">
        <table>
          <thead>
            <tr><th>Pedido</th><th>Estado</th><th>Nodo</th><th>Pago</th><th className="numero">Total</th></tr>
          </thead>
          <tbody>
            {pedidos.map((p) => (
              <tr key={p.id}>
                <td><code>{p.id.slice(0, 8)}</code></td>
                <td>{p.estado}</td>
                <td>pedidos-{p.nodoResponsable}</td>
                <td>{p.metodoPago}</td>
                <td className="numero">${p.total.toFixed(2)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </>
  );
}
