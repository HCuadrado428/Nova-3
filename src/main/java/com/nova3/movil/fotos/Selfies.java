package com.nova3.movil.fotos;

import com.nova3.admin.Vanish;
import com.nova3.movil.Apps;
import com.nova3.movil.red.MovilRed;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.level.ServerPlayer;

import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * «Se está haciendo un selfie»: para que los demás vean levantado el brazo de quien se hace un selfie con la cámara del
 * móvil (con la mano o con el palo). El cliente avisa al abrir y cerrar el selfie (acción {@code camara/selfie}, un
 * byte: {@link #NADA}, {@link #MANO} o {@link #PALO}) y el servidor se lo reparte a quien está cerca
 * ({@code camara/selfie}: el UUID y el modo). Con palo solo si lleva un {@link PaloSelfie}: si no, o si lo suelta, se
 * reparte con la mano.
 *
 * <p><b>Sin abusos.</b> Solo vale un modo de los tres y solo si lleva móvil (eso ya lo mira {@link MovilRed}). Lo que
 * pide se apunta; repartir, como mucho una vez cada {@link #TICS_ENTRE_ENVIOS} ticks por jugador (con lo último que
 * pidió) y a los {@link #MAX_RECEPTORES} más cercanos dentro de {@link #RADIO} bloques, en su mismo mundo, que le vean
 * (vanish). Mientras dura se repite cada {@link #TICS_REPETIR} ticks: así lo ve quien llega cerca después, y el cliente
 * olvida un selfie que lleva un rato sin repetirse (por si se pierde el «ya no»). Si suelta el móvil, muere o se va, se
 * acaba solo.
 */
public final class Selfies {

    private Selfies() {}

    public static final int NADA = 0, MANO = 1, PALO = 2;
    /** A cuántos bloques se ve el selfie de otro. */
    public static final double RADIO = 48.0D;
    /** A cuántos jugadores (los más cercanos) se les reparte cada aviso, como mucho. */
    public static final int MAX_RECEPTORES = 24;
    /** Lo mínimo entre dos avisos de un mismo jugador, en ticks. */
    public static final int TICS_ENTRE_ENVIOS = 5;
    /** Cada cuánto se repite un selfie que sigue (ticks). El cliente lo olvida si pasa el triple sin oírlo. */
    public static final int TICS_REPETIR = 40;

    /** Entre quién se busca a los que están cerca. Solo se cambia en las pruebas (los jugadores de mentira no están en el mundo). */
    public static Function<ServerPlayer, Collection<ServerPlayer>> candidatos = j -> j.serverLevel().players();

    private static final class Estado {
        final ServerPlayer jugador;
        int modo, enviado;
        boolean pendiente = true;
        long ultimo = Long.MIN_VALUE / 2;

        Estado(ServerPlayer jugador) {
            this.jugador = jugador;
        }
    }

    private static final Map<UUID, Estado> ESTADOS = new HashMap<>();

    static void registrar() {
        MovilRed.alRecibir(Fotos.CAMARA.id(), "selfie", (j, b) -> cambiar(j, b.readByte()));
        ServerTickEvents.END_SERVER_TICK.register(s -> tic(s.getTickCount()));
        ServerLifecycleEvents.SERVER_STOPPED.register(s -> reiniciar());
    }

    /** Lo que ha pedido un jugador. Un modo que no existe es un error (y no se atiende). */
    public static void cambiar(ServerPlayer j, int modo) {
        if (modo < NADA || modo > PALO) throw new IllegalArgumentException("modo de selfie " + modo);
        Estado e = ESTADOS.get(j.getUUID());
        if (e == null || e.jugador != j) {
            if (modo == NADA && e == null) return;
            Estado nuevo = new Estado(j);
            if (e != null) {
                nuevo.enviado = e.enviado;
                nuevo.ultimo = e.ultimo;
            }
            e = nuevo;
            ESTADOS.put(j.getUUID(), e);
        }
        // sin palo selfie encima, con la mano
        if (modo == PALO && !PaloSelfie.lleva(j)) modo = MANO;
        if (e.modo != modo) {
            e.modo = modo;
            e.pendiente = true;
        }
    }

    /** Lo que se hace en cada tick del servidor: repartir lo que ha cambiado y repetir lo que sigue. */
    public static void tic(long ahora) {
        Iterator<Estado> it = ESTADOS.values().iterator();
        while (it.hasNext()) {
            Estado e = it.next();
            ServerPlayer j = e.jugador;
            if (j.isRemoved() || j.hasDisconnected()) {
                if (e.enviado != NADA) repartir(j, NADA);
                it.remove();
                continue;
            }
            if (e.modo != NADA && !puede(j)) {
                e.modo = NADA;
                e.pendiente = true;
            }
            if (e.modo == PALO && !PaloSelfie.lleva(j)) {
                e.modo = MANO;
                e.pendiente = true;
            }
            if (e.pendiente) {
                if (ahora - e.ultimo < TICS_ENTRE_ENVIOS) continue;
                e.pendiente = false;
                if (e.modo != e.enviado || e.modo != NADA) {
                    repartir(j, e.modo);
                    e.ultimo = ahora;
                    e.enviado = e.modo;
                }
                if (e.modo == NADA) it.remove();
            } else if (e.modo != NADA && ahora - e.ultimo >= TICS_REPETIR) {
                repartir(j, e.modo);
                e.ultimo = ahora;
            }
        }
    }

    /** Si su selfie se puede ver: lleva móvil, la cámara está activa, está vivo y no es espectador. */
    private static boolean puede(ServerPlayer j) {
        return Apps.activa(Fotos.CAMARA.id()) && MovilRed.llevaMovil.test(j) && !MovilRed.retenido.test(j) && j.isAlive() && !j.isSpectator();
    }

    /** Los más cercanos que pueden verle, con tope. */
    static List<ServerPlayer> receptores(ServerPlayer j) {
        double r2 = RADIO * RADIO;
        return candidatos.apply(j).stream()
                .filter(o -> o != j && !o.getUUID().equals(j.getUUID()) && o.level() == j.level() && o.distanceToSqr(j) <= r2 && Vanish.ve(o, j))
                .sorted(Comparator.comparingDouble(o -> o.distanceToSqr(j)))
                .limit(MAX_RECEPTORES)
                .toList();
    }

    private static void repartir(ServerPlayer j, int modo) {
        UUID de = j.getUUID();
        for (ServerPlayer o : receptores(j))
            MovilRed.enviar(o, Fotos.CAMARA.id(), "selfie", b -> {
                b.writeUUID(de);
                b.writeByte(modo);
            });
    }

    /** El selfie que se está repartiendo ahora de ese jugador ({@link #NADA} si ninguno). */
    public static int modo(UUID jugador) {
        Estado e = ESTADOS.get(jugador);
        return e == null ? NADA : e.modo;
    }

    /** Olvida todos los selfies (al parar el servidor y en las pruebas). */
    public static void reiniciar() {
        ESTADOS.clear();
    }
}
