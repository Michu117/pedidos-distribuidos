// Menu y rutas. Cada pantalla vive en la carpeta de su responsable.
import { Navigate, NavLink, Route, Routes } from "react-router-dom";
import { DATOS_EJEMPLO } from "./comun/api.js";
import Tienda from "./tienda/Tienda.jsx";
import Pedidos from "./pedidos/Pedidos.jsx";
import Panel from "./panel/Panel.jsx";

export default function App() {
  return (
    <>
      <header className="barra">
        <span className="marca">Tienda distribuida</span>
        <nav className="menu" aria-label="Principal">
          <NavLink to="/tienda">Tienda</NavLink>
          <NavLink to="/pedidos">Pedidos</NavLink>
          <NavLink to="/panel">Panel</NavLink>
        </nav>
      </header>
      {DATOS_EJEMPLO && (
        <p className="aviso-ejemplo">Datos de ejemplo: esta página no habla con los servicios.</p>
      )}
      <main className="contenido">
        <Routes>
          <Route path="/tienda" element={<Tienda />} />
          <Route path="/pedidos" element={<Pedidos />} />
          <Route path="/panel" element={<Panel />} />
          <Route path="*" element={<Navigate to="/tienda" replace />} />
        </Routes>
      </main>
    </>
  );
}
