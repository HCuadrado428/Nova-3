package com.nova3.movil.red;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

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
 */
public final class Bajadas {

    private Bajadas() {}

    /** Trozos que se mandan a cada jugador en cada tic (unos 580 KB por segundo). */
    public static final int TROZOS_POR_TIC = 1;
    /** Lo más que puede esperar en la cola de un jugador. */
    public static final int MAX_EN_COLA = 4 * 1024 * 1024;
    /** Lo más que mide una clave. */
    public static final int MAX_CLAVE = 64;

    private static final class Envio {
        final String app, clave;
        final byte[] datos;
        int siguiente;

        Envio(String app, String clave, byte[] datos) {
            this.app = app;
            this.clave = clave;
            this.datos = datos;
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

    private static final Map<UUID, Cola> COLAS = new HashMap<>();
    private static boolean iniciado;

    private static void iniciar() {
        if (iniciado) return;
        iniciado = true;
        ServerTickEvents.END_SERVER_TICK.register(Bajadas::repartir);
        ServerPlayConnectionEvents.DISCONNECT.register((conexion, s) -> {
            UUID quien = conexion.player.getUUID();
            if (s.isSameThread()) COLAS.remove(quien);
            else s.execute(() -> COLAS.remove(quien));
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(s -> COLAS.clear());
    }

    /** Lo que tiene en cola ese jugador, en bytes. */
    public static int enCola(UUID quien) {
        int n = 0;
        Cola c = COLAS.get(quien);
        if (c != null) for (Envio e : c.envios) n += e.datos.length - e.siguiente * Subidas.TROZO;
        return Math.max(0, n);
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
        Cola c = COLAS.get(j.getUUID());
        if (c == null || c.j != j) {
            // un jugador nuevo (o el mismo que ha vuelto a entrar): lo que hubiera era para su conexión anterior
            c = new Cola(j);
            COLAS.put(j.getUUID(), c);
        }
        c.envios.add(new Envio(app, clave, datos));
        return true;
    }

    /** Si ya hay en cola eso para ese jugador (para no ponerlo dos veces). */
    public static boolean pendiente(UUID quien, String app, String clave) {
        Cola c = COLAS.get(quien);
        if (c != null) for (Envio e : c.envios)
            if (e.app.equals(app) && e.clave.equals(clave)) return true;
        return false;
    }

    /** Manda a cada jugador los trozos que le tocan en este tic. */
    public static void repartir(MinecraftServer servidor) {
        for (Iterator<Cola> it = COLAS.values().iterator(); it.hasNext(); ) {
            Cola c = it.next();
            ServerPlayer j = c.j;
            Deque<Envio> cola = c.envios;
            if (j.hasDisconnected()) {
                it.remove();
                continue;
            }
            for (int n = 0; n < TROZOS_POR_TIC && !cola.isEmpty(); n++) {
                Envio env = cola.peek();
                int i = env.siguiente++, desde = i * Subidas.TROZO, hasta = Math.min(env.datos.length, desde + Subidas.TROZO);
                byte[] trozo = java.util.Arrays.copyOfRange(env.datos, desde, hasta);
                MovilRed.enviar(j, env.app, "bajada", b -> {
                    b.writeUtf(env.clave, MAX_CLAVE);
                    b.writeVarInt(env.datos.length);
                    b.writeVarInt(i);
                    b.writeByteArray(trozo);
                });
                if (hasta >= env.datos.length) cola.poll();
            }
            if (cola.isEmpty()) it.remove();
        }
    }

    /** Manda ya todo lo que haya en cola (para las pruebas). */
    public static void vaciar(MinecraftServer servidor) {
        for (int i = 0; i < 10000 && !COLAS.isEmpty(); i++) repartir(servidor);
    }
}
