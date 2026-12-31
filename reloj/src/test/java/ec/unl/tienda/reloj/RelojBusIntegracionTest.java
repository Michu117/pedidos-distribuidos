package ec.unl.tienda.reloj;

import ec.unl.tienda.comun.Mensaje;
import ec.unl.tienda.comun.Tipos;
import ec.unl.tienda.comun.Trazas;
import ec.unl.tienda.comun.bus.BusEnMemoria;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;

import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class RelojBusIntegracionTest {

    private final BusEnMemoria.Red red = new BusEnMemoria.Red();

    private final RelojLamportImpl relojA = new RelojLamportImpl();
    private final RelojLamportImpl relojB = new RelojLamportImpl();

    private final BlockingQueue<Mensaje> recibidos =
        new LinkedBlockingQueue<>();

    private BusEnMemoria a;
    private BusEnMemoria b;

    @BeforeEach
    void conectar() {
        a = red.nodo("pedidos-1", relojA);
        b = red.nodo("pedidos-2", relojB);

        b.escuchar(Tipos.RA_REQUEST, recibidos::add);
        b.escuchar(Tipos.LATIDO, recibidos::add);
        b.escuchar(Tipos.CTRL_RED, recibidos::add);
        b.escuchar(Tipos.PAGO_AUTORIZAR, recibidos::add);
    }

    @AfterEach
    void cerrar() {
        red.close();
    }

    private Mensaje siguiente() throws InterruptedException {
        Mensaje mensaje = recibidos.poll(2, TimeUnit.SECONDS);
        assertThat(mensaje).isNotNull();
        return mensaje;
    }

    @Test
    void envioYRecepcionActualizanLamport() throws Exception {
        a.enviarNodo(
            "pedidos-2", Tipos.RA_REQUEST, "c1", null
        );

        Mensaje mensaje = siguiente();

        assertThat(mensaje.lamport()).isEqualTo(1);
        assertThat(relojA.actual()).isEqualTo(1);
        assertThat(relojB.actual()).isEqualTo(2);
    }

    @Test
    void respuestaTieneMarcaSuperiorALaSolicitud() throws Exception {
        BlockingQueue<Mensaje> respuestas =
            new LinkedBlockingQueue<>();

        a.escuchar(Tipos.RA_REPLY, respuestas::add);

        b.escuchar(Tipos.RA_REQUEST, mensaje ->
            b.enviarNodo(
                mensaje.origen(),
                Tipos.RA_REPLY,
                mensaje.correlacion(),
                null
            )
        );

        a.enviarNodo(
            "pedidos-2", Tipos.RA_REQUEST, "c2", null
        );

        Mensaje solicitud = siguiente();
        Mensaje respuesta = respuestas.poll(2, TimeUnit.SECONDS);

        assertThat(respuesta).isNotNull();

        assertThat(respuesta.correlacion())
            .isEqualTo(solicitud.correlacion());

        assertThat(solicitud.lamport()).isEqualTo(1);
        assertThat(respuesta.lamport()).isEqualTo(3);

        assertThat(respuesta.lamport())
            .isGreaterThan(solicitud.lamport());

        assertThat(relojA.actual()).isEqualTo(4);
        assertThat(relojB.actual()).isEqualTo(3);
    }

    @Test
    void latidoSincronizaSinIncrementar() throws Exception {
        relojA.igualar(20);

        a.enviarNodo(
            "pedidos-2",
            Tipos.LATIDO,
            null,
            Map.of("coordinador", 1)
        );

        Mensaje latido = siguiente();

        assertThat(latido.lamport()).isEqualTo(20);
        assertThat(relojA.actual()).isEqualTo(20);
        assertThat(relojB.actual()).isEqualTo(20);
    }

    @Test
    void controlNoModificaLosRelojes() throws Exception {
        relojA.igualar(10);
        relojB.igualar(15);

        a.enviarNodo(
            "pedidos-2",
            Tipos.CTRL_RED,
            null,
            Map.of("perdida", 0, "retrasoMs", 0)
        );

        Mensaje control = siguiente();

        assertThat(control.lamport()).isZero();
        assertThat(relojA.actual()).isEqualTo(10);
        assertThat(relojB.actual()).isEqualTo(15);
        assertThat(red.mensajes()).isEmpty();
    }

    @Test
    void mensajePerdidoNoActualizaAlReceptor() throws Exception {
        a.fallos().configurar(1, 0);

        a.enviarNodo(
            "pedidos-2", Tipos.RA_REQUEST, "c5", null
        );

        assertThat(recibidos.poll(150, TimeUnit.MILLISECONDS))
            .isNull();

        assertThat(relojB.actual()).isZero();

        assertThat(red.mensajes(Tipos.RA_REQUEST)).isEmpty();

        assertThat(red.trazas(Trazas.MENSAJE_PERDIDO))
            .hasSize(1);

        // Un incremento por el intento de envio y otro por la traza.
        assertThat(relojA.actual()).isEqualTo(2);
    }

    @Test
    void mensajeRetrasadoConservaSuMarcaOriginal() throws Exception {
        a.fallos().configurar(0, 100);

        a.enviarNodo(
            "pedidos-2", Tipos.RA_REQUEST, "c6", null
        );

        relojA.igualar(50);
        relojB.igualar(20);

        Mensaje mensaje = siguiente();

        assertThat(mensaje.lamport()).isEqualTo(1);
        assertThat(relojA.actual()).isEqualTo(50);
        assertThat(relojB.actual()).isEqualTo(21);
    }

    @Test
    void nodoRecuperadoConservaSuReloj() throws Exception {
        relojB.igualar(10);

        red.caer("pedidos-2");

        a.enviarNodo(
            "pedidos-2", Tipos.RA_REQUEST, "perdido", null
        );

        assertThat(recibidos.poll(150, TimeUnit.MILLISECONDS))
            .isNull();

        assertThat(relojB.actual()).isEqualTo(10);

        red.volver("pedidos-2");

        a.enviarNodo(
            "pedidos-2", Tipos.RA_REQUEST, "recuperado", null
        );

        Mensaje mensaje = siguiente();

        assertThat(mensaje.correlacion()).isEqualTo("recuperado");
        assertThat(mensaje.lamport()).isEqualTo(2);
        assertThat(relojB.actual()).isEqualTo(11);
    }

    @Test
    void nodoReiniciadoSeSincronizaMedianteLatido() throws Exception {
        relojA.igualar(50);
        relojB.igualar(30);

        red.caer("pedidos-2");

        var relojNuevo = new RelojLamportImpl();

        red.reiniciar(
            "pedidos-2",
            relojNuevo,
            bus -> bus.escuchar(Tipos.LATIDO, recibidos::add)
        );

        assertThat(relojNuevo.actual()).isZero();

        a.enviarNodo(
            "pedidos-2",
            Tipos.LATIDO,
            null,
            Map.of("coordinador", 1)
        );

        Mensaje latido = siguiente();

        assertThat(latido.lamport()).isEqualTo(50);
        assertThat(relojNuevo.actual()).isEqualTo(50);
        assertThat(relojA.actual()).isEqualTo(50);

        assertThat(relojNuevo.evento()).isEqualTo(51);
    }

    @Test
    void perdidaDelVeintePorCientoRespetaLamport()
            throws Exception {

        try (var redPrueba = new BusEnMemoria.Red()) {

            var emisor = new RelojLamportImpl();
            var receptor = new RelojLamportImpl();

            double[] valores = {0.1, 0.3, 0.5, 0.7, 0.9};

            var indice =
                new java.util.concurrent.atomic.AtomicInteger();

            var fallos =
                new ec.unl.tienda.comun.bus.FallosDeRed(
                    () -> valores[indice.getAndIncrement()]
                );

            fallos.configurar(0.2, 0);

            var origen = redPrueba.nodo(
                "pedidos-1", emisor, fallos
            );

            var destino = redPrueba.nodo(
                "pedidos-2", receptor
            );

            BlockingQueue<Mensaje> entregados =
                new LinkedBlockingQueue<>();

            destino.escuchar(
                Tipos.RA_REQUEST, entregados::add
            );

            origen.enviarNodo(
                "pedidos-2",
                Tipos.RA_REQUEST,
                "intento-1",
                null
            );

            assertThat(
                entregados.poll(150, TimeUnit.MILLISECONDS)
            ).isNull();

            assertThat(receptor.actual()).isZero();
            assertThat(emisor.actual()).isEqualTo(2);

            long marcaAnterior = 0;

            for (int i = 2; i <= 5; i++) {

                origen.enviarNodo(
                    "pedidos-2",
                    Tipos.RA_REQUEST,
                    "intento-" + i,
                    null
                );

                Mensaje recibido =
                    entregados.poll(2, TimeUnit.SECONDS);

                assertThat(recibido).isNotNull();

                assertThat(recibido.correlacion())
                    .isEqualTo("intento-" + i);

                assertThat(recibido.lamport())
                    .isGreaterThan(marcaAnterior);

                assertThat(receptor.actual())
                    .isGreaterThan(recibido.lamport());

                marcaAnterior = recibido.lamport();
            }

            assertThat(indice.get()).isEqualTo(5);

            assertThat(
                redPrueba.mensajes(Tipos.RA_REQUEST)
            ).hasSize(4);

            assertThat(
                redPrueba.trazas(Trazas.MENSAJE_PERDIDO)
            ).hasSize(1);

            assertThat(entregados).isEmpty();

            assertThat(emisor.actual()).isEqualTo(6);
            assertThat(receptor.actual()).isEqualTo(7);
        }
    }
}
