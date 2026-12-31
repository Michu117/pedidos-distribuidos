// Menu y rutas. Cada pantalla vive en la carpeta de su responsable.
import { useState } from "react";
import { Navigate, NavLink, Route, Routes, useLocation } from "react-router-dom";
import { DATOS_EJEMPLO } from "./comun/api.js";
import { useSesion } from "./comun/sesion.jsx";
import Tienda from "./tienda/Tienda.jsx";
import Pedidos from "./pedidos/Pedidos.jsx";
import Panel from "./panel/Panel.jsx";
import Entrar from "./usuarios/Entrar.jsx";

export default function App() {
  const { usuario } = useSesion();
  return (
    <>
      <header className="barra">
        <span className="marca">Tienda distribuida</span>
        <nav className="menu" aria-label="Principal">
          <NavLink to="/tienda">Tienda</NavLink>
          {usuario && <NavLink to="/pedidos">Pedidos</NavLink>}
          {usuario?.rol === "admin" && <NavLink to="/panel">Panel</NavLink>}
        </nav>
        <Cuenta />
      </header>
      {DATOS_EJEMPLO && (
        <p className="aviso-ejemplo">Datos de ejemplo: esta página no habla con los servicios.</p>
      )}
      <main className="contenido">
        <Routes>
          <Route path="/tienda" element={<Tienda />} />
          <Route path="/entrar" element={<Entrar />} />
          <Route path="/pedidos" element={<Privada><Pedidos /></Privada>} />
          <Route path="/panel" element={<Privada admin><Panel /></Privada>} />
          <Route path="*" element={<Navigate to="/tienda" replace />} />
        </Routes>
      </main>
    </>
  );
}

function Cuenta() {
  const { usuario, salir } = useSesion();
  const [error, setError] = useState(null);
  if (DATOS_EJEMPLO) return null;
  if (!usuario) return <nav className="menu cuenta" aria-label="Cuenta"><NavLink to="/entrar">Entrar</NavLink></nav>;
  return (
    <div className="cuenta">
      {error && <span role="alert">{error}</span>}
      <span>{usuario.usuario}</span>
      <button type="button" onClick={() => salir().catch(() => setError("No se pudo salir"))}>Salir</button>
    </div>
  );
}

// Solo decide qué mostrar: quien protege los datos es cada servicio
function Privada({ admin = false, children }) {
  const { usuario } = useSesion();
  const { pathname } = useLocation();
  if (!usuario) return <Navigate to="/entrar" state={{ desde: pathname }} replace />;
  if (admin && usuario.rol !== "admin") return <p className="aviso">El panel es solo para administradores.</p>;
  return children;
}
