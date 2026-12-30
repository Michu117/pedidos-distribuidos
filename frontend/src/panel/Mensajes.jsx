// E1: lista ordenada por (lamport, origen), con filtro por tipo y por pedido.
import Pendiente from "../comun/Pendiente.jsx";

export default function Mensajes({ mensajes }) {
  return (
    <section className="tarjeta ancha">
      <h2>Mensajes</h2>
      <Pendiente responsable="E1">lista ordenada por (lamport, origen), con filtro por tipo y por pedido.</Pendiente>
      <p className="suave">{mensajes.length} mensajes para mostrar</p>
    </section>
  );
}
