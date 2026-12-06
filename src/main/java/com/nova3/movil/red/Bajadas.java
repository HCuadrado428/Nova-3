package com.nova3.movil.red;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Bajadas por trozos, del servidor al cliente: lo grande (una foto entera) no sale de golpe, sino en trozos de
 * {@link Subidas#TROZO} bytes, unos pocos por tic y jugador ({@link #TROZOS_POR_TIC}), para no ahogar la conexión de
 * nadie ni la del servidor. Es la otra mitad de {@link Subidas} y se usa igual desde cualquier app:
 * <pre>{@code
 * Bajadas.mandar(jugador, "mi_app", "clave", bytes);        // servidor
 * BajadasCliente.alRecibir("mi_app", (clave, bytes) -> ...); // cliente
 * }</pre>
 * Cada trozo viaja como {@code bajada} de esa app: clave, bytes en total, índice y el trozo. Lo que tiene en cola cada
 * jugador no puede pasar de {@link #MAX_EN_COLA} bytes: si no cabe, {@link #mandar} dice que no y no se manda nada.
 * Entre todos los jugadores no salen más de {@link #TROZOS_POR_TIC_TOTAL} trozos por tic, por turnos.
 *
 * <p><b>Desde el disco, a trozos.</b> Lo grande (un vídeo) no se carga entero: {@link #mandarArchivo} lo pone en cola
 * con su ruta y se va leyendo de trozo en trozo en {@link #disco} (fuera del hilo del servidor), uno por delante del que
 * sale. En memoria solo hay ese trozo, así que no cuenta en {@link #MAX_EN_COLA}; en su lugar, cada jugador tiene como
 * mucho {@link #ARCHIVOS_POR_JUGADOR} archivos en cola y entre todos {@link #ARCHIVOS_TOTAL}, y cada uno mide como
 * mucho {@link #MAX_ARCHIVO}. Si el archivo cambia o desaparece mientras sale (se ha borrado), se deja de mandar.
 * Quien lo pone puede dar con qué volver a mirar, cada {@link #MIRAR_CADA} trozos, si el jugador aún puede recibirlo
 * (si no, se corta) y a quién avisar cuando se corta ({@link #ROTO} o {@link #SIN_PERMISO}).
 *
 * <p><b>Lo pequeño no espera.</b> Lo que tiene en cola cada jugador sale por turnos (un trozo de cada cosa), así que una
 * miniatura no se queda detrás de un vídeo entero.
 */
public final class Bajadas {

    private Bajadas() {}

    /** Trozos que se mandan a cada jugador en cada tic (unos 580 KB por segundo). */
    public static final int TROZOS_POR_TIC = 1;
    /** Trozos que salen en cada tic entre todos los jugadores (unos 4,6 MB por segundo de subida del servidor). */
    public static final int TROZOS_POR_TIC_TOTAL = 8;
    /** Lo más que puede esperar en la cola de un jugador. */
    public static final int MAX_EN_COLA = 4 * 1024 * 1024;
    /** Lo más que mide una clave. */
    public static final int MAX_CLAVE = 64;
    /** Archivos que puede tener en cola cada jugador, entre todos, y lo más que puede medir cada uno. */
    public static final int ARCHIVOS_POR_JUGADOR = 3, ARCHIVOS_TOTAL = 48, MAX_ARCHIVO = 64 * 1024 * 1024;
    /** Cada cuántos trozos de un archivo se vuelve a mirar si el jugador aún puede recibirlo. */
    public static final int MIRAR_CADA = 8;
    /** Por qué se ha cortado un archivo a medias: no se ha podido leer (o ha cambiado), o ya no puede recibirlo. */
    public static final String ROTO = "roto", SIN_PERMISO = "sin_permiso";

    /** Donde se leen los trozos de los archivos (un hilo propio). Solo se cambia en las pruebas. */
    public static Executor disco = com.nova3.movil.fotos.Hilos.grupo("Nova3-Bajadas-Disco", 1);

    /** Lo más grande que se ha leído de una vez de un archivo (para las pruebas: nunca más de un trozo). */
    private static volatile int mayorLectura;

    private static final class Envio {
        final String app, clave;
        /** Lo que se manda, si está en memoria; o null si sale de {@link #archivo}. */
        final byte[] datos;
        final Path archivo;
        final int total;
        /** Con archivo: si aún puede recibirlo (o null) y a quién avisar si se corta (o null). */
        final BooleanSupplier sigue;
        final Consumer<String> alCortar;
        int siguiente;
        /** Con archivo: el trozo {@link #siguiente} ya leído (o null), si se está leyendo, y si ha fallado. */
        volatile byte[] listo;
        volatile boolean leyendo, roto;

        Envio(String app, String clave, byte[] datos) {
            this.app = app;
            this.clave = clave;
            this.datos = datos;
            this.archivo = null;
            this.total = datos.length;
            this.sigue = null;
            this.alCortar = null;
        }

        Envio(String app, String clave, Path archivo, int total, BooleanSupplier sigue, Consumer<String> alCortar) {
            this.app = app;
            this.clave = clave;
            this.datos = null;
            this.archivo = archivo;
            this.total = total;
            this.sigue = sigue;
            this.alCortar = alCortar;
        }

        void cortar(String motivo) {
            if (alCortar != null) alCortar.accept(motivo);
        }

        int trozos() {
            return Subidas.trozos(total);
        }
    }

    /** La cola de cada jugador (con el jugador: los de mentira de las pruebas no están en la lista del servidor). */
    private static final class Cola {
        final ServerPlayer j;
        final Deque<Envio> envios = new ArrayDeque<>();

        Cola(ServerPlayer j) {
            this.j = j;
        }
    }

    private static final Map<UUID, Cola> COLAS = new java.util.LinkedHashMap<>();
    private static boolean iniciado;
    /** Por dónde empieza el reparto en el próximo tic: así, con el tope total, nadie se queda siempre el último. */
    private static int turno;

    private static void iniciar() {
        if (iniciado) return;
        iniciado = true;
        ServerTickEvents.END_SERVER_TICK.register(Bajadas::repartir);
        ServerPlayConnectionEvents.DISCONNECT.register((conexion, s) -> {
            UUID quien = conexion.player.getUUID();
            if (s.isSameThread()) olvidar(quien);
            else s.execute(() -> olvidar(quien));
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(s -> COLAS.clear());
    }

    /** Lo que tiene en cola ese jugador, en bytes. */
    public static int enCola(UUID quien) {
        int n = 0;
        Cola c = COLAS.get(quien);
        if (c != null) for (Envio e : c.envios)
            if (e.datos != null) n += e.datos.length - e.siguiente * Subidas.TROZO;
        return Math.max(0, n);
    }

    /** Cuántos archivos tiene en cola ese jugador. */
    public static int archivosEnCola(UUID quien) {
        Cola c = COLAS.get(quien);
        int n = 0;
        if (c != null) for (Envio e : c.envios)
            if (e.archivo != null) n++;
        return n;
    }

    private static int archivosEnColaTotal() {
        int n = 0;
        for (Cola c : COLAS.values())
            for (Envio e : c.envios)
                if (e.archivo != null) n++;
        return n;
    }

    /** Lo que ocupa ahora en memoria la cola de ese jugador (lo de memoria que falta por salir y los trozos ya leídos). */
    public static long bytesEnMemoria(UUID quien) {
        long n = 0;
        Cola c = COLAS.get(quien);
        if (c != null)
            for (Envio e : c.envios) {
                if (e.datos != null) n += e.datos.length - (long) e.siguiente * Subidas.TROZO;
                byte[] l = e.listo;
                if (l != null) n += l.length;
            }
        return Math.max(0, n);
    }

    /** Lo más grande que se ha leído de una vez de un archivo desde que se arrancó (para las pruebas). */
    public static int mayorLectura() {
        return mayorLectura;
    }

    private static Cola cola(ServerPlayer j) {
        Cola c = COLAS.get(j.getUUID());
        if (c == null || c.j != j) {
            // un jugador nuevo (o el mismo que ha vuelto a entrar): lo que hubiera era para su conexión anterior
            c = new Cola(j);
            COLAS.put(j.getUUID(), c);
        }
        return c;
    }

    /**
     * Pone en cola un archivo para ese jugador, para mandarlo leyéndolo del disco a trozos (nunca entero en memoria).
     * {@code total} es lo que tiene que medir: si al leerlo mide otra cosa, se deja de mandar. Se llama en el hilo del
     * servidor.
     *
     * @return si se ha puesto (no, si ya tiene demasiados archivos en cola, o hay demasiados entre todos)
     */
    public static boolean mandarArchivo(ServerPlayer j, String app, String clave, Path archivo, int total) {
        return mandarArchivo(j, app, clave, archivo, total, null, null);
    }

    /**
     * Lo mismo, y cada {@link #MIRAR_CADA} trozos se mira {@code sigue} (en el hilo del servidor): si ya no, se deja
     * de mandar. Si se corta a medias (por eso, o porque el archivo no se puede leer), se avisa a {@code alCortar} con
     * {@link #SIN_PERMISO} o {@link #ROTO}. Cualquiera de los dos puede ser null.
     */
    public static boolean mandarArchivo(ServerPlayer j, String app, String clave, Path archivo, int total,
                                        BooleanSupplier sigue, Consumer<String> alCortar) {
        iniciar();
        if (clave.length() > MAX_CLAVE || total <= 0 || total > MAX_ARCHIVO || j.hasDisconnected()) return false;
        Cola c = cola(j);
        if (archivosEnCola(j.getUUID()) >= ARCHIVOS_POR_JUGADOR || archivosEnColaTotal() >= ARCHIVOS_TOTAL) return false;
        Envio e = new Envio(app, clave, archivo, total, sigue, alCortar);
        c.envios.add(e);
        leerSiguiente(e);
        return true;
    }

    /** Lee (en {@link #disco}) el trozo que toca de un archivo, si no está ya leído o leyéndose. */
    private static void leerSiguiente(Envio e) {
        if (e.roto || e.leyendo || e.listo != null || e.siguiente >= e.trozos()) return;
        e.leyendo = true;
        int i = e.siguiente;
        disco.execute(() -> {
            long desde = (long) i * Subidas.TROZO;
            int largo = (int) Math.min(Subidas.TROZO, e.total - desde);
            byte[] trozo = null;
            try (SeekableByteChannel canal = Files.newByteChannel(e.archivo)) {
                // si el archivo ya no mide lo que medía (se ha cambiado o borrado y hecho otro), no vale
                if (canal.size() == e.total) {
                    canal.position(desde);
                    ByteBuffer b = ByteBuffer.allocate(largo);
                    while (b.hasRemaining() && canal.read(b) > 0) {}
                    if (!b.hasRemaining()) trozo = b.array();
                }
            } catch (IOException | RuntimeException ex) {
                trozo = null;
            }
            if (trozo != null) {
                if (largo > mayorLectura) mayorLectura = largo;
                e.listo = trozo;
            } else e.roto = true;
            e.leyendo = false;
        });
    }

    /**
     * Pone en cola algo para ese jugador. Se llama en el hilo del servidor.
     *
     * @return si se ha puesto (no, si su cola está llena o la clave es demasiado larga)
     */
    public static boolean mandar(ServerPlayer j, String app, String clave, byte[] datos) {
        iniciar();
        if (clave.length() > MAX_CLAVE || datos.length == 0 || j.hasDisconnected()) return false;
        if (enCola(j.getUUID()) + datos.length > MAX_EN_COLA) return false;
        cola(j).envios.add(new Envio(app, clave, datos));
        return true;
    }

    /** Si ya hay en cola eso para ese jugador (para no ponerlo dos veces). */
    public static boolean pendiente(UUID quien, String app, String clave) {
        Cola c = COLAS.get(quien);
        if (c != null) for (Envio e : c.envios)
            if (e.app.equals(app) && e.clave.equals(clave)) return true;
        return false;
    }

    /** Al salir un jugador: lo que tenía en cola se tira. */
    public static void olvidar(UUID quien) {
        COLAS.remove(quien);
    }

    /**
     * Manda a cada jugador los trozos que le tocan en este tic, sin pasar del tope entre todos. Lo de cada jugador sale
     * por turnos: cada trozo es de la cosa siguiente de su cola, así que lo pequeño no espera detrás de lo grande.
     */
    public static void repartir(MinecraftServer servidor) {
        COLAS.values().removeIf(c -> c.j.hasDisconnected() || c.envios.isEmpty());
        if (COLAS.isEmpty()) return;
        java.util.List<Cola> todas = new java.util.ArrayList<>(COLAS.values());
        int total = 0, primero = Math.floorMod(turno++, todas.size());
        for (int k = 0; k < todas.size() && total < TROZOS_POR_TIC_TOTAL; k++) {
            Cola c = todas.get((primero + k) % todas.size());
            for (int n = 0; n < TROZOS_POR_TIC && total < TROZOS_POR_TIC_TOTAL; n++) {
                if (!mandarUno(c)) break;
                total++;
            }
        }
        COLAS.values().removeIf(c -> c.envios.isEmpty());
    }

    /**
     * Manda un trozo de lo primero de la cola de ese jugador que lo tenga listo, y lo pone al final de la cola (si le
     * queda algo). @return si ha salido un trozo
     */
    private static boolean mandarUno(Cola c) {
        ServerPlayer j = c.j;
        Deque<Envio> cola = c.envios;
        for (int intentos = cola.size(); intentos > 0 && !cola.isEmpty(); intentos--) {
            Envio env = cola.poll();
            byte[] trozo;
            int i = env.siguiente;
            if (env.datos != null) {
                int desde = i * Subidas.TROZO, hasta = Math.min(env.datos.length, desde + Subidas.TROZO);
                trozo = java.util.Arrays.copyOfRange(env.datos, desde, hasta);
            } else {
                if (env.roto) {
                    // se ha borrado o cambiado mientras salía: no se manda más (y se avisa)
                    env.cortar(ROTO);
                    continue;
                }
                // cada pocos trozos: ¿aún puede recibirlo? (se ha salido del chat, se ha borrado...)
                if (i > 0 && i % MIRAR_CADA == 0 && env.sigue != null && !env.sigue.getAsBoolean()) {
                    env.listo = null;
                    env.cortar(SIN_PERMISO);
                    continue;
                }
                trozo = env.listo;
                if (trozo == null) {
                    // aún se está leyendo: le toca a lo siguiente de su cola
                    cola.add(env);
                    continue;
                }
                env.listo = null;
            }
            env.siguiente++;
            int largoTotal = env.total;
            MovilRed.enviar(j, env.app, "bajada", b -> {
                b.writeUtf(env.clave, MAX_CLAVE);
                b.writeVarInt(largoTotal);
                b.writeVarInt(i);
                b.writeByteArray(trozo);
            });
            if (env.siguiente < env.trozos()) {
                cola.add(env);
                if (env.archivo != null) leerSiguiente(env);
            }
            return true;
        }
        return false;
    }

    /** Manda ya todo lo que haya en cola (para las pruebas; con {@link #disco} en el mismo hilo). */
    public static void vaciar(MinecraftServer servidor) {
        for (int i = 0; i < 10000 && !COLAS.isEmpty(); i++) repartir(servidor);
    }
}
