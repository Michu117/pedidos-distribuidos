// E2: por producto, qué nodo está dentro y quién espera, con su marca.
import Pendiente from "../comun/Pendiente.jsx";

export default function SeccionCritica({ mensajes }) {
  return (
    <section className="tarjeta">
      <h2>Sección crítica</h2>
      <Pendiente responsable="E2">por producto, qué nodo está dentro y quién espera, con su marca.</Pendiente>
      <p className="suave">{mensajes.length} mensajes para mostrar</p>
    </section>
  );
}
