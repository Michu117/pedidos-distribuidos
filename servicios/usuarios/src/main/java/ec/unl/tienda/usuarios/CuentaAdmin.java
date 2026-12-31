package ec.unl.tienda.usuarios;

import ec.unl.tienda.comun.web.Usuario;
import ec.unl.tienda.usuarios.UsuarioRepositorio.Cuenta;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

/**
 * Al arrancar deja lista la cuenta de ADMIN_USUARIO con la clave de ADMIN_CLAVE. Por la pagina solo
 * se crean clientes. Para cambiar la clave se cambia la variable y se reinicia el servicio.
 */
@Component
class CuentaAdmin {

    private static final Logger log = LoggerFactory.getLogger(CuentaAdmin.class);
    private static final long REINTENTO_MS = 2000;

    private final UsuarioRepositorio usuarios;
    private final Cuenta cuenta;

    CuentaAdmin(UsuarioRepositorio usuarios, @Value("${ADMIN_USUARIO}") String nombre,
                @Value("${ADMIN_CLAVE}") String clave) {
        this.usuarios = usuarios;
        String normalizado = Claves.normalizar(nombre);
        if (!Claves.nombreValido(normalizado) || !Claves.claveValida(clave)) {
            throw new IllegalArgumentException("ADMIN_USUARIO o ADMIN_CLAVE no cumplen las reglas: "
                    + Claves.REGLA_NOMBRE + ". " + Claves.REGLA_CLAVE);
        }
        this.cuenta = new Cuenta(normalizado, Claves.cifrar(clave), Usuario.ADMIN);
    }

    /** La base puede tardar mas que este servicio en arrancar. */
    @EventListener(ApplicationReadyEvent.class)
    void preparar() {
        Thread.ofVirtual().name("cuenta-admin").start(() -> {
            while (true) {
                try {
                    usuarios.fijar(cuenta);
                    log.info("Cuenta de administrador lista: {}", cuenta.nombre());
                    return;
                } catch (DataAccessException e) {
                    log.warn("La base todavia no responde: {}", e.getMessage());
                }
                try {
                    Thread.sleep(REINTENTO_MS);
                } catch (InterruptedException e) {
                    return;
                }
            }
        });
    }
}
