package ec.unl.tienda.monitor;

import ec.unl.tienda.comun.Bus;
import ec.unl.tienda.comun.Mensaje;
import ec.unl.tienda.comun.Tipos;
import ec.unl.tienda.comun.bus.MensajeJson;
import ec.unl.tienda.comun.web.ManejadorErrores;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class MonitorControllerTest {

    private final Bus bus = mock(Bus.class);
    private final EstadoNodos estados = new EstadoNodos();
    private final RegistroMensajes registro = new RegistroMensajes();

    private MockMvc mvc;

    @BeforeEach
    void preparar() {
        var controlador = new MonitorController(
            estados,
            registro,
            new ExportadorCsv(),
            bus
        );

        mvc = MockMvcBuilders
            .standaloneSetup(controlador)
            .setControllerAdvice(new ManejadorErrores())
            .build();
    }

    private void registrar(
            long marca, String correlacion, Instant recibido) {

        registro.registrar(
            MensajeObservado.desde(
                new Mensaje(
                    UUID.randomUUID(),
                    Tipos.RA_REQUEST,
                    1,
                    "pedidos-1",
                    "pedidos-2",
                    marca,
                    recibido.minusSeconds(1),
                    correlacion,
                    MensajeJson.arbol(Map.of())
                ),
                recibido
            )
        );
    }

    @Test
    void consultaLosDiezNodos() throws Exception {
        mvc.perform(get("/api/monitor/nodos"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasSize(10)))
            .andExpect(jsonPath("$[0].proceso").value("pedidos-1"))
            .andExpect(jsonPath("$[0].reloj").value(0));
    }

    @Test
    void publicaControlDeRed() throws Exception {
        mvc.perform(post("/api/monitor/fallas")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {
                  "proceso": "pedidos-2",
                  "tipo": "CTRL_RED",
                  "datos": {
                    "perdida": 0.2,
                    "retrasoMs": 500
                  }
                }
                """))
            .andExpect(status().isAccepted());

        verify(bus).enviarNodo(
            "pedidos-2",
            Tipos.CTRL_RED,
            null,
            Map.of("perdida", 0.2, "retrasoMs", 500L)
        );
    }

    @Test
    void admiteParametrosDeControlEnRaiz() throws Exception {
        mvc.perform(post("/api/monitor/fallas")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {
                  "proceso": "pedidos-1",
                  "tipo": "CTRL_RED",
                  "perdida": 0,
                  "retrasoMs": 0
                }
                """))
            .andExpect(status().isAccepted());

        verify(bus).enviarNodo(
            "pedidos-1",
            Tipos.CTRL_RED,
            null,
            Map.of("perdida", 0.0, "retrasoMs", 0L)
        );
    }

    @Test
    void activaValidadorTraidor() throws Exception {
        mvc.perform(post("/api/monitor/fallas")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {
                  "proceso": "validacion-3",
                  "tipo": "CTRL_TRAIDOR",
                  "datos": {"activo": true}
                }
                """))
            .andExpect(status().isAccepted());

        verify(bus).enviarNodo(
            "validacion-3",
            Tipos.CTRL_TRAIDOR,
            null,
            Map.of("activo", true)
        );
    }

    @Test
    void rechazaTraidorFueraDeValidacion() throws Exception {
        mvc.perform(post("/api/monitor/fallas")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {
                  "proceso": "pedidos-1",
                  "tipo": "CTRL_TRAIDOR",
                  "activo": true
                }
                """))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error")
                .value("PETICION_INVALIDA"));

        verifyNoInteractions(bus);
    }

    @Test
    void rechazaPerdidaFueraDeRango() throws Exception {
        mvc.perform(post("/api/monitor/fallas")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {
                  "proceso": "pedidos-2",
                  "tipo": "CTRL_RED",
                  "perdida": 1.5,
                  "retrasoMs": 500
                }
                """))
            .andExpect(status().isBadRequest());

        verifyNoInteractions(bus);
    }

    @Test
    void rechazaRetrasoNegativo() throws Exception {
        mvc.perform(post("/api/monitor/fallas")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {
                  "proceso": "pedidos-2",
                  "tipo": "CTRL_RED",
                  "perdida": 0.2,
                  "retrasoMs": -10
                }
                """))
            .andExpect(status().isBadRequest());

        verifyNoInteractions(bus);
    }

    @Test
    void rechazaProcesoDesconocido() throws Exception {
        mvc.perform(post("/api/monitor/fallas")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {
                  "proceso": "externo",
                  "tipo": "CTRL_RED",
                  "perdida": 0,
                  "retrasoMs": 0
                }
                """))
            .andExpect(status().isBadRequest());

        verifyNoInteractions(bus);
    }

    @Test
    void rechazaTipoDeControlDesconocido() throws Exception {
        mvc.perform(post("/api/monitor/fallas")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {
                  "proceso": "pedidos-1",
                  "tipo": "OTRO"
                }
                """))
            .andExpect(status().isBadRequest());

        verifyNoInteractions(bus);
    }

    @Test
    void rechazaActivoNoBooleano() throws Exception {
        mvc.perform(post("/api/monitor/fallas")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {
                  "proceso": "validacion-1",
                  "tipo": "CTRL_TRAIDOR",
                  "activo": "true"
                }
                """))
            .andExpect(status().isBadRequest());

        verifyNoInteractions(bus);
    }

    @Test
    void descargaCsv() throws Exception {
        mvc.perform(get("/api/monitor/exportar"))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith("text/csv"))
            .andExpect(header().string(
                "Content-Disposition",
                containsString("mensajes-monitor.csv")
            ))
            .andExpect(content().string(
                ExportadorCsv.CABECERA + "\r\n"
            ));
    }

    @Test
    void exportaPorCorrelacion() throws Exception {
        Instant ahora = Instant.now();

        registrar(10, "pedido-a", ahora);
        registrar(20, "pedido-b", ahora);

        mvc.perform(get("/api/monitor/exportar")
            .param("correlacion", "pedido-a"))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("pedido-a")))
            .andExpect(content().string(not(containsString("pedido-b"))));
    }

    @Test
    void exportaPorIntervaloTemporal() throws Exception {
        Instant inicio = Instant.parse("2026-12-30T18:00:00Z");

        registrar(10, "anterior", inicio);
        registrar(20, "incluido", inicio.plusSeconds(10));
        registrar(30, "posterior", inicio.plusSeconds(20));

        mvc.perform(get("/api/monitor/exportar")
            .param("desde", inicio.plusSeconds(5).toString())
            .param("hasta", inicio.plusSeconds(15).toString()))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("incluido")))
            .andExpect(content().string(not(containsString("anterior"))))
            .andExpect(content().string(not(containsString("posterior"))));
    }

    @Test
    void rechazaFechaInvalida() throws Exception {
        mvc.perform(get("/api/monitor/exportar")
            .param("desde", "fecha-invalida"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error")
                .value("PETICION_INVALIDA"));
    }

    @Test
    void rechazaIntervaloInvertido() throws Exception {
        mvc.perform(get("/api/monitor/exportar")
            .param("desde", "2026-12-30T19:00:00Z")
            .param("hasta", "2026-12-30T18:00:00Z"))
            .andExpect(status().isBadRequest());
    }
}
