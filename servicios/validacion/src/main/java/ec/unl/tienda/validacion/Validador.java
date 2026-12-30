package ec.unl.tienda.validacion;

import ec.unl.tienda.comun.Bus;
import ec.unl.tienda.comun.Mensaje;
import ec.unl.tienda.comun.Tipos;
import ec.unl.tienda.comun.Trazas;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Un validador: recibe y envia los mensajes de OM(1), controla el tiempo de cada ronda y publica las
 * trazas. Las cuentas del algoritmo estan en {@link GeneralesBizantinos}, con un objeto por pedido.
 *
 * <pre>
 * VALIDACION_SOLICITAR -> voto propio, OM_VALOR a los otros tres          (ronda 1)
 * llegan los tres valores, o pasa el tiempo -> OM_REENVIO a los otros dos (ronda 2)
 * llegan los seis reenvios, o pasa el tiempo -> VALIDACION_DECIDIDA
 * </pre>
 */
public class Validador implements AutoCloseable {

    static final int TOTAL = 4;

    private static final Logger log = LoggerFactory.getLogger(Validador.class);
    private static final String PREFIJO = "validacion-";
    private static final Duration GUARDAR = Duration.ofMinutes(10);

    private enum Fase { SIN_SOLICITUD, RONDA_1, RONDA_2, DECIDIDO }

    /** Lo que se sabe de un pedido. Todo se lee y se cambia con synchronized (acuerdo). */
    private static final class Acuerdo {
        final String pedido;
        final GeneralesBizantinos generales;
        final long creado = System.nanoTime();
        /** Quien pidio la validacion. Puede haber dos si otro nodo retomo el pedido. */
        final Set<String> solicitantes = new LinkedHashSet<>();
        Fase fase = Fase.SIN_SOLICITUD;
        long inicio;
        ScheduledFuture<?> plazo;
        Map<String, Object> respuesta;

        Acuerdo(String pedido, GeneralesBizantinos generales) {
            this.pedido = pedido;
            this.generales = generales;
        }
    }

    private final Bus bus;
    private final int yo;
    private final List<Integer> otros;
    private final Traidor traidor;
    private final Duration ronda;
    private final Map<String, Acuerdo> acuerdos = new ConcurrentHashMap<>();
    private final ScheduledExecutorService reloj = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().daemon().name("rondas").factory());

    public Validador(Bus bus, int yo, Traidor traidor, Duration ronda) {
        this.bus = bus;
        this.yo = yo;
        this.otros = IntStream.rangeClosed(1, TOTAL).filter(i -> i != yo).boxed().toList();
        this.traidor = traidor;
        this.ronda = ronda;
        bus.escuchar(Tipos.VALIDACION_SOLICITAR, this::alSolicitar);
        bus.escuchar(Tipos.OM_VALOR, this::alLlegarValor);
        bus.escuchar(Tipos.OM_REENVIO, this::alLlegarReenvio);
        bus.escuchar(Tipos.CTRL_TRAIDOR, m -> {
            traidor.activar(m.datos().path("activo").asBoolean());
            log.info("Traidor: {}", traidor.activo());
        });
        reloj.scheduleWithFixedDelay(this::olvidarViejos, 1, 1, TimeUnit.MINUTES);
    }

    private void alSolicitar(Mensaje m) {
        if (m.correlacion() == null) {
            log.warn("Solicitud sin pedido, de {}", m.origen());
            return;
        }
        Acuerdo a = acuerdo(m.correlacion());
        synchronized (a) {
            if (a.fase == Fase.DECIDIDO) {
                // Repetida: se contesta lo mismo, sin volver a correr el algoritmo
                bus.enviarNegocio(m.origen(), Tipos.VALIDACION_DECIDIDA, a.pedido, a.respuesta);
                return;
            }
            a.solicitantes.add(m.origen());
            if (a.fase != Fase.SIN_SOLICITUD) {
                return;
            }
            a.inicio = System.nanoTime();
            a.fase = Fase.RONDA_1;
            String voto = Voto.calcular(m.datos());
            a.generales.votar(voto);
            bus.traza(Trazas.VOTO, a.pedido, new Trazas.Voto(yo, voto, 1, traidor.activo()));
            enviar(Tipos.OM_VALOR, a, yo, voto, otros);
            a.plazo = programar(a, Fase.RONDA_1);
            avanzar(a);
        }
    }

    private void alLlegarValor(Mensaje m) {
        int general = m.datos().path("general").asInt();
        String valor = m.datos().path("valor").asText();
        // En la ronda 1 cada general habla solo por si mismo
        if (m.correlacion() == null || general != numero(m.origen()) || !otros.contains(general) || !valido(valor)) {
            log.warn("OM_VALOR ignorado, de {}: {}", m.origen(), m.datos());
            return;
        }
        Acuerdo a = acuerdo(m.correlacion());
        synchronized (a) {
            // Fuera de su ronda ya no cuenta: los demas pueden no haberlo recibido
            if (a.fase == Fase.SIN_SOLICITUD || a.fase == Fase.RONDA_1) {
                a.generales.recibirValor(general, valor);
                avanzar(a);
            }
        }
    }

    private void alLlegarReenvio(Mensaje m) {
        int teniente = numero(m.origen());
        int general = m.datos().path("general").asInt();
        String valor = m.datos().path("valor").asText();
        if (m.correlacion() == null || !otros.contains(teniente) || !otros.contains(general)
                || teniente == general || !valido(valor)) {
            log.warn("OM_REENVIO ignorado, de {}: {}", m.origen(), m.datos());
            return;
        }
        Acuerdo a = acuerdo(m.correlacion());
        synchronized (a) {
            if (a.fase != Fase.DECIDIDO) {
                a.generales.recibirReenvio(teniente, general, valor);
                avanzar(a);
            }
        }
    }

    /** Pasa de ronda en cuanto llego todo. */
    private void avanzar(Acuerdo a) {
        if (a.fase == Fase.RONDA_1 && a.generales.ronda1Completa()) {
            empezarRonda2(a);
        }
        if (a.fase == Fase.RONDA_2 && a.generales.ronda2Completa()) {
            decidir(a);
        }
    }

    private void empezarRonda2(Acuerdo a) {
        a.plazo.cancel(false);
        a.fase = Fase.RONDA_2;
        for (int general : otros) {
            String valor = a.generales.valorDirecto(general);
            if (valor != null) {
                enviar(Tipos.OM_REENVIO, a, general, valor, otros.stream().filter(i -> i != general).toList());
            }
        }
        a.plazo = programar(a, Fase.RONDA_2);
    }

    private void decidir(Acuerdo a) {
        a.plazo.cancel(false);
        a.fase = Fase.DECIDIDO;
        Map<String, String> votos = new TreeMap<>();
        for (int general = 1; general <= TOTAL; general++) {
            String valor = a.generales.acuerdo(general);
            votos.put(String.valueOf(general), valor);
            if (general != yo) {
                bus.traza(Trazas.VOTO, a.pedido, new Trazas.Voto(general, valor, 2, traidor.activo()));
            }
        }
        String decision = a.generales.decidir();
        long duracionMs = Duration.ofNanos(System.nanoTime() - a.inicio).toMillis();
        a.respuesta = Map.of("decision", decision, "votos", votos);
        bus.traza(Trazas.DECISION, a.pedido, new Trazas.Decision(decision, votos, duracionMs));
        for (String solicitante : a.solicitantes) {
            bus.enviarNegocio(solicitante, Tipos.VALIDACION_DECIDIDA, a.pedido, a.respuesta);
        }
    }

    /** Si se acaba el tiempo de la ronda, se sigue con lo que haya llegado. */
    private ScheduledFuture<?> programar(Acuerdo a, Fase fase) {
        return reloj.schedule(() -> {
            try {
                synchronized (a) {
                    if (a.fase != fase) {
                        return;
                    }
                    log.info("Pedido {}: termino el tiempo de {}", a.pedido, fase);
                    if (fase == Fase.RONDA_1) {
                        empezarRonda2(a);
                        avanzar(a);
                    } else {
                        decidir(a);
                    }
                }
            } catch (RuntimeException e) {
                log.error("Pedido {}: fallo al cerrar {}", a.pedido, fase, e);
            }
        }, ronda.toMillis(), TimeUnit.MILLISECONDS);
    }

    private void enviar(String tipo, Acuerdo a, int general, String valor, List<Integer> destinos) {
        for (int i = 0; i < destinos.size(); i++) {
            bus.enviarNodo(PREFIJO + destinos.get(i), tipo, a.pedido,
                    Map.of("general", general, "valor", traidor.decir(i, valor)));
        }
    }

    /** Un mensaje puede llegar antes que la solicitud: el pedido se crea con lo primero que llegue. */
    private Acuerdo acuerdo(String pedido) {
        return acuerdos.computeIfAbsent(pedido, p -> new Acuerdo(p, new GeneralesBizantinos(yo, TOTAL)));
    }

    private void olvidarViejos() {
        acuerdos.values().removeIf(a -> System.nanoTime() - a.creado > GUARDAR.toNanos());
    }

    private static boolean valido(String valor) {
        return Tipos.APROBAR.equals(valor) || Tipos.RECHAZAR.equals(valor);
    }

    /** validacion-3 -> 3. Cualquier otro origen da 0, que no es ningun validador. */
    private static int numero(String proceso) {
        return proceso.matches(PREFIJO + "[1-" + TOTAL + "]") ? proceso.charAt(PREFIJO.length()) - '0' : 0;
    }

    @Override
    public void close() {
        reloj.shutdownNow();
    }
}
