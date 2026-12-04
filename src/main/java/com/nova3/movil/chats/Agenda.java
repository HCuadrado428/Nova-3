package com.nova3.movil.chats;

import com.nova3.movil.AppMovil;
import com.nova3.movil.Apps;
import com.nova3.movil.Movil;
import com.nova3.movil.red.MovilRed;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiPredicate;

/**
 * La agenda del móvil. Es automática: salen los jugadores que llevan un móvil en el inventario, sin números ni
 * agregarse. El servidor mira cada segundo quién lo lleva y lo deja apuntado ({@link DatosChats}); de quien sale del
 * servidor se recuerda cómo estaba al salir: si llevaba móvil, sigue en la agenda como «desconectado».
 */
public final class Agenda {

    private Agenda() {}

    public static final AppMovil APP = Apps.registrar(new AppMovil("agenda", 3));

    /** Cuánta gente se manda como mucho en una agenda (primero los conectados). */
    public static final int MAX_LISTA = 400;

    /**
     * A quién hay que tratar, de cara a los demás, como si no estuviera conectado: cuenta el móvil que llevaba la
     * última vez que se le vio como a uno más. Lo usan los admins para el vanish. Por defecto, a nadie.
     */
    public static java.util.function.Predicate<UUID> comoDesconectado = quien -> false;

    /** Quién está ahora mismo en el servidor. */
    private static final Map<UUID, ServerPlayer> CONECTADOS = new HashMap<>();

    public static void registrar() {
        MovilRed.alRecibir(APP.id(), "pedir", (j, datos) -> enviarLista(j));
        // la agenda no manda nada al entrar: la lista se pide al abrirla
        Movil.alEntrar(APP.id(), j -> {});
        ServerPlayConnectionEvents.JOIN.register((conexion, envio, servidor) -> revisar(conexion.player));
        ServerPlayConnectionEvents.DISCONNECT.register((conexion, servidor) -> servidor.execute(() -> sale(conexion.player)));
        ServerTickEvents.END_SERVER_TICK.register(servidor -> {
            if (servidor.getTickCount() % 20 != 0) return;
            for (ServerPlayer j : servidor.getPlayerList().getPlayers()) revisar(j);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(servidor -> CONECTADOS.clear());
    }

    /**
     * Mira si ese jugador (que está conectado) lleva móvil y lo deja apuntado. Si ha cambiado, los chats se enteran:
     * los que tiene con otros se ponen en gris o vuelven a funcionar.
     */
    public static void revisar(ServerPlayer j) {
        DatosChats d = DatosChats.de(j.server);
        UUID id = j.getUUID();
        CONECTADOS.put(id, j);
        String nombre = j.getGameProfile().getName();
        DatosChats.Persona p = d.persona(id);
        // a quien hay que tratar como desconectado se le deja como estaba: que coja o suelte el móvil no se nota
        boolean movil = p != null && comoDesconectado.test(id) ? p.movil : Movil.tieneMovil(j);
        boolean cambia = p == null || p.movil != movil;
        if (cambia || !p.nombre.equals(nombre)) d.recordar(id, nombre, movil);
        if (cambia) Chats.alCambiarMovil(j.server, id);
    }

    /** Ese jugador sale del servidor: queda apuntado si llevaba móvil al salir. */
    public static void sale(ServerPlayer j) {
        if (CONECTADOS.get(j.getUUID()) == null) return;
        revisar(j);
        CONECTADOS.remove(j.getUUID());
    }

    /** Ese jugador si está conectado, o null. */
    public static ServerPlayer conectado(UUID quien) {
        ServerPlayer j = CONECTADOS.get(quien);
        return j == null || j.hasDisconnected() ? null : j;
    }

    /** Si esa persona lleva móvil ahora mismo o, si no está conectada, si lo llevaba al salir. */
    public static boolean conMovil(MinecraftServer servidor, UUID quien) {
        ServerPlayer j = CONECTADOS.get(quien);
        if (j != null && !comoDesconectado.test(quien)) return Movil.tieneMovil(j);
        DatosChats.Persona p = DatosChats.de(servidor).persona(quien);
        return p != null && p.movil;
    }

    /**
     * Quién puede ver que otro está conectado. Por defecto, todos. Los admins lo usan para el vanish: quien está en
     * vanish sale en las agendas como desconectado. Quien lo cambie debe encadenar con el que hubiera.
     */
    public static BiPredicate<ServerPlayer, UUID> verConectado = (para, quien) -> true;

    /** Si ese jugador ve a esa persona como conectada (lo está, y nada dice que haya que ocultarlo). */
    public static boolean seVeConectado(ServerPlayer para, UUID quien) {
        return conectado(quien) != null && verConectado.test(para, quien);
    }

    /** La agenda que ve ese jugador: todos los que llevan móvil menos él, primero los conectados y luego por nombre. */
    public static List<Contacto> lista(ServerPlayer para) {
        List<Contacto> l = new ArrayList<>();
        for (DatosChats.Persona p : DatosChats.de(para.server).personas()) {
            if (p.id.equals(para.getUUID()) || !conMovil(para.server, p.id)) continue;
            l.add(new Contacto(p.id, p.nombre, seVeConectado(para, p.id), true));
        }
        l.sort(Comparator.comparing((Contacto c) -> !c.conectado()).thenComparing(c -> c.nombre().toLowerCase()));
        return l.size() > MAX_LISTA ? new ArrayList<>(l.subList(0, MAX_LISTA)) : l;
    }

    public static void enviarLista(ServerPlayer j) {
        List<Contacto> l = lista(j);
        MovilRed.enviar(j, APP.id(), "lista", b -> b.writeCollection(l, (x, c) -> c.escribir(x)));
    }
}
