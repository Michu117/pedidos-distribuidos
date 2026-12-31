// Entrar o crear una cuenta. Después vuelve a la página de la que se venía.
import { useState } from "react";
import { Navigate, useLocation } from "react-router-dom";
import { post } from "../comun/api.js";
import { useSesion } from "../comun/sesion.jsx";
import "./usuarios.css";

export default function Entrar() {
  const { usuario, abrir } = useSesion();
  const { state } = useLocation();
  const [nueva, setNueva] = useState(false);
  const [error, setError] = useState(null);
  const [ocupado, setOcupado] = useState(false);

  if (usuario) return <Navigate to={state?.desde ?? "/tienda"} replace />;

  async function enviar(e) {
    e.preventDefault();
    const datos = Object.fromEntries(new FormData(e.currentTarget));
    setOcupado(true);
    setError(null);
    try {
      abrir(await post(nueva ? "/usuarios/registro" : "/usuarios/entrar", datos));
    } catch (fallo) {
      setError(fallo.message);
      setOcupado(false);
    }
  }

  function cambiar() {
    setNueva(!nueva);
    setError(null);
  }

  return (
    <section className="tarjeta acceso">
      <h1>{nueva ? "Crear cuenta" : "Entrar"}</h1>
      <form onSubmit={enviar}>
        <label>
          Usuario
          <input name="usuario" autoComplete="username" autoCapitalize="none" spellCheck="false" required
            minLength={nueva ? 3 : undefined} maxLength={30} />
        </label>
        <label>
          Contraseña
          <input name="clave" type="password" autoComplete={nueva ? "new-password" : "current-password"} required
            minLength={nueva ? 8 : undefined} maxLength={72} aria-describedby={nueva ? "regla-clave" : undefined} />
        </label>
        {nueva && <p id="regla-clave" className="suave">Al menos 8 caracteres.</p>}
        {error && <p role="alert" className="aviso error">{error}</p>}
        <button className="boton" disabled={ocupado}>{nueva ? "Crear cuenta" : "Entrar"}</button>
      </form>
      <p>
        {nueva ? "¿Ya tienes cuenta?" : "¿Es tu primera compra?"}{" "}
        <button type="button" className="enlace" onClick={cambiar}>{nueva ? "Entrar" : "Crear cuenta"}</button>
      </p>
    </section>
  );
}
