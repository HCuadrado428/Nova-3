package com.nova3.admin;

import com.nova3.admin.eventos.Eventos;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * El panel de admins: quién puede usar cada sección y lo que el servidor le cuenta a cada cliente.
 *
 * <p><b>Quién puede qué</b> ({@link #puede}): un op (nivel de permiso 2 o más) puede usar todas las secciones activas;
 * quien no es op, solo las que le dé su rango, y nunca las que son solo de op. Esa pregunta se hace en el servidor
 * cada vez que llega una acción ({@link PanelRed#despachar}): el cliente solo decide qué enseña.
 *
 * <p><b>Lo que sabe cada cliente</b> ({@link #sincronizar}): sus secciones, las etiquetas de los conectados, quién está
 * en vanish, su límite del creativo y, si gestiona rangos, los rangos y quién tiene cuál. Se manda al entrar y cada vez que algo cambia: tras
 * cada acción del panel y, por si el cambio viene de fuera ({@code /op}, {@code /deop}, alguien que entra o sale), se
 * repasa una vez por segundo. Solo se envía lo que es distinto de lo último que se le mandó a ese jugador.
 */
public final class Panel {

    private Panel() {}

    /** Los ids de las secciones que trae el panel. */
    public static final String JUGADORES = "jugadores", RANGOS = "rangos", VANISH = "vanish", MUNDO = "mundo", EVENTOS = "eventos";
    /** La "sección" de la propia base, para lo que no es de ninguna: qué secciones tiene cada uno, etiquetas... */
    public static final String BASE = "base";

    /** Quién es op. Solo se cambia en las pruebas (los jugadores de mentira nunca son op de verdad). */
    public static Predicate<ServerPlayer> esOp = j -> j.hasPermissions(2);

    private static MinecraftServer servidor;
    /** Lo último que se le ha mandado a cada jugador, por tipo. */
    private static final Map<UUID, Map<String, byte[]>> ENVIADO = new HashMap<>();
    /** Los que acaban de entrar: se les atiende al final del tic, cuando el juego ya ha terminado de meterlos. */
    private static final Set<UUID> RECIEN_LLEGADOS = new HashSet<>();

    public static void registrar() {
        PanelRed.registrar();
        Rangos.registrar();
        Vanish.registrar();
        Mundo.registrar();
        Creativo.registrar();
        Eventos.registrar();
        com.nova3.admin.moderar.Moderacion.registrar();

        ServerLifecycleEvents.SERVER_STARTING.register(s -> servidor = s);
        ServerLifecycleEvents.SERVER_STARTED.register(s -> servidor = s);
        ServerLifecycleEvents.SERVER_STOPPED.register(s -> {
            servidor = null;
            ENVIADO.clear();
            RECIEN_LLEGADOS.clear();
            Vanish.vaciar();
            Etiquetas.vaciar();
            Creativo.vaciar();
            DatosAdmin.cerrar();
        });
        ServerPlayConnectionEvents.JOIN.register((conexion, envio, s) -> RECIEN_LLEGADOS.add(conexion.player.getUUID()));
        ServerPlayConnectionEvents.DISCONNECT.register((conexion, s) -> alSalir(conexion.player));
        ServerTickEvents.END_SERVER_TICK.register(s -> {
            boolean hayNuevos = !RECIEN_LLEGADOS.isEmpty();
            for (UUID id : RECIEN_LLEGADOS) {
                ServerPlayer j = s.getPlayerList().getPlayer(id);
                if (j != null) alEntrar(j);
            }
            RECIEN_LLEGADOS.clear();
            if (hayNuevos || s.getTickCount() % 20 == 0) refrescar(s);
        });
    }

    /** El servidor que está en marcha, o null. */
    public static MinecraftServer servidor() {
        return servidor;
    }

    /** Si ese jugador puede usar esa sección ahora mismo. */
    public static boolean puede(ServerPlayer j, String seccion) {
        Seccion s = Secciones.porId(seccion);
        if (s == null || !Secciones.activa(seccion)) return false;
        if (esOp.test(j)) return true;
        if (s.soloOp()) return false;
        Rango r = Rangos.de(j);
        return r != null && r.secciones().contains(seccion);
    }

    /** Las secciones que puede usar ese jugador, en el orden del menú. Vacía: para él no hay panel. */
    public static List<String> secciones(ServerPlayer j) {
        List<String> l = new ArrayList<>();
        for (Seccion s : Secciones.todas())
            if (puede(j, s.id())) l.add(s.id());
        return l;
    }

    /** Ese jugador acaba de entrar: su cliente no sabe nada todavía. */
    public static void alEntrar(ServerPlayer j) {
        ENVIADO.remove(j.getUUID());
        Etiquetas.olvidar(j.getUUID());
        Vanish.alEntrar(j);
        // si tiene rango, se apunta cómo se llama ahora (para la lista de quién tiene cada rango)
        if (j.server != null) DatosAdmin.de(j.server).recordar(j.getUUID(), j.getGameProfile().getName());
    }

    public static void alSalir(ServerPlayer j) {
        ENVIADO.remove(j.getUUID());
        RECIEN_LLEGADOS.remove(j.getUUID());
        Etiquetas.olvidar(j.getUUID());
        Creativo.olvidar(j.getUUID());
        Vanish.alSalir(j);
    }

    /** Repasa todo lo que depende de rangos, permisos y vanish y manda a cada cliente lo que le haya cambiado. */
    public static void refrescar(MinecraftServer s) {
        List<ServerPlayer> conectados = s.getPlayerList().getPlayers();
        if (conectados.isEmpty()) return;
        Vanish.actualizar(conectados);
        Etiquetas.refrescarTab(conectados);
        sincronizar(conectados);
    }

    /** Manda a cada uno de esos jugadores lo que su cliente tiene que saber, si es distinto de lo último que se le mandó. */
    public static void sincronizar(Collection<ServerPlayer> conectados) {
        if (conectados.isEmpty()) return;
        DatosAdmin datos = DatosAdmin.de(conectados.iterator().next().server);
        List<ServerPlayer> porNombre = new ArrayList<>(conectados);
        porNombre.sort(Comparator.comparing(j -> j.getGameProfile().getName(), String.CASE_INSENSITIVE_ORDER));

        // las etiquetas son iguales para todos: el cliente las pinta encima de la cabeza
        List<ServerPlayer> conEtiqueta = new ArrayList<>();
        List<ServerPlayer> enVanish = new ArrayList<>();
        for (ServerPlayer j : porNombre) {
            Rango r = datos.rangoDe(j.getUUID());
            if (r != null && !r.etiqueta().isEmpty()) conEtiqueta.add(j);
            if (Vanish.esta(j)) enVanish.add(j);
        }
        byte[] etiquetas = bytes(b -> b.writeCollection(conEtiqueta, (bb, j) -> {
            Rango r = datos.rangoDe(j.getUUID());
            bb.writeUUID(j.getUUID());
            bb.writeUtf(r.etiqueta());
            bb.writeByte(r.color());
        }));

        for (ServerPlayer j : conectados) {
            mandar(j, "secciones", bytes(b -> b.writeCollection(secciones(j), FriendlyByteBuf::writeUtf)));
            mandar(j, "etiquetas", etiquetas);

            // quién está en vanish: a quien puede verlos, para marcarlos; a los demás, para no pintarles el nombre
            boolean ve = Vanish.puedeVer(j);
            List<UUID> ocultos = new ArrayList<>();
            for (ServerPlayer v : enVanish)
                if (ve || v != j) ocultos.add(v.getUUID());
            mandar(j, "vanish", bytes(b -> {
                b.writeBoolean(ve);
                b.writeCollection(ocultos, FriendlyByteBuf::writeUUID);
            }));

            // su límite del creativo, para que su pantalla del creativo no le enseñe lo que no puede coger
            LimiteCreativo limite = Creativo.limiteDe(j);
            mandar(j, "creativo", bytes(b -> {
                b.writeBoolean(limite != null);
                if (limite != null) b.writeLongArray(Creativo.bits(limite));
            }));

            // los rangos y quién tiene cuál: solo a quien los gestiona
            boolean gestiona = puede(j, RANGOS) || puede(j, JUGADORES);
            Collection<Rango> rangos = gestiona ? datos.rangos() : List.of();
            List<ServerPlayer> jugadores = gestiona ? porNombre : List.of();
            mandar(j, "datos", bytes(b -> {
                b.writeCollection(rangos, (bb, r) -> {
                    bb.writeUtf(r.id());
                    bb.writeUtf(r.nombre());
                    bb.writeUtf(r.etiqueta());
                    bb.writeByte(r.color());
                    bb.writeCollection(r.secciones(), FriendlyByteBuf::writeUtf);
                    // del creativo y de quién lo tiene, solo un resumen: las listas se piden al abrir el rango
                    LimiteCreativo l = r.creativo();
                    bb.writeVarInt(datos.cuantos(r.id()));
                    bb.writeBoolean(l != null);
                    bb.writeVarInt(l == null ? 0 : l.pestanas().size());
                    bb.writeVarInt(l == null ? 0 : l.objetos().size());
                    bb.writeInt(l == null ? 0 : l.firma());
                });
                b.writeCollection(jugadores, (bb, p) -> {
                    Rango r = datos.rangoDe(p.getUUID());
                    bb.writeUUID(p.getUUID());
                    bb.writeUtf(p.getGameProfile().getName());
                    bb.writeUtf(r == null ? "" : r.id());
                });
            }));
        }
    }

    private static byte[] bytes(Consumer<FriendlyByteBuf> escribir) {
        FriendlyByteBuf b = new FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        escribir.accept(b);
        byte[] a = new byte[b.readableBytes()];
        b.readBytes(a);
        return a;
    }

    private static void mandar(ServerPlayer j, String tipo, byte[] datos) {
        Map<String, byte[]> suyo = ENVIADO.computeIfAbsent(j.getUUID(), u -> new HashMap<>());
        if (Arrays.equals(suyo.get(tipo), datos)) return;
        suyo.put(tipo, datos);
        PanelRed.enviar(j, BASE, tipo, b -> b.writeBytes(datos));
    }
}
