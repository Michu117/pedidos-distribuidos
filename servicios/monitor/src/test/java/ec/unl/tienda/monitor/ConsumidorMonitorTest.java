package ec.unl.tienda.monitor;

import com.rabbitmq.client.Channel;

import ec.unl.tienda.comun.Mensaje;
import ec.unl.tienda.comun.Tipos;
import ec.unl.tienda.comun.bus.MensajeJson;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ConsumidorMonitorTest {

    private final RegistroMensajes registro =
        new RegistroMensajes();

    private final EstadoNodos estados =
        new EstadoNodos();

    private final MonitorWebSocket webSocket =
        mock(MonitorWebSocket.class);

    private final ConsumidorMonitor consumidor =
        new ConsumidorMonitor(
            registro, estados, webSocket
        );

    private Mensaje original() {
        return new Mensaje(
            UUID.randomUUID(),
            Tipos.LATIDO,
            1,
            "pedidos-2",
            "pedidos-todos",
            42,
            Instant.parse("2026-12-30T18:00:00Z"),
            null,
            MensajeJson.arbol(Map.of("coordinador", 4))
        );
    }

    private Message entrega(byte[] contenido) {
        var propiedades = new MessageProperties();
        propiedades.setDeliveryTag(7L);

        return new Message(contenido, propiedades);
    }

    @Test
    void conservaMensajeOriginal() {
        var mensaje = original();

        consumidor.procesar(
            MensajeJson.escribir(mensaje)
        );

        var observado = registro.listar().getFirst();

        assertThat(observado.id())
            .isEqualTo(mensaje.id());

        assertThat(observado.lamport()).isEqualTo(42);

        assertThat(observado.fechaHora())
            .isEqualTo(mensaje.fechaHora());

        assertThat(observado.datos())
            .isEqualTo(mensaje.datos());
    }

    @Test
    void agregaHoraDeRecepcion() {
        Instant antes = Instant.now();

        consumidor.procesar(
            MensajeJson.escribir(original())
        );

        Instant despues = Instant.now();

        assertThat(registro.listar().getFirst().recibidoEn())
            .isBetween(antes, despues);
    }

    @Test
    void actualizaEstadoDelNodo() {
        consumidor.procesar(
            MensajeJson.escribir(original())
        );

        var nodo = estados.listar().stream()
            .filter(n -> n.proceso().equals("pedidos-2"))
            .findFirst()
            .orElseThrow();

        assertThat(nodo.estado()).isEqualTo("vivo");
        assertThat(nodo.reloj()).isEqualTo(42);
        assertThat(nodo.coordinador()).isEqualTo(4);
    }

    @Test
    void publicaMensajeObservadoPorWebSocket() {
        consumidor.procesar(
            MensajeJson.escribir(original())
        );

        verify(webSocket).publicar(
            registro.listar().getFirst()
        );
    }

    @Test
    void confirmaMensajeProcesado() throws Exception {
        Channel canal = mock(Channel.class);

        consumidor.alLlegar(
            entrega(MensajeJson.escribir(original())),
            canal
        );

        verify(canal).basicAck(7L, false);

        assertThat(registro.cantidad()).isEqualTo(1);
    }

    @Test
    void rechazaMensajeIlegible() throws Exception {
        Channel canal = mock(Channel.class);

        consumidor.alLlegar(
            entrega("no-es-json".getBytes()),
            canal
        );

        verify(canal).basicReject(7L, false);
        verify(canal, never()).basicAck(anyLong(), anyBoolean());

        assertThat(registro.cantidad()).isZero();

        verifyNoInteractions(webSocket);
    }
}
