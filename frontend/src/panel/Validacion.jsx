// E4: por pedido, el voto de cada validador, los reenvíos y la decisión.
import Pendiente from "../comun/Pendiente.jsx";

export default function Validacion({ mensajes }) {
  return (
    <section className="tarjeta">
      <h2>Validación</h2>
      <Pendiente responsable="E4">por pedido, el voto de cada validador, los reenvíos y la decisión.</Pendiente>
      <p className="suave">{mensajes.length} mensajes para mostrar</p>
    </section>
  );
}
