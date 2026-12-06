package com.nova3.movil.red;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.Util;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;

/**
 * Subidas por trozos, del cliente al servidor: para lo que no cabe en un paquete (un paquete de un cliente no puede pasar
 * de 32 KB). La usan las fotos de la cámara y la usará Minegram; cualquier app puede usarla igual.
 *
 * <p><b>Cómo se usa.</b> En el servidor, al registrar la app:
 * <pre>{@code
 * Subidas.registrar("mi_app", "mi_tipo", () -> maxBytes, (jugador, datos, fin) -> {
 *     // ha llegado entera: se valida, se guarda (puede ser en otro hilo) y al acabar, EN EL HILO DEL SERVIDOR,
 *     fin.accept(null);          // guardada
 *     fin.accept("motivo");      // o rechazada (el motivo es una palabra: el cliente la traduce)
 * });
 * }</pre>
 * En el cliente: {@code SubidasCliente.subir("mi_app", "mi_tipo", bytes, motivo -> ...)} (motivo null = bien).
 *
 * <p><b>Cómo viaja.</b> Por las acciones normales de la app ({@link MovilRed}), así que solo funciona con la app
 * activa y con el móvil encima. El cliente pide {@code subir} (tipo, su número para esta subida, bytes en total y
 * trozos), manda cada {@code trozo} (número, índice y como mucho {@link #TROZO} bytes) y puede {@code cancelar}. El
 * servidor contesta {@code subida} (número, estado y, si va bien, cuántos trozos tiene y el primero que le falta; si no,
 * el motivo) a cada paso: el cliente no manda más de unos pocos trozos sin contestar, y si se queda esperando vuelve a
 * mandar el que falta.
 *
 * <p><b>Lo que se comprueba</b> (lo que manda un cliente no es de fiar): que el tipo exista, que el tamaño total no pase
 * del tope del tipo, que el número de trozos cuadre con el total y cada trozo mida lo que tiene que medir, que nadie
 * tenga más de {@link #A_MEDIAS} subidas a la vez ni mande más de {@link #TROZOS_POR_SEGUNDO} trozos por segundo, y que
 * una subida abandonada se tire a los {@link #CADUCA_MS} ms sin trozos nuevos (y cualquiera, a los {@link #VIDA_MAX_MS}). Los trozos pueden llegar desordenados;
 * uno repetido no cuenta dos veces. Lo que llega entero se entrega al receptor del tipo, que valida el contenido.
 *
 * <p><b>La memoria del servidor.</b> Lo que está a medias (o validándose) entre todos los jugadores no puede pasar de
 * {@code movil.subidas.max_mb_a_medias}: una subida que no cabe se rechaza al empezar ({@link #OCUPADO}), antes de
 * mandar un solo trozo. Y cada tipo puede decir al empezar si la admite ({@link Admite}: topes del jugador, disco,
 * validaciones en marcha), en vez de recibirla entera para rechazarla al final.
 */
public final class Subidas {

    private Subidas() {}

    /** Lo que mide cada trozo (el último, lo que sobre). Menos de 30 KB: cabe de sobra en una acción del móvil. */
    public static final int TROZO = 29 * 1024;
    /** Trozos por segundo que se le aceptan a un jugador: si pasa de ahí, su subida se corta. */
    public static final int TROZOS_POR_SEGUNDO = 30;
    /** Subidas a medias (o validándose) que puede tener un jugador a la vez. */
    public static final int A_MEDIAS = 2;
    /** Tiempo sin trozos nuevos tras el que se tira una subida. */
    public static final long CADUCA_MS = 30_000L;
    /** Vida máxima de una subida, aunque vayan llegando trozos. */
    public static final long VIDA_MAX_MS = 120_000L;
    /** Lo más que mide el nombre de un tipo. */
    public static final int MAX_TIPO = 24;

    /** Los estados que viajan al cliente en {@code subida}. */
    public static final int SIGUE = 0, HECHA = 1, FALLO = 2;

    /** Los motivos de fallo de la propia subida (el receptor puede dar los suyos). */
    public static final String NO_VALE = "no_vale", GRANDE = "grande", MUCHAS = "muchas", RAPIDO = "rapido", TAMANO = "tamano",
            CADUCADA = "caducada", ESPERA = "espera", OCUPADO = "ocupado";

    /** La opción con lo que puede haber a medias entre todos, en MB. */
    public static final String MAX_MB_A_MEDIAS = "movil.subidas.max_mb_a_medias";

    /** Lo que mira un tipo al empezar una subida, antes de que llegue nada. */
    @FunctionalInterface
    public interface Admite {
        /** @return null si la admite, o el motivo (una palabra) si no */
        String admite(ServerPlayer jugador, int total);
    }

    /** Lo que hace un tipo con lo que llega entero. Se llama en el hilo del servidor. */
    @FunctionalInterface
    public interface Receptor {
        /**
         * @param fin hay que llamarlo una vez, en el hilo del servidor, al acabar: con null si se ha guardado y con un
         *            motivo (una palabra) si no
         */
        void recibir(ServerPlayer jugador, byte[] datos, Consumer<String> fin);
    }

    private record Tipo(IntSupplier maxBytes, long msEntreSubidas, Admite admite, Receptor receptor) {}

    private static final class Subida {
        final ServerPlayer j;
        final String app, tipo;
        final int ref, total;
        final byte[][] trozos;
        int recibidos;
        long ultimo, creada;
        /** Ya ha llegado entera y la está mirando su receptor: ni caduca ni se cancela. */
        boolean validando;

        Subida(ServerPlayer j, String app, String tipo, int ref, int total, int n) {
            this.j = j;
            this.app = app;
            this.tipo = tipo;
            this.ref = ref;
            this.total = total;
            this.trozos = new byte[n][];
        }
    }

    /** La hora (ms) para caducar y contar trozos por segundo. Solo se cambia en las pruebas. */
    public static LongSupplier ahora = Util::getMillis;

    private static final Map<String, Tipo> TIPOS = new HashMap<>();
    private static final Set<String> APPS = new HashSet<>();
    private static final Map<UUID, List<Subida>> SUBIDAS = new HashMap<>();
    /** Por jugador: en qué segundo mandó su último trozo y cuántos lleva en él. */
    private static final Map<UUID, long[]> RITMO = new HashMap<>();
    /** Por jugador y tipo: cuándo empezó su última subida. */
    private static final Map<String, Long> EMPEZADAS = new HashMap<>();
    private static boolean iniciado;

    /**
     * Da de alta un tipo de subida de una app. Lo que llegue de más de {@code maxBytes} bytes se rechaza sin
     * guardarlo (se pregunta en cada subida: puede salir de la configuración).
     */
    public static void registrar(String app, String tipo, IntSupplier maxBytes, Receptor receptor) {
        registrar(app, tipo, maxBytes, 0L, receptor);
    }

    /**
     * Lo mismo, y además cada jugador puede empezar como mucho una subida de este tipo cada {@code msEntreSubidas}
     * ms (si empieza antes, se le contesta {@link #ESPERA}).
     */
    public static void registrar(String app, String tipo, IntSupplier maxBytes, long msEntreSubidas, Receptor receptor) {
        registrar(app, tipo, maxBytes, msEntreSubidas, (j, total) -> null, receptor);
    }

    /**
     * Lo mismo, y además el tipo dice al empezar cada subida si la admite ({@code admite}, en el hilo del servidor): si
     * no, se contesta su motivo y no se recibe nada.
     */
    public static void registrar(String app, String tipo, IntSupplier maxBytes, long msEntreSubidas, Admite admite, Receptor receptor) {
        if (tipo.length() > MAX_TIPO) throw new IllegalArgumentException("Tipo de subida demasiado largo: " + tipo);
        if (TIPOS.putIfAbsent(app + "/" + tipo, new Tipo(maxBytes, msEntreSubidas, admite, receptor)) != null)
            throw new IllegalStateException("Ya hay un tipo de subida " + app + "/" + tipo);
        if (APPS.add(app)) {
            MovilRed.alRecibir(app, "subir", (j, b) -> empezar(j, app, b.readUtf(MAX_TIPO), b.readVarInt(), b.readVarInt(), b.readVarInt()));
            MovilRed.alRecibir(app, "trozo", (j, b) -> trozo(j, app, b.readVarInt(), b.readVarInt(), b.readByteArray(TROZO)));
            MovilRed.alRecibir(app, "cancelar", (j, b) -> cancelar(j, app, b.readVarInt()));
        }
        if (!iniciado) {
            iniciado = true;
            com.nova3.config.Config.SERVIDOR.definirEntero(MAX_MB_A_MEDIAS, 64, 1, 4096,
                    "Subidas (fotos y vídeos): lo que puede haber a medias entre todos los jugadores, en MB (está en la memoria del servidor). Lo que no quepa se rechaza al empezar.");
            ServerTickEvents.END_SERVER_TICK.register(s -> {
                if (s.getTickCount() % 20 == 0) revisar(s);
            });
            ServerPlayConnectionEvents.DISCONNECT.register((conexion, s) -> {
                UUID quien = conexion.player.getUUID();
                Runnable alSalir = () -> olvidar(quien);
                if (s.isSameThread()) alSalir.run();
                else s.execute(alSalir);
            });
            ServerLifecycleEvents.SERVER_STOPPED.register(s -> {
                SUBIDAS.clear();
                RITMO.clear();
                EMPEZADAS.clear();
            });
        }
    }

    /** Cuántos trozos hacen falta para esos bytes. */
    public static int trozos(int total) {
        return (total + TROZO - 1) / TROZO;
    }

    private static void responder(ServerPlayer j, String app, int ref, int estado, Consumer<FriendlyByteBuf> resto) {
        if (j.hasDisconnected()) return;
        MovilRed.enviar(j, app, "subida", b -> {
            b.writeVarInt(ref);
            b.writeVarInt(estado);
            resto.accept(b);
        });
    }

    private static void fallo(ServerPlayer j, String app, int ref, String motivo) {
        responder(j, app, ref, FALLO, b -> b.writeUtf(motivo));
    }

    private static Subida buscar(UUID quien, String app, int ref) {
        for (Subida s : SUBIDAS.getOrDefault(quien, List.of()))
            if (s.ref == ref && s.app.equals(app)) return s;
        return null;
    }

    private static void quitar(UUID quien, Subida s) {
        List<Subida> suyas = SUBIDAS.get(quien);
        if (suyas == null) return;
        suyas.remove(s);
        if (suyas.isEmpty()) SUBIDAS.remove(quien);
    }

    /** Cuántas subidas tiene ese jugador a medias (o validándose). */
    public static int aMedias(UUID quien) {
        return SUBIDAS.getOrDefault(quien, List.of()).size();
    }

    /** Cuántos tiene ese jugador a medias (o validándose) de esa app y ese tipo. */
    public static int aMedias(UUID quien, String app, String tipo) {
        int n = 0;
        for (Subida s : SUBIDAS.getOrDefault(quien, List.of()))
            if (s.app.equals(app) && s.tipo.equals(tipo)) n++;
        return n;
    }

    /** Cuántas hay a medias (o validándose) de esa app y ese tipo entre todos. */
    public static int aMediasTotal(String app, String tipo) {
        int n = 0;
        for (List<Subida> l : SUBIDAS.values())
            for (Subida s : l)
                if (s.app.equals(app) && s.tipo.equals(tipo)) n++;
        return n;
    }

    /** Los bytes que hay a medias (o validándose) entre todos: lo que ocupan en memoria, como mucho. */
    public static long bytesAMedias() {
        long n = 0;
        for (List<Subida> l : SUBIDAS.values())
            for (Subida s : l) n += s.total;
        return n;
    }

    public static long maxBytesAMedias() {
        return com.nova3.config.Config.SERVIDOR.entero(MAX_MB_A_MEDIAS) * 1024L * 1024L;
    }

    private static void empezar(ServerPlayer j, String app, String tipo, int ref, int total, int n) {
        Tipo ti = TIPOS.get(app + "/" + tipo);
        UUID quien = j.getUUID();
        if (ti == null || total <= 0 || n != trozos(total) || buscar(quien, app, ref) != null) {
            fallo(j, app, ref, NO_VALE);
            return;
        }
        if (total > ti.maxBytes().getAsInt()) {
            fallo(j, app, ref, GRANDE);
            return;
        }
        if (aMedias(quien) >= A_MEDIAS) {
            fallo(j, app, ref, MUCHAS);
            return;
        }
        long t = ahora.getAsLong();
        String clave = quien + "/" + app + "/" + tipo;
        Long antes = EMPEZADAS.get(clave);
        if (ti.msEntreSubidas() > 0 && antes != null && t - antes < ti.msEntreSubidas()) {
            fallo(j, app, ref, ESPERA);
            return;
        }
        // lo que ya hay a medias entre todos está en memoria: si no cabe, ni se empieza
        if (bytesAMedias() + total > maxBytesAMedias()) {
            fallo(j, app, ref, OCUPADO);
            return;
        }
        String noAdmite = ti.admite().admite(j, total);
        if (noAdmite != null) {
            fallo(j, app, ref, noAdmite);
            return;
        }
        EMPEZADAS.put(clave, t);
        Subida s = new Subida(j, app, tipo, ref, total, n);
        s.ultimo = t;
        s.creada = t;
        SUBIDAS.computeIfAbsent(quien, u -> new ArrayList<>()).add(s);
        responder(j, app, ref, SIGUE, b -> {
            b.writeVarInt(0);
            b.writeVarInt(0);
        });
    }

    private static boolean dentroDelRitmo(UUID quien) {
        long segundo = ahora.getAsLong() / 1000L;
        long[] suyo = RITMO.computeIfAbsent(quien, u -> new long[2]);
        if (suyo[0] != segundo) {
            suyo[0] = segundo;
            suyo[1] = 0;
        }
        return ++suyo[1] <= TROZOS_POR_SEGUNDO;
    }

    private static void trozo(ServerPlayer j, String app, int ref, int i, byte[] datos) {
        UUID quien = j.getUUID();
        Subida s = buscar(quien, app, ref);
        if (s == null || s.validando) {
            // ya no existe (caducó, se canceló o falló): que el cliente deje de mandar
            if (s == null) fallo(j, app, ref, CADUCADA);
            return;
        }
        if (!dentroDelRitmo(quien)) {
            quitar(quien, s);
            fallo(j, app, ref, RAPIDO);
            return;
        }
        int n = s.trozos.length;
        if (i < 0 || i >= n) {
            quitar(quien, s);
            fallo(j, app, ref, NO_VALE);
            return;
        }
        int esperado = i < n - 1 ? TROZO : s.total - TROZO * (n - 1);
        if (datos.length != esperado) {
            quitar(quien, s);
            fallo(j, app, ref, TAMANO);
            return;
        }
        s.ultimo = ahora.getAsLong();
        if (s.trozos[i] == null) {
            s.trozos[i] = datos;
            s.recibidos++;
        }
        int llevados = s.recibidos, falta = primeroQueFalta(s);
        // cuántos tiene y el primero que le falta: si se perdió alguno por el camino, el cliente lo vuelve a mandar
        responder(j, app, ref, SIGUE, b -> {
            b.writeVarInt(llevados);
            b.writeVarInt(falta);
        });
        if (s.recibidos < n) return;

        // entera: se junta y se entrega a su tipo; mientras la mira sigue contando como «a medias»
        byte[] todo = new byte[s.total];
        for (int k = 0; k < n; k++) System.arraycopy(s.trozos[k], 0, todo, k * TROZO, s.trozos[k].length);
        for (int k = 0; k < n; k++) s.trozos[k] = null;
        s.validando = true;
        boolean[] acabado = {false};
        Consumer<String> fin = motivo -> {
            if (acabado[0]) return;
            acabado[0] = true;
            quitar(quien, s);
            if (motivo == null) responder(j, app, ref, HECHA, b -> {});
            else fallo(j, app, ref, motivo);
        };
        try {
            TIPOS.get(app + "/" + s.tipo).receptor().recibir(j, todo, fin);
        } catch (RuntimeException e) {
            fin.accept(NO_VALE);
            throw e;
        }
    }

    private static int primeroQueFalta(Subida s) {
        for (int i = 0; i < s.trozos.length; i++)
            if (s.trozos[i] == null) return i;
        return s.trozos.length;
    }

    private static void cancelar(ServerPlayer j, String app, int ref) {
        Subida s = buscar(j.getUUID(), app, ref);
        if (s != null && !s.validando) quitar(j.getUUID(), s);
    }

    /** Tira las subidas abandonadas (se mira cada segundo) y avisa a su dueño. */
    public static void revisar(MinecraftServer servidor) {
        long t = ahora.getAsLong(), limite = t - CADUCA_MS, nacida = t - VIDA_MAX_MS;
        for (Iterator<Map.Entry<UUID, List<Subida>>> it = SUBIDAS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, List<Subida>> e = it.next();
            for (Iterator<Subida> is = e.getValue().iterator(); is.hasNext(); ) {
                Subida s = is.next();
                if (s.validando || (s.ultimo >= limite && s.creada >= nacida)) continue;
                is.remove();
                fallo(s.j, s.app, s.ref, CADUCADA);
            }
            if (e.getValue().isEmpty()) it.remove();
        }
        RITMO.clear();
    }

    /** Al salir un jugador: sus subidas a medias se tiran (las que se están validando acaban solas). */
    public static void olvidar(UUID quien) {
        List<Subida> suyas = SUBIDAS.get(quien);
        if (suyas != null) {
            suyas.removeIf(s -> !s.validando);
            if (suyas.isEmpty()) SUBIDAS.remove(quien);
        }
        RITMO.remove(quien);
    }

    /** Pone a cero los topes de trozos por segundo y de subidas seguidas (para las pruebas). */
    public static void reiniciarTopes() {
        RITMO.clear();
        EMPEZADAS.clear();
    }
}
