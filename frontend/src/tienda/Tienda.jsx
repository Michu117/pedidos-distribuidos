// E2: catálogo y compra. Cada compra lleva su Idempotency-Key y la conserva si hay que reintentar.
import { useEffect, useRef, useState } from "react";
import { Link } from "react-router-dom";
import { get, nuevaClave, post } from "../comun/api.js";
import { useSesion } from "../comun/sesion.jsx";
import "./tienda.css";

const METODOS = [
  ["tarjeta-ok", "Tarjeta que paga"],
  ["tarjeta-rechazada", "Tarjeta rechazada"],
  ["tarjeta-descuadre", "Tarjeta que cobra 1,00 de menos"],
];
const FINALES = ["CONFIRMADO", "RECHAZADO"];
const esperar = (ms) => new Promise((listo) => setTimeout(listo, ms));

export default function Tienda() {
  const [productos, setProductos] = useState([]);
  const [error, setError] = useState(null);
  const [metodo, setMetodo] = useState("tarjeta-ok");
  const { usuario } = useSesion();
  const montado = useRef(true);

  async function actualizar() {
    try {
      const lista = await get("/productos");
      if (!montado.current) return;
      setProductos(lista);
      setError(null);
    } catch (e) {
      if (montado.current) setError(e.message);
    }
  }

  useEffect(() => {
    montado.current = true;
    actualizar();
    const reloj = setInterval(actualizar, 4000);
    return () => {
      montado.current = false;
      clearInterval(reloj);
    };
  }, []);

  return (
    <>
      <h1>Tienda</h1>
      {error && <p role="alert" className="aviso error">No se pudo leer el catálogo: {error}</p>}
      {!usuario && (
        <p className="aviso"><Link to="/entrar" state={{ desde: "/tienda" }}>Entra o crea una cuenta</Link> para comprar.</p>
      )}
      <label className="metodo">
        Método de pago de prueba
        <select value={metodo} onChange={(e) => setMetodo(e.target.value)}>
          {METODOS.map(([valor, texto]) => <option key={valor} value={valor}>{texto}</option>)}
        </select>
      </label>
      <ul className="productos">
        {productos.map((p) => (
          <Producto key={p.id} producto={p} metodo={metodo} puedeComprar={!!usuario} alTerminar={actualizar} />
        ))}
      </ul>
    </>
  );
}

function Producto({ producto: p, metodo, puedeComprar, alTerminar }) {
  const [cantidad, setCantidad] = useState(1);
  const [compra, setCompra] = useState(null); // { texto, tipo: "bien" | "mal" | "espera" }
  const [ocupado, setOcupado] = useState(false);
  // La clave cambia solo si cambia la compra o si la anterior ya fue aceptada
  const pendiente = useRef(null);

  async function comprar(e) {
    e.preventDefault();
    const que = `${cantidad}/${metodo}`;
    if (pendiente.current?.que !== que) pendiente.current = { que, clave: nuevaClave() };
    setOcupado(true);
    setCompra({ tipo: "espera", texto: "Enviando la compra" });
    try {
      const { pedidoId } = await post(
        "/pedidos",
        { items: [{ productoId: p.id, cantidad }], metodo },
        { "Idempotency-Key": pendiente.current.clave },
      );
      pendiente.current = null;
      setCompra(await seguir(pedidoId));
    } catch (fallo) {
      setCompra({ tipo: "mal", texto: `${fallo.message}. Puedes reintentar: no se cobrará dos veces.` });
    }
    setOcupado(false);
    alTerminar();
  }

  async function seguir(id) {
    const corto = id.slice(0, 8);
    for (let i = 0; i < 60; i++) {
      const pedido = await get(`/pedidos/${id}`).catch(() => null);
      if (pedido && FINALES.includes(pedido.estado)) {
        return pedido.estado === "CONFIRMADO"
          ? { tipo: "bien", texto: `Pedido ${corto} confirmado por $${pedido.total.toFixed(2)}` }
          : { tipo: "mal", texto: `Pedido ${corto} rechazado: ${pedido.motivo ?? "sin detalle"}` };
      }
      setCompra({ tipo: "espera", texto: `Pedido ${corto}: ${pedido?.estado ?? "RECIBIDO"}` });
      await esperar(500);
    }
    return { tipo: "espera", texto: `El pedido ${corto} sigue en curso: míralo en Pedidos` };
  }

  return (
    <li className="tarjeta">
      <h2>{p.nombre}</h2>
      <p className="precio">${p.precio.toFixed(2)}</p>
      <p className="suave">{p.disponible} de {p.stockInicial} disponibles</p>
      {p.sobreventa && <p className="sobreventa">Sobreventa: se vendió más de lo que había</p>}
      <form onSubmit={comprar}>
        <label>
          Cantidad
          <input type="number" min="1" max="10000" required value={cantidad}
            onChange={(e) => setCantidad(e.target.valueAsNumber || "")} />
        </label>
        <button className="boton" disabled={!puedeComprar || ocupado || p.disponible <= 0}>
          {p.disponible <= 0 ? "Agotado" : "Comprar"}
        </button>
      </form>
      <p role="status" className={`resultado ${compra?.tipo ?? ""}`}>{compra?.texto}</p>
    </li>
  );
}
