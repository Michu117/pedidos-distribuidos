// E4: controles de pérdida, retraso y traidor.
import Pendiente from "../comun/Pendiente.jsx";

export default function Fallas({ mensajes }) {
  return (
    <section className="tarjeta">
      <h2>Fallas</h2>
      <Pendiente responsable="E4">controles de pérdida, retraso y traidor.</Pendiente>
      <p className="suave">{mensajes.length} mensajes para mostrar</p>
    </section>
  );
}
