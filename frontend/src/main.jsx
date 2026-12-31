import React from "react";
import ReactDOM from "react-dom/client";
import { BrowserRouter } from "react-router-dom";
import App from "./App.jsx";
import { Sesion } from "./comun/sesion.jsx";
import "./comun/estilos.css";

ReactDOM.createRoot(document.getElementById("root")).render(
  <React.StrictMode>
    <BrowserRouter>
      <Sesion>
        <App />
      </Sesion>
    </BrowserRouter>
  </React.StrictMode>
);
