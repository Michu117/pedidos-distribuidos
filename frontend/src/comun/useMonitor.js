// Mensajes en vivo del monitor por WebSocket (/ws/monitor), con reconexión.
//
//   const { mensajes, conectado } = useMonitor();
//
// mensajes va en orden de llegada, con los últimos 5 000. Para mostrarlos se ordenan por
// (lamport, origen). Panel.jsx ya lo llama una vez y pasa los mensajes a sus cinco secciones.
import { useEffect, useState } from "react";
import { DATOS_EJEMPLO } from "./api.js";
import ejemplo from "./datos-ejemplo.json";

const LIMITE = 5000;
const REINTENTO_MAXIMO_MS = 10000;

export function useMonitor() {
  const [mensajes, setMensajes] = useState(DATOS_EJEMPLO ? ejemplo.mensajes : []);
  const [conectado, setConectado] = useState(DATOS_EJEMPLO);

  useEffect(() => {
    if (DATOS_EJEMPLO) return undefined;
    let socket;
    let temporizador;
    let intentos = 0;
    let cerrado = false;

    function conectar() {
      const protocolo = window.location.protocol === "https:" ? "wss" : "ws";
      socket = new WebSocket(`${protocolo}://${window.location.host}/ws/monitor`);
      socket.onopen = () => {
        intentos = 0;
        setConectado(true);
      };
      socket.onmessage = (evento) => {
        const mensaje = JSON.parse(evento.data);
        setMensajes((previos) => [...previos.slice(-(LIMITE - 1)), mensaje]);
      };
      socket.onclose = () => {
        if (cerrado) return;
        setConectado(false);
        temporizador = setTimeout(conectar, Math.min(1000 * 2 ** intentos++, REINTENTO_MAXIMO_MS));
      };
    }

    // En desarrollo React monta dos veces: la espera evita abrir una conexión de más
    temporizador = setTimeout(conectar, 0);
    return () => {
      cerrado = true;
      clearTimeout(temporizador);
      socket?.close();
    };
  }, []);

  return { mensajes, conectado };
}
