// Coloca las cinco secciones. Abre una sola conexión con el monitor y les pasa los mensajes:
// cada sección recibe { mensajes } y filtra los que necesita.
import { DATOS_EJEMPLO } from "../comun/api.js";
import { useMonitor } from "../comun/useMonitor.js";
import Coordinador from "./Coordinador.jsx";
import Fallas from "./Fallas.jsx";
import Mensajes from "./Mensajes.jsx";
import SeccionCritica from "./SeccionCritica.jsx";
import Validacion from "./Validacion.jsx";

export default function Panel() {
  const { mensajes, conectado } = useMonitor();
  let estado = "Sin conexión con el monitor, reintentando";
  if (DATOS_EJEMPLO) estado = `${mensajes.length} mensajes de ejemplo`;
  else if (conectado) estado = `Monitor conectado, ${mensajes.length} mensajes`;

  return (
    <>
      <h1>Panel del sistema</h1>
      <p role="status" className="suave">
        {estado}
      </p>
      <div className="secciones">
        <Coordinador mensajes={mensajes} />
        <SeccionCritica mensajes={mensajes} />
        <Validacion mensajes={mensajes} />
        <Fallas mensajes={mensajes} />
        <Mensajes mensajes={mensajes} />
      </div>
    </>
  );
}
