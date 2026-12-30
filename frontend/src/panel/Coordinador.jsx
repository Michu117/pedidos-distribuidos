// E3: los cuatro nodos, cuáles están vivos, quién coordina y las últimas elecciones.
import Pendiente from "../comun/Pendiente.jsx";

export default function Coordinador({ mensajes }) {
  return (
    <section className="tarjeta">
      <h2>Coordinador</h2>
      <Pendiente responsable="E3">los cuatro nodos, cuáles están vivos, quién coordina y las últimas elecciones.</Pendiente>
      <p className="suave">{mensajes.length} mensajes para mostrar</p>
    </section>
  );
}
