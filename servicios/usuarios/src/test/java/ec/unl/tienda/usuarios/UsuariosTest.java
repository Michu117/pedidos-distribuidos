package ec.unl.tienda.usuarios;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import ec.unl.tienda.comun.bus.BusEnMemoria;
import ec.unl.tienda.comun.provisional.RelojProvisional;
import ec.unl.tienda.comun.web.FirmaSesion;
import ec.unl.tienda.comun.web.Usuario;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.MountableFile;

/** Usuarios con un PostgreSQL real y la tabla de infra/postgres/usuarios.sql. Se omite sin Docker. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {"PROCESO=usuarios", "INTERNAL_TOKEN=token",
        "SESION_CLAVE=clave-de-prueba-de-al-menos-32-caracteres", "ADMIN_USUARIO=Jefe", "ADMIN_CLAVE=clave-del-jefe",
        "RABBIT_HOST=ninguno", "RABBIT_USER=u", "RABBIT_PASS=p"})
@AutoConfigureMockMvc
class UsuariosTest {

    @Container
    private static final PostgreSQLContainer<?> BASE = new PostgreSQLContainer<>("postgres:16-alpine")
            .withCopyFileToContainer(MountableFile.forHostPath("../../infra/postgres/usuarios.sql"),
                    "/docker-entrypoint-initdb.d/usuarios.sql");

    @DynamicPropertySource
    static void base(DynamicPropertyRegistry propiedades) {
        propiedades.add("DB_URL", BASE::getJdbcUrl);
        propiedades.add("DB_USER", BASE::getUsername);
        propiedades.add("DB_PASS", BASE::getPassword);
    }

    @TestConfiguration
    static class EnMemoria {

        @Bean
        BusEnMemoria bus() {
            return new BusEnMemoria.Red().nodo("usuarios", new RelojProvisional());
        }
    }

    @Autowired
    private MockMvc web;
    @Autowired
    private ObjectMapper json;
    @Autowired
    private JdbcClient sql;
    @Autowired
    private FirmaSesion firma;

    private ResultActions enviar(String ruta, String usuario, String clave) throws Exception {
        return web.perform(post("/api/usuarios/" + ruta).header("X-Internal-Token", "token")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("usuario", usuario, "clave", clave))));
    }

    @Test
    void registraYDejaDentro() throws Exception {
        Cookie sesion = enviar("registro", " Ana ", "clave-de-ana").andExpect(status().isCreated())
                .andExpect(jsonPath("$.usuario").value("ana")).andExpect(jsonPath("$.rol").value("cliente"))
                .andExpect(cookie().httpOnly("sesion", true)).andExpect(cookie().attribute("sesion", "SameSite", "Strict"))
                .andReturn().getResponse().getCookie("sesion");
        assertThat(firma.leer(sesion.getValue(), Instant.now())).contains(new Usuario("ana", "cliente"));
        String guardada = sql.sql("SELECT clave_hash FROM usuarios WHERE nombre = 'ana'").query(String.class).single();
        assertThat(guardada).startsWith("$2").doesNotContain("clave-de-ana");
        enviar("entrar", "ANA", "clave-de-ana").andExpect(status().isOk()).andExpect(jsonPath("$.usuario").value("ana"));
    }

    @Test
    void elMismoUsuarioNoSeRegistraDosVeces() throws Exception {
        enviar("registro", "luis", "clave-de-luis").andExpect(status().isCreated());
        enviar("registro", "Luis", "otra-clave-larga").andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("USUARIO_EN_USO")).andExpect(cookie().doesNotExist("sesion"));
        enviar("entrar", "luis", "otra-clave-larga").andExpect(status().isUnauthorized());
    }

    @Test
    void noDiceSiFallaElUsuarioOLaClave() throws Exception {
        enviar("registro", "eva", "clave-de-eva").andExpect(status().isCreated());
        String sinClave = enviar("entrar", "eva", "clave-errada").andExpect(status().isUnauthorized())
                .andExpect(cookie().doesNotExist("sesion")).andReturn().getResponse().getContentAsString();
        String sinUsuario = enviar("entrar", "nadie", "clave-errada").andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();
        assertThat(sinClave).isEqualTo(sinUsuario).contains("CREDENCIALES_INVALIDAS");
        enviar("entrar", "eva", "").andExpect(status().isUnauthorized());
        enviar("entrar", "eva", "x".repeat(100)).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @CsvSource({"ab,clave-larga", "con espacio,clave-larga", "<b>ana</b>,clave-larga", "'',clave-larga", "pepe,corta"})
    void rechazaDatosQueNoCumplenLasReglas(String usuario, String clave) throws Exception {
        enviar("registro", usuario, clave).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("PETICION_INVALIDA"));
    }

    @Test
    void rechazaUnaClaveQueBcryptCortaria() throws Exception {
        enviar("registro", "larga", "ñ".repeat(37)).andExpect(status().isBadRequest());
        enviar("registro", "justa", "ñ".repeat(36)).andExpect(status().isCreated());
    }

    @Test
    void elRegistroNuncaCreaAdministradores() throws Exception {
        web.perform(post("/api/usuarios/registro").header("X-Internal-Token", "token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"usuario\":\"mallory\",\"clave\":\"clave-larga\",\"rol\":\"admin\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.rol").value("cliente"));
    }

    @Test
    void laCuentaDeAdministradorSaleDeLasVariables() throws Exception {
        for (int i = 0; i < 100 && sql.sql("SELECT count(*) FROM usuarios WHERE nombre = 'jefe'")
                .query(Integer.class).single() == 0; i++) {
            Thread.sleep(50);
        }
        enviar("entrar", "jefe", "clave-del-jefe").andExpect(status().isOk()).andExpect(jsonPath("$.rol").value("admin"));
        enviar("registro", "jefe", "clave-robada").andExpect(status().isConflict());
    }

    @Test
    void salirBorraLaCookie() throws Exception {
        web.perform(post("/api/usuarios/salir").header("X-Internal-Token", "token"))
                .andExpect(status().isNoContent()).andExpect(cookie().maxAge("sesion", 0));
    }
}
