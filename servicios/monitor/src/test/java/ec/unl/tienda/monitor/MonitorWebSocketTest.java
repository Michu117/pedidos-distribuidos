package ec.unl.tienda.monitor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import ec.unl.tienda.comun.Mensaje;
import ec.unl.tienda.comun.Tipos;
import ec.unl.tienda.comun.bus.MensajeJson;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class MonitorWebSocketTest {

    private final ObjectMapper json = new ObjectMapper()
        .registerModule(new JavaTimeModule())
        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    private final MonitorWebSocket monitor =
        new MonitorWebSocket(json);

    private WebSocketSession sesion(String id) {
        WebSocketSession sesion = mock(WebSocketSession.class);

        when(sesion.getId()).thenReturn(id);
        when(sesion.isOpen()).thenReturn(true);

        return sesion;
    }

    private MensajeObservado mensaje() {
        return MensajeObservado.desde(
            new Mensaje(
                UUID.randomUUID(),
                Tipos.RA_REQUEST,
                1,
                "pedidos-1",
                "pedidos-2",
                42,
                Instant.parse("2026-12-30T18:00:00Z"),
                "pedido-a",
                MensajeJson.arbol(
                    Map.of("recurso", "inventario")
                )
            ),
            Instant.parse("2026-12-30T18:00:01Z")
        );
    }

    @Test
    void publicaMensajeAlClienteConectado() throws Exception {
        var cliente = sesion("cliente-1");

        monitor.afterConnectionEstablished(cliente);
        monitor.publicar(mensaje());

        verify(cliente).sendMessage(any());
    }

    @Test
    void conservaCamposDelMensajeOriginal() throws Exception {
        var cliente = sesion("cliente-1");
        var original = mensaje();

        monitor.afterConnectionEstablished(cliente);
        monitor.publicar(original);

        var captor =
            ArgumentCaptor.forClass(WebSocketMessage.class);

        verify(cliente).sendMessage(captor.capture());

        var recibido = json.readTree(
            captor.getValue().getPayload().toString()
        );

        assertThat(recibido.path("id").asText())
            .isEqualTo(original.id().toString());

        assertThat(recibido.path("lamport").asLong())
            .isEqualTo(42);

        assertThat(recibido.path("origen").asText())
            .isEqualTo("pedidos-1");

        assertThat(recibido.path("destino").asText())
            .isEqualTo("pedidos-2");

        assertThat(recibido.path("tipo").asText())
            .isEqualTo(Tipos.RA_REQUEST);

        assertThat(recibido.path("correlacion").asText())
            .isEqualTo("pedido-a");

        assertThat(recibido.path("fechaHora").asText())
            .isEqualTo("2026-12-30T18:00:00Z");

        assertThat(recibido.path("recibidoEn").asText())
            .isEqualTo("2026-12-30T18:00:01Z");

        assertThat(recibido.path("datos").path("recurso").asText())
            .isEqualTo("inventario");
    }

    @Test
    void distribuyeMensajeATodosLosClientes() throws Exception {
        var primero = sesion("cliente-1");
        var segundo = sesion("cliente-2");
        var tercero = sesion("cliente-3");

        monitor.afterConnectionEstablished(primero);
        monitor.afterConnectionEstablished(segundo);
        monitor.afterConnectionEstablished(tercero);

        monitor.publicar(mensaje());

        verify(primero).sendMessage(any());
        verify(segundo).sendMessage(any());
        verify(tercero).sendMessage(any());
    }

    @Test
    void eliminaClienteDesconectado() throws Exception {
        var cliente = sesion("cliente-1");

        monitor.afterConnectionEstablished(cliente);

        monitor.afterConnectionClosed(
            cliente, CloseStatus.NORMAL
        );

        monitor.publicar(mensaje());

        verify(cliente, never()).sendMessage(any());
    }

    @Test
    void ignoraSesionCerrada() throws Exception {
        var cliente = sesion("cliente-1");

        monitor.afterConnectionEstablished(cliente);

        when(cliente.isOpen()).thenReturn(false);

        monitor.publicar(mensaje());

        verify(cliente, never()).sendMessage(any());
    }

    @Test
    void falloDeUnClienteNoAfectaALosDemas() throws Exception {
        var defectuoso = sesion("cliente-1");
        var operativo = sesion("cliente-2");

        doThrow(new IOException("Fallo simulado"))
            .when(defectuoso).sendMessage(any());

        monitor.afterConnectionEstablished(defectuoso);
        monitor.afterConnectionEstablished(operativo);

        monitor.publicar(mensaje());
        monitor.publicar(mensaje());

        verify(defectuoso, times(1)).sendMessage(any());
        verify(operativo, times(2)).sendMessage(any());
    }

    @Test
    void eliminaSesionConErrorDeTransporte() throws Exception {
        var cliente = sesion("cliente-1");

        monitor.afterConnectionEstablished(cliente);

        monitor.handleTransportError(
            cliente, new IOException("Conexion perdida")
        );

        monitor.publicar(mensaje());

        verify(cliente).close(CloseStatus.SERVER_ERROR);
        verify(cliente, never()).sendMessage(any());
    }

    @Test
    void admitePublicacionSinClientes() {
        monitor.publicar(mensaje());
    }
}
