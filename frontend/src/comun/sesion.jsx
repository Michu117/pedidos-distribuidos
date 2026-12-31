// Quién está dentro. La sesión de verdad es una cookie que la página no puede leer y que comprueba cada
// servicio; aquí solo se recuerda el nombre y el rol, para saber qué mostrar.
//
//   const { usuario, abrir, salir } = useSesion();   // usuario es null o { usuario, rol }
import { createContext, useCallback, useContext, useEffect, useMemo, useState } from "react";
import { alPerderSesion, DATOS_EJEMPLO, post } from "./api.js";

const GUARDADO = "tienda.usuario";
const Contexto = createContext(null);

export const useSesion = () => useContext(Contexto);

function recordado() {
  if (DATOS_EJEMPLO) return { usuario: "ejemplo", rol: "admin" };
  try {
    return JSON.parse(localStorage.getItem(GUARDADO));
  } catch {
    return null;
  }
}

function recordar(usuario) {
  try {
    if (usuario) localStorage.setItem(GUARDADO, JSON.stringify(usuario));
    else localStorage.removeItem(GUARDADO);
  } catch {
    // Sin almacenamiento se pide entrar otra vez al recargar
  }
}

export function Sesion({ children }) {
  const [usuario, setUsuario] = useState(recordado);

  const abrir = useCallback((datos) => {
    recordar(datos);
    setUsuario(datos);
  }, []);

  const salir = useCallback(async () => {
    await post("/usuarios/salir");
    abrir(null);
  }, [abrir]);

  // Un 401 de cualquier servicio: la sesión venció
  useEffect(() => alPerderSesion(() => abrir(null)), [abrir]);

  // Entrar o salir en una pestaña vale para las demás
  useEffect(() => {
    if (DATOS_EJEMPLO) return undefined;
    const cambio = (e) => (e.key === GUARDADO || e.key === null) && setUsuario(recordado());
    window.addEventListener("storage", cambio);
    return () => window.removeEventListener("storage", cambio);
  }, []);

  const valor = useMemo(() => ({ usuario, abrir, salir }), [usuario, abrir, salir]);
  return <Contexto.Provider value={valor}>{children}</Contexto.Provider>;
}
