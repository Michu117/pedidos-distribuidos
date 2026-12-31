// E3: lista de pedidos con su estado. Un cliente ve los suyos y los vuelve a leer cada 2 s; un
// administrador ve todos, y se leen cuando el monitor avisa de un cambio.
import { useEffect, useState } from "react";
import { get } from "../comun/api.js";
import { useSesion } from "../comun/sesion.jsx";
import { useMonitor } from "../comun/useMonitor.js";

const ESTADOS = {
  RECIBIDO: "Recibido", STOCK_RESERVADO: "Stock reservado", PAGO_AUTORIZADO: "Pago autorizado",
  VALIDADO: "Validado", CONFIRMADO: "Confirmado", COMPENSANDO: "Devolviendo", RECHAZADO: "Rechazado",
};
const COLORES = { CONFIRMADO: "#17663a", RECHAZADO: "var(--error)" };

export default function Pedidos() {
  const [pedidos, setPedidos] = useState(null);
  const [error, setError] = useState(null);
  const { usuario } = useSesion();
  const esAdmin = usuario.rol === "admin";
  const { mensajes } = useMonitor(esAdmin);
  const ultimoCambio = mensajes.findLast((m) => m.datos?.evento === "ESTADO_PEDIDO")?.id;

  useEffect(() => {
    let montado = true;
    const leer = () =>
      get("/pedidos")
        .then((lista) => {
          if (!montado) return;
          setPedidos(lista);
          setError(null);
        })
        .catch((e) => montado && setError(e.message));
    // La espera corta junta varios cambios seguidos; el intervalo cubre un monitor caído
    const pronto = setTimeout(leer, 200);
    const reloj = setInterval(leer, esAdmin ? 5000 : 2000);
    return () => {
      montado = false;
      clearTimeout(pronto);
      clearInterval(reloj);
    };
  }, [ultimoCambio, esAdmin]);

  return (
    <>
      <h1>{esAdmin ? "Pedidos" : "Mis pedidos"}</h1>
      {error && <p role="alert" className="aviso error">{error}</p>}
      <div className="tabla">
        <table>
          <thead>
            <tr>
              <th>Pedido</th>{esAdmin && <th>Cliente</th>}<th>Estado</th><th>Nodo</th><th>Productos</th><th>Pago</th>
              <th className="numero">Total</th><th>Motivo</th>
            </tr>
          </thead>
          <tbody>
            {pedidos?.length === 0 && <tr><td colSpan={esAdmin ? 8 : 7} className="suave">Todavía no hay pedidos</td></tr>}
            {pedidos?.map((p) => (
              <tr key={p.id}>
                <td><code>{p.id.slice(0, 8)}</code></td>
                {esAdmin && <td>{p.usuario}</td>}
                <td style={{ color: COLORES[p.estado], fontWeight: 600 }}>{ESTADOS[p.estado] ?? p.estado}</td>
                <td>pedidos-{p.nodoResponsable}</td>
                <td>{p.items.map((i) => `${i.cantidad} del ${i.productoId}`).join(", ")}</td>
                <td>{p.metodoPago}</td>
                <td className="numero">{p.total > 0 ? `$${p.total.toFixed(2)}` : ""}</td>
                <td>{p.motivo}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </>
  );
}
