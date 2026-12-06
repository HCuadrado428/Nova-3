package com.nova3.admin.eventos;

import com.nova3.Nova3;
import com.nova3.admin.Panel;
import com.nova3.admin.PanelRed;
import com.nova3.admin.Rangos;
import com.nova3.admin.Seccion;
import com.nova3.admin.Secciones;
import com.nova3.config.Config;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Function;

/**
 * La sección «Eventos» del panel de admins y los eventos que hay.
 *
 * <p><b>Cómo se añade un evento:</b>
 * <ol>
 *   <li>común: una clase que implemente {@link Evento} y una línea en {@link #registrar()} que la apunte
 *       ({@code registrar(new MiEvento())}). Con eso ya tiene su interruptor en la configuración
 *       ({@code eventos.<id>.activo}), le llegan «lanzar» y «parar» desde el panel y su estado viaja a los clientes;</li>
 *   <li>cliente: {@code EventosCliente.registrar(new EventoCliente("mi_evento", MiVista::new, MiVista::alEstado))} y su
 *       nombre en los idiomas ({@code evento.nova3.mi_evento});</li>
 *   <li>pruebas de lo que valida y pasos en {@code Pasos.java}.</li>
 * </ol>
 * No hay que tocar la pantalla del panel, la vista de la sección ni los demás eventos.
 *
 * <p>Lo que ven los jugadores (títulos, barras, mensajes) se hace con lo que el juego ya trae, para que no dependa
 * de nada del cliente. Cada evento deja apuntado en el registro del servidor quién lo lanzó.
 */
public final class Eventos {

    private Eventos() {}

    public static final Seccion SECCION = Secciones.registrar(new Seccion(Panel.EVENTOS, 50, false));

    /** Por dónde salen los paquetes del juego (títulos, sonidos) hacia un jugador. Solo se cambia en las pruebas. */
    public static BiConsumer<ServerPlayer, Packet<?>> salida = (j, p) -> j.connection.send(p);
    /** Cómo se busca a un jugador conectado. Solo se cambia en las pruebas (los jugadores de mentira no están en la lista). */
    public static BiFunction<MinecraftServer, UUID, ServerPlayer> buscar = (s, id) -> s.getPlayerList().getPlayer(id);

    /** A quién le llega lo que un evento enseña a todos. Solo se cambia en las pruebas. */
    public static Function<MinecraftServer, List<ServerPlayer>> conectados = s -> s.getPlayerList().getPlayers();

    private static final Map<String, Evento> EVENTOS = new LinkedHashMap<>();
    /** La firma del estado que se le mandó por última vez a cada jugador. */
    private static final Map<UUID, Integer> ENVIADO = new HashMap<>();
    private static boolean registrado;

    /** Apunta un evento. */
    public static <E extends Evento> E registrar(E e) {
        if (!e.id().matches("[a-z0-9_]{1,24}"))
            throw new IllegalArgumentException("Id de evento no válido: " + e.id());
        if (EVENTOS.putIfAbsent(e.id(), e) != null)
            throw new IllegalStateException("Ya hay un evento con el id " + e.id());
        Config.SERVIDOR.definirBool(claveActivo(e.id()), true, "Eventos del panel de admins: activa el evento «" + e.id() + "».");
        return e;
    }

    private static String claveActivo(String id) {
        return "eventos." + id + ".activo";
    }

    /** Todos, en el orden de la lista. */
    public static List<Evento> todos() {
        List<Evento> l = new ArrayList<>(EVENTOS.values());
        l.sort(Comparator.comparingInt(Evento::orden));
        return l;
    }

    public static Evento porId(String id) {
        return EVENTOS.get(id);
    }

    /** Si el evento existe y el servidor lo tiene activo. */
    public static boolean activo(String id) {
        return EVENTOS.containsKey(id) && Config.SERVIDOR.bool(claveActivo(id));
    }

    public static void registrar() {
        if (registrado) return;
        registrado = true;
        // los eventos que trae el mod; uno nuevo es una línea más aquí
        registrar(Pinata.EVENTO);
        Pinata.EVENTO.alRegistrar();
        registrar(new Aviso());
        registrar(CuentaAtras.EVENTO);
        CuentaAtras.EVENTO.alRegistrar();
        registrar(com.nova3.admin.eventos.carrera.Busqueda.EVENTO);
        registrar(com.nova3.admin.eventos.carrera.Carrera.EVENTO);
        com.nova3.admin.eventos.carrera.Competiciones.registrar();

        PanelRed.alRecibir(Panel.EVENTOS, "lanzar", (j, b) -> {
            String id = b.readUtf(PanelRed.MAX_NOMBRE);
            Evento e = EVENTOS.get(id);
            Rangos.exigir(e != null, "ese evento no existe");
            String motivo = activo(id) ? e.lanzar(j, b) : "evento.nova3.apagado";
            resultado(j, id, motivo);
            sincronizar(j.server);
            Rangos.exigir(motivo == null, "no se lanza " + id + ": " + motivo);
        });
        PanelRed.alRecibir(Panel.EVENTOS, "parar", (j, b) -> {
            String id = b.readUtf(PanelRed.MAX_NOMBRE);
            Evento e = EVENTOS.get(id);
            Rangos.exigir(e != null, "ese evento no existe");
            boolean parado = e.parar(j);
            if (parado) Nova3.LOG.info("Evento: {} ha parado «{}»", j.getGameProfile().getName(), id);
            sincronizar(j.server);
            Rangos.exigir(parado, "no había nada que parar en " + id);
        });

        ServerTickEvents.END_SERVER_TICK.register(s -> {
            for (Evento e : EVENTOS.values()) {
                try {
                    e.tic(s);
                } catch (RuntimeException ex) {
                    Nova3.LOG.error("El evento «{}» ha fallado y se para", e.id(), ex);
                    e.alCerrar(s);
                }
            }
            if (s.getTickCount() % 10 == 0) sincronizar(s);
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(s -> {
            for (Evento e : EVENTOS.values()) e.alCerrar(s);
            ENVIADO.clear();
        });
        ServerPlayConnectionEvents.DISCONNECT.register((conexion, s) -> ENVIADO.remove(conexion.player.getUUID()));
    }

    /** Le dice al panel de quien lo pidió cómo ha ido: bien, o por qué no. */
    private static void resultado(ServerPlayer j, String id, String motivo) {
        PanelRed.enviar(j, Panel.EVENTOS, "resultado", b -> {
            b.writeUtf(id);
            b.writeUtf(motivo == null ? "" : motivo);
        });
    }

    /** El estado de todos los eventos tal como va por la red. */
    public static void escribirEstado(FriendlyByteBuf b) {
        List<Evento> todos = todos();
        b.writeVarInt(todos.size());
        for (Evento e : todos) {
            FriendlyByteBuf suyo = new FriendlyByteBuf(Unpooled.buffer());
            e.estado(suyo);
            byte[] datos = new byte[suyo.readableBytes()];
            suyo.readBytes(datos);
            b.writeUtf(e.id());
            b.writeBoolean(activo(e.id()));
            b.writeByteArray(datos);
        }
    }

    /** Manda cómo van los eventos a quien puede usar la sección, si ha cambiado algo desde la última vez. */
    public static void sincronizar(MinecraftServer s) {
        int firma = 17;
        for (Evento e : todos()) firma = 31 * (31 * firma + e.firma()) + (activo(e.id()) ? 1 : 0);
        for (ServerPlayer j : s.getPlayerList().getPlayers()) {
            if (!Panel.puede(j, Panel.EVENTOS)) {
                ENVIADO.remove(j.getUUID());
                continue;
            }
            Integer antes = ENVIADO.put(j.getUUID(), firma);
            if (antes != null && antes == firma) continue;
            PanelRed.enviar(j, Panel.EVENTOS, "estado", Eventos::escribirEstado);
        }
    }

    // ------------------------------------------------------------------ piezas que comparten los eventos

    /** Un título en grande en la pantalla de ese jugador (con subtítulo, o null). Los tiempos van en tics. */
    public static void titulo(ServerPlayer j, Component titulo, Component subtitulo, int entra, int dura, int sale) {
        salida.accept(j, new ClientboundSetTitlesAnimationPacket(entra, dura, sale));
        salida.accept(j, new ClientboundSetSubtitleTextPacket(subtitulo == null ? Component.empty() : subtitulo));
        salida.accept(j, new ClientboundSetTitleTextPacket(titulo));
    }
}
