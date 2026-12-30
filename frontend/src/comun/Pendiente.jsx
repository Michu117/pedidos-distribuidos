// Aviso de una parte que todavía no se hace. Se borra al reemplazar la pantalla.
export default function Pendiente({ responsable, children }) {
  return (
    <p className="pendiente">
      <strong>Por hacer ({responsable}):</strong> {children}
    </p>
  );
}
