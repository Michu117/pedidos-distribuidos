// E2: esta pantalla es provisional. Falta la cantidad, el método de pago, el aviso de sobreventa y
// reutilizar la misma Idempotency-Key al reintentar.
import { useEffect, useState } from "react";
import { get, nuevaClave, post } from "../comun/api.js";
import Pendiente from "../comun/Pendiente.jsx";

export default function Tienda() {
  const [productos, setProductos] = useState([]);
  const [aviso, setAviso] = useState(null);

  useEffect(() => {
    get("/productos").then(setProductos).catch((e) => setAviso({ error: true, texto: e.message }));
  }, []);

  async function comprar(producto) {
    setAviso(null);
    try {
      const { pedidoId } = await post(
        "/pedidos",
        { items: [{ productoId: producto.id, cantidad: 1 }], metodo: "tarjeta-ok" },
        { "Idempotency-Key": nuevaClave() }
      );
      setAviso({ texto: `Pedido ${pedidoId.slice(0, 8)} recibido: ${producto.nombre}` });
    } catch (e) {
      setAviso({ error: true, texto: e.message });
    }
  }

  return (
    <>
      <h1>Tienda</h1>
      <Pendiente responsable="E2">cantidad, método de pago y reintentos.</Pendiente>
      <p role="status" className={aviso ? (aviso.error ? "aviso error" : "aviso") : "aviso vacio"}>
        {aviso?.texto}
      </p>
      <ul className="productos">
        {productos.map((p) => (
          <li key={p.id} className="tarjeta">
            <h2>{p.nombre}</h2>
            <p className="precio">${p.precio.toFixed(2)}</p>
            <p className="suave">{p.disponible} disponibles</p>
            <button type="button" className="boton" disabled={p.disponible <= 0} onClick={() => comprar(p)}>
              Comprar
            </button>
          </li>
        ))}
      </ul>
    </>
  );
}
