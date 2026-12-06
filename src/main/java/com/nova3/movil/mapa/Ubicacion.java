package com.nova3.movil.mapa;

import com.nova3.config.Config;
import com.nova3.movil.Apps;
import com.nova3.movil.Movil;
import com.nova3.movil.chats.Agenda;
import com.nova3.movil.chats.DatosChats;
import com.nova3.movil.red.MovilRed;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Compartir la ubicación con alguien de la agenda durante un rato: 15, 30 o 60 minutos (se puede parar antes).
 *
 * <p><b>El servidor manda.</b> La posición que se reparte es la que el servidor tiene del jugador (nunca una que diga
 * un cliente), cada {@link Mapa#SEGUNDOS} segundos, y solo a quien la ha recibido, mientras dure. Al acabar (o al
 * pararla) se le dice {@code fin} y no vuelve a saber nada.
 *
 * <p><b>En directo o la última conocida.</b> Quien recibe ve la posición en directo mientras quien comparte está
 * conectado, lleva el móvil y se le ve conectado ({@link Agenda#seVeConectado}). Si no, ve la última posición que se
 * pudo enseñar ({@link DatosMapa.Posicion}), que solo se apunta mientras nada obliga a tratarle como desconectado
 * ({@link Agenda#comoDesconectado}: el vanish). Así, para quien no puede verle, un admin en vanish es exactamente igual
 * que uno desconectado: la última posición de antes del vanish, y nada más (los paquetes son los mismos byte a byte).
 *
 * <p>A cada receptor solo se le manda algo cuando cambia: lo que ya tiene no se repite.
 *
 * <p><b>El aviso</b> («te comparte su ubicación», con cartel y sonido) sale solo cuando la compartida es nueva (no al
 * alargarla), como mucho uno por pareja cada {@link #MS_ENTRE_AVISOS} ms, y nunca si quien recibe no puede ver a quien
 * comparte (vanish). Si no sale, la compartida llega igual (en el mapa), sin cartel.
 *
 * <p><b>Apagado.</b> Con la app Mapa apagada o el compartir apagado en la configuración (al arrancar o cambiado con el
 * servidor en marcha), se terminan todas las compartidas (a cada receptor conectado le llega {@code fin}) y se olvidan
 * las últimas posiciones. Se mira cada segundo ({@link #revisarApagado}).
 */
public final class Ubicacion {

    private Ubicacion() {}

    /** Los minutos que se pueden elegir. */
    public static final int[] DURACIONES = {15, 30, 60};
    /** Con cuánta gente se puede compartir a la vez. */
    public static final int MAX_COMPARTIDAS = 16;
    /** «Con todos»: parar de compartir con todo el mundo. */
    public static final UUID TODOS = new UUID(0L, 0L);

    /** Cada cuánto, como mucho, sale el aviso con cartel de una misma persona a otra. */
    public static final long MS_ENTRE_AVISOS = 10 * 60_000L;

    /** Cuándo salió el último aviso con cartel de cada pareja (quien comparte → quien recibe). */
    private static final Map<UUID, Map<UUID, Long>> AVISADO = new HashMap<>();

    /** Lo último que se ha mandado a cada receptor de cada persona que le comparte (receptor → quien comparte → bytes). */
    private static final Map<UUID, Map<UUID, byte[]>> ENVIADO = new HashMap<>();

    static void registrar() {
        ServerTickEvents.END_SERVER_TICK.register(s -> {
            int tic = s.getTickCount();
            if (tic % (20 * Math.max(1, Config.SERVIDOR.entero(Mapa.SEGUNDOS))) == 0) actualizar(s);
            else if (tic % 20 == 0) {
                if (!revisarApagado(s)) caducar(s);
            }
        });
        ServerPlayConnectionEvents.DISCONNECT.register((conexion, s) -> s.execute(() -> ENVIADO.remove(conexion.player.getUUID())));
    }

    static void reiniciar() {
        ENVIADO.clear();
        AVISADO.clear();
    }

    /** Si se puede compartir ahora: la app Mapa encendida y el compartir permitido. */
    public static boolean enMarcha() {
        return Apps.activa(Mapa.APP.id()) && Mapa.sePuedeCompartir();
    }

    /**
     * Si el compartir está apagado (o la app Mapa), termina todas las compartidas (con {@code fin} a cada receptor
     * conectado y la lista nueva a quien compartía) y olvida las últimas posiciones.
     *
     * @return si está apagado
     */
    public static boolean revisarApagado(MinecraftServer s) {
        if (enMarcha()) return false;
        DatosMapa d = DatosMapa.de(s);
        for (UUID de : d.quienesComparten()) {
            for (UUID a : new ArrayList<>(d.de(de).keySet())) terminar(s, de, a);
            ServerPlayer e = Agenda.conectado(de);
            if (e != null) enviarMias(e);
        }
        d.olvidarPosiciones();
        return true;
    }

    public static boolean duracionValida(int minutos) {
        return Arrays.stream(DURACIONES).anyMatch(d -> d == minutos);
    }

    /** Dónde está de verdad ese jugador, ahora. */
    private static DatosMapa.Posicion posicionDe(ServerPlayer j, long ahora) {
        return new DatosMapa.Posicion(j.getBlockX(), j.getBlockY(), j.getBlockZ(), j.level().dimension().location().toString(), ahora);
    }

    /** Si a los demás se les puede enseñar dónde está (y por tanto apuntar su última posición). */
    private static boolean publico(ServerPlayer j) {
        return j != null && Movil.tieneMovil(j) && !MovilRed.retenido.test(j) && !Agenda.comoDesconectado.test(j.getUUID());
    }

    // ------------------------------------------------------------------ lo que se puede pedir

    /**
     * Ese jugador empieza a compartir su ubicación con otra persona de su agenda (o alarga la que ya tenía). Tiene que
     * estar permitido en el servidor, ser una de las {@link #DURACIONES}, no ser él mismo, que la otra persona salga
     * en su agenda (lleva móvil, o lo llevaba al salir) y no pasarse de {@link #MAX_COMPARTIDAS}.
     *
     * @return si se ha hecho
     */
    public static boolean compartir(ServerPlayer j, UUID a, int minutos) {
        if (!enMarcha() || !duracionValida(minutos) || MovilRed.retenido.test(j)) return false;
        if (a == null || a.equals(j.getUUID()) || TODOS.equals(a) || !Agenda.conMovil(j.server, a)) return false;
        DatosMapa d = DatosMapa.de(j.server);
        boolean nueva = d.compartida(j.getUUID(), a) == null;
        if (nueva && d.de(j.getUUID()).size() >= MAX_COMPARTIDAS) return false;
        long ahora = Mapa.reloj.getAsLong();
        DatosMapa.Compartida c = d.compartir(j.getUUID(), a, ahora + minutos * 60_000L);
        if (publico(j)) d.posicion(j.getUUID(), posicionDe(j, ahora));
        enviarMias(j);
        ServerPlayer r = Agenda.conectado(a);
        if (r != null) {
            if (nueva && avisar(r, j.getUUID(), ahora)) {
                String nombre = j.getGameProfile().getName();
                MovilRed.enviar(r, Mapa.APP.id(), "compartida", b -> {
                    b.writeUUID(j.getUUID());
                    b.writeUtf(nombre);
                    b.writeVarInt(minutos);
                });
            }
            mandar(r, c, ahora, true);
        }
        return true;
    }

    /**
     * Si a ese receptor le toca el aviso con cartel de que {@code de} le comparte su ubicación: si puede verle (vanish)
     * y no ha tenido otro de él en los últimos {@link #MS_ENTRE_AVISOS} ms. Si le toca, lo apunta.
     */
    private static boolean avisar(ServerPlayer r, UUID de, long ahora) {
        if (!Agenda.verConectado.test(r, de)) return false;
        Map<UUID, Long> suyos = AVISADO.computeIfAbsent(de, u -> new HashMap<>());
        Long antes = suyos.get(r.getUUID());
        if (antes != null && ahora - antes < MS_ENTRE_AVISOS) return false;
        suyos.put(r.getUUID(), ahora);
        if (suyos.size() > 64) suyos.values().removeIf(t -> ahora - t >= MS_ENTRE_AVISOS);
        return true;
    }

    /** Ese jugador deja de compartir su ubicación con alguien (o con todos, con {@link #TODOS}). @return si había algo que parar */
    public static boolean parar(ServerPlayer j, UUID a) {
        DatosMapa d = DatosMapa.de(j.server);
        List<UUID> con = TODOS.equals(a) ? new ArrayList<>(d.de(j.getUUID()).keySet()) : a == null ? List.of() : List.of(a);
        boolean algo = false;
        for (UUID quien : con) algo |= terminar(j.server, j.getUUID(), quien);
        if (algo) enviarMias(j);
        return algo;
    }

    /**
     * Termina todas las ubicaciones que comparte esa persona (conectada o no), como si las parara ella: a cada receptor
     * le llega {@code fin}. Lo usa la moderación al quitarle el móvil. @return si había alguna
     */
    public static boolean pararTodas(MinecraftServer s, UUID de) {
        boolean algo = false;
        for (UUID a : new ArrayList<>(DatosMapa.de(s).de(de).keySet())) algo |= terminar(s, de, a);
        ServerPlayer e = Agenda.conectado(de);
        if (algo && e != null) enviarMias(e);
        return algo;
    }

    /** Quita una compartida y se lo dice a quien la recibía. */
    private static boolean terminar(MinecraftServer s, UUID de, UUID a) {
        if (!DatosMapa.de(s).dejar(de, a)) return false;
        Map<UUID, byte[]> suyo = ENVIADO.get(a);
        if (suyo != null) suyo.remove(de);
        ServerPlayer r = Agenda.conectado(a);
        if (r != null) MovilRed.enviar(r, Mapa.APP.id(), "fin", b -> b.writeUUID(de));
        return true;
    }

    // ------------------------------------------------------------------ lo que se manda

    /** Con quién comparte ese jugador su ubicación, y hasta cuándo. */
    public static void enviarMias(ServerPlayer j) {
        DatosMapa d = DatosMapa.de(j.server);
        DatosChats chats = DatosChats.de(j.server);
        List<DatosMapa.Compartida> mias = new ArrayList<>(d.de(j.getUUID()).values());
        MovilRed.enviar(j, Mapa.APP.id(), "mias", b -> b.writeCollection(mias, (x, c) -> {
            x.writeUUID(c.a);
            x.writeUtf(chats.nombre(c.a));
            x.writeLong(c.hasta);
        }));
    }

    /**
     * Lo que ese receptor tiene que saber de esa compartida ahora mismo: en directo si se puede, y si no, la última
     * posición conocida (o ninguna).
     */
    private static byte[] paquete(MinecraftServer s, ServerPlayer r, DatosMapa.Compartida c, long ahora) {
        ServerPlayer e = Agenda.conectado(c.de);
        boolean directo = e != null && Movil.tieneMovil(e) && !MovilRed.retenido.test(e) && Agenda.seVeConectado(r, c.de);
        DatosMapa.Posicion p = directo ? posicionDe(e, ahora) : DatosMapa.de(s).posicion(c.de);
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        b.writeUUID(c.de);
        b.writeUtf(DatosChats.de(s).nombre(c.de));
        b.writeLong(c.hasta);
        b.writeBoolean(p != null);
        if (p != null) {
            b.writeInt(p.x());
            b.writeInt(p.y());
            b.writeInt(p.z());
            b.writeUtf(p.dim());
            b.writeLong(p.cuando());
            b.writeBoolean(directo);
        }
        byte[] bytes = new byte[b.readableBytes()];
        b.readBytes(bytes);
        return bytes;
    }

    /** Manda a ese receptor cómo está esa compartida, si ha cambiado desde lo último que se le mandó (o siempre, con {@code siempre}). */
    private static void mandar(ServerPlayer r, DatosMapa.Compartida c, long ahora, boolean siempre) {
        byte[] bytes = paquete(r.server, r, c, ahora);
        Map<UUID, byte[]> suyo = ENVIADO.computeIfAbsent(r.getUUID(), u -> new HashMap<>());
        if (!siempre && Arrays.equals(bytes, suyo.get(c.de))) return;
        suyo.put(c.de, bytes);
        MovilRed.enviar(r, Mapa.APP.id(), "ubicacion", b -> b.writeBytes(bytes));
    }

    /** Al entrar: lo que comparte y lo que le comparten, entero. */
    public static void alEntrar(ServerPlayer j) {
        ENVIADO.remove(j.getUUID());
        enviarMias(j);
        if (!enMarcha()) return;
        long ahora = Mapa.reloj.getAsLong();
        for (DatosMapa.Compartida c : DatosMapa.de(j.server).para(j.getUUID()))
            if (c.hasta > ahora) mandar(j, c, ahora, true);
    }

    /** Quita las que han caducado y se lo dice a los dos. */
    public static void caducar(MinecraftServer s) {
        long ahora = Mapa.reloj.getAsLong();
        DatosMapa d = DatosMapa.de(s);
        for (DatosMapa.Compartida c : d.todas()) {
            if (c.hasta > ahora) continue;
            terminar(s, c.de, c.a);
            ServerPlayer e = Agenda.conectado(c.de);
            if (e != null) enviarMias(e);
        }
    }

    /**
     * La vuelta de cada pocos segundos: caduca lo que toque, apunta la última posición de quien se puede enseñar y
     * manda a cada receptor conectado lo que haya cambiado. Con el compartir (o la app) apagado se termina todo
     * ({@link #revisarApagado}).
     */
    public static void actualizar(MinecraftServer s) {
        if (revisarApagado(s)) return;
        caducar(s);
        long ahora = Mapa.reloj.getAsLong();
        DatosMapa d = DatosMapa.de(s);
        for (UUID de : d.quienesComparten()) {
            ServerPlayer e = Agenda.conectado(de);
            // con el móvil retenido no se comparte nada (y no se vuelve a empezar hasta que se lo devuelvan)
            if (e != null && MovilRed.retenido.test(e)) {
                pararTodas(s, de);
                continue;
            }
            if (publico(e)) d.posicion(de, posicionDe(e, ahora));
            for (DatosMapa.Compartida c : new ArrayList<>(d.de(de).values())) {
                ServerPlayer r = Agenda.conectado(c.a);
                if (r != null) mandar(r, c, ahora, false);
            }
        }
    }
}
