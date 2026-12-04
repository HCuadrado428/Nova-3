package com.nova3.admin;

import com.mojang.authlib.GameProfile;
import com.nova3.mixin.PaqueteListaAccessor;
import io.netty.buffer.Unpooled;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.status.ServerStatus;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * El vanish: un admin que está ahí sin que conste. Se le sigue viendo en el mundo (no es invisibilidad), pero:
 * <ul>
 *   <li>no sale en el tabulador de los demás;</li>
 *   <li>no se ve su nombre encima de la cabeza;</li>
 *   <li>no se anuncia cuando entra ni cuando sale;</li>
 *   <li>no cuenta en la lista de servidores, en {@code /list} ni al completar nombres con el tabulador, y sus muertes
 *       y logros no salen en el chat de los demás.</li>
 * </ul>
 * Quien es op o tiene un rango con la sección Vanish sí los ve, marcados. El estado se guarda en el servidor: quien
 * sale en vanish, vuelve en vanish.
 *
 * <p><b>Cómo se quita del tabulador.</b> El cliente necesita la entrada de un jugador en la lista para pintar su
 * piel, así que la entrada no se retira: se le dice que no la enseñe (el aviso «listado: no» que el juego trae desde
 * la 1.19.3). El juego manda «listado: sí» por su cuenta cada vez que alguien entra: eso se corrige en el propio envío
 * ({@link #paraQuien}), de modo que a quien no puede verle nunca le llega como listado. Cuando alguien entra o sale del
 * vanish estando ya conectado, se avisa a cada cliente de lo que cambia ({@link #actualizar}).
 *
 * <p>Esto tapa, no es un secreto total: el cliente de los demás sigue sabiendo que el jugador está (lo dibuja), y un
 * cliente modificado puede enseñarlo.
 */
public final class Vanish {

    private Vanish() {}

    public static final Seccion SECCION = Secciones.registrar(new Seccion(Panel.VANISH, 30, false));

    /** Por dónde se le dice a un cliente si tiene que enseñar a alguien en el tabulador. */
    public interface Listado {
        void enviar(ServerPlayer aQuien, UUID de, boolean visible);
    }

    /** Solo se cambia en las pruebas, para ver qué se manda. */
    public static Listado salidaListado = (aQuien, de, visible) -> aQuien.connection.send(paqueteListado(de, visible));

    /** A quién se le ha dicho ya que no enseñe a quién: de cada jugador, los que tiene ocultos en su tabulador. */
    private static final Map<UUID, Set<UUID>> OCULTOS = new HashMap<>();

    static void registrar() {
        PanelRed.alRecibir(Panel.VANISH, "poner", (j, b) -> Rangos.exigir(poner(j, b.readBoolean()), "no puede entrar en vanish"));
    }

    // ------------------------------------------------------------------ lo que pueden preguntar otros sistemas

    /** Si ese jugador está en vanish (conectado o no). */
    public static boolean esta(UUID jugador) {
        MinecraftServer s = Panel.servidor();
        return s != null && Secciones.activa(Panel.VANISH) && DatosAdmin.de(s).enVanish(jugador);
    }

    /** Si ese jugador está en vanish. */
    public static boolean esta(ServerPlayer jugador) {
        return jugador.server != null && Secciones.activa(Panel.VANISH) && DatosAdmin.de(jugador.server).enVanish(jugador.getUUID());
    }

    /** Si ese jugador ve a los que están en vanish: es op o su rango le da la sección Vanish. */
    public static boolean puedeVer(ServerPlayer quien) {
        return Panel.puede(quien, Panel.VANISH);
    }

    /** Si {@code quien} tiene que ver a {@code aQuien} en el tabulador y con su nombre encima. */
    public static boolean ve(ServerPlayer quien, ServerPlayer aQuien) {
        return quien.getUUID().equals(aQuien.getUUID()) || !esta(aQuien) || puedeVer(quien);
    }

    /** Si quien manda ese comando ve a los que están en vanish (la consola y los bloques de comandos, sí). */
    public static boolean puedeVer(CommandSourceStack fuente) {
        return fuente.getEntity() instanceof ServerPlayer j ? puedeVer(j) : fuente.hasPermission(2);
    }

    /**
     * La regla del vanish en los chats del móvil: a quien está en vanish nadie le puede abrir un chat nuevo (salvo
     * quien puede verle, es decir, otro admin). Él sí puede abrirlos, y los chats que ya existían siguen funcionando
     * (eso lo lleva el propio chat: esta regla solo se consulta al abrir uno nuevo o al meter a alguien en un grupo).
     */
    public static boolean dejaAbrirChat(ServerPlayer quien, UUID aQuien) {
        return !esta(aQuien) || puedeVer(quien);
    }

    // ------------------------------------------------------------------ entrar y salir del vanish

    /** Pone o quita el vanish a ese jugador. Para ponérselo tiene que poder usar la sección. @return si se ha hecho */
    public static boolean poner(ServerPlayer j, boolean vanish) {
        if (vanish && !Panel.puede(j, Panel.VANISH)) return false;
        DatosAdmin.de(j.server).vanish(j.getUUID(), vanish);
        Panel.refrescar(j.server);
        return true;
    }

    /**
     * Si ese jugador, que está entrando, entra sin anunciarse: se fue en vanish y sigue pudiendo usarlo. Si ya no
     * puede (le quitaron el rango mientras estaba fuera), deja de estar en vanish y entra como cualquiera.
     */
    public static boolean entraCallado(ServerPlayer j) {
        DatosAdmin datos = DatosAdmin.de(j.server);
        if (!datos.enVanish(j.getUUID())) return false;
        if (Panel.puede(j, Panel.VANISH)) return true;
        datos.vanish(j.getUUID(), false);
        return false;
    }

    /** Ese jugador acaba de entrar: el juego le ha enseñado a todos y lo ha enseñado a él a todos. */
    public static void alEntrar(ServerPlayer j) {
        alSalir(j);
    }

    public static void alSalir(ServerPlayer j) {
        OCULTOS.remove(j.getUUID());
        for (Set<UUID> ocultos : OCULTOS.values()) ocultos.remove(j.getUUID());
    }

    static void vaciar() {
        OCULTOS.clear();
    }

    /**
     * Repasa quién no debe ver a quién en el tabulador y manda a cada cliente solo lo que haya cambiado. De paso, quien
     * está en vanish y ya no puede usarlo (perdió el rango o dejó de ser op) deja de estarlo.
     */
    public static void actualizar(Collection<ServerPlayer> conectados) {
        if (conectados.isEmpty()) return;
        DatosAdmin datos = DatosAdmin.de(conectados.iterator().next().server);
        List<ServerPlayer> enVanish = new ArrayList<>();
        for (ServerPlayer j : conectados) {
            if (!datos.enVanish(j.getUUID())) continue;
            if (!Panel.puede(j, Panel.VANISH)) datos.vanish(j.getUUID(), false);
            else enVanish.add(j);
        }
        for (ServerPlayer quien : conectados) {
            Set<UUID> antes = OCULTOS.getOrDefault(quien.getUUID(), Set.of());
            Set<UUID> ahora = new HashSet<>();
            if (!enVanish.isEmpty() && !puedeVer(quien))
                for (ServerPlayer v : enVanish)
                    if (v != quien) ahora.add(v.getUUID());
            for (ServerPlayer otro : conectados) {
                UUID id = otro.getUUID();
                if (ahora.contains(id) == antes.contains(id)) continue;
                salidaListado.enviar(quien, id, !ahora.contains(id));
            }
            OCULTOS.put(quien.getUUID(), ahora);
        }
    }

    /**
     * Lo que le llega de verdad a {@code receptor} cuando el juego le manda entradas de la lista de jugadores. Por aquí
     * pasa todo lo que sale hacia un cliente sobre esa lista (también lo que el juego manda por su cuenta cuando
     * alguien entra), así que es donde de verdad se tapa a quien está en vanish: para quien no puede verle, su entrada
     * va con «listado: no» y con el nombre sin la marca «(vanish)», <b>en el mismo paquete</b>. Así no hay un momento
     * en el que se le vea en el tabulador.
     *
     * @return el mismo paquete si no hay nada que tapar, o una copia arreglada para ese jugador
     */
    public static ClientboundPlayerInfoUpdatePacket paraQuien(ServerPlayer receptor, ClientboundPlayerInfoUpdatePacket paquete) {
        EnumSet<ClientboundPlayerInfoUpdatePacket.Action> acciones = paquete.actions();
        boolean listado = acciones.contains(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LISTED),
                nombre = acciones.contains(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_DISPLAY_NAME);
        MinecraftServer s = receptor.server;
        if ((!listado && !nombre) || s == null || !Secciones.activa(Panel.VANISH)) return paquete;
        DatosAdmin datos = DatosAdmin.de(s);
        List<ClientboundPlayerInfoUpdatePacket.Entry> entradas = paquete.entries(), nuevas = null;
        for (int i = 0; i < entradas.size(); i++) {
            ClientboundPlayerInfoUpdatePacket.Entry e = entradas.get(i);
            UUID id = e.profileId();
            if (!datos.enVanish(id) || id.equals(receptor.getUUID())) continue;
            // hay alguien en vanish en el paquete: si este jugador puede verlos, le llega tal cual
            if (nuevas == null) {
                if (puedeVer(receptor)) return paquete;
                nuevas = new ArrayList<>(entradas);
            }
            ServerPlayer quien = s.getPlayerList().getPlayer(id);
            nuevas.set(i, new ClientboundPlayerInfoUpdatePacket.Entry(id, e.profile(), listado ? false : e.listed(), e.latency(), e.gameMode(),
                    nombre ? (quien == null ? null : Etiquetas.nombreTab(quien, false)) : e.displayName(), e.chatSession()));
        }
        if (nuevas == null) return paquete;
        ClientboundPlayerInfoUpdatePacket copia = new ClientboundPlayerInfoUpdatePacket(EnumSet.copyOf(acciones), List.<ServerPlayer>of());
        ((PaqueteListaAccessor) copia).setNova3Entradas(List.copyOf(nuevas));
        return copia;
    }

    /** El paquete que le dice a un cliente si enseña a ese jugador en el tabulador, sin tocar nada más de su entrada. */
    public static ClientboundPlayerInfoUpdatePacket paqueteListado(UUID de, boolean visible) {
        // el juego no deja construirlo con «listado: no»: se escribe tal como va por la red y se lee
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        b.writeEnumSet(EnumSet.of(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LISTED), ClientboundPlayerInfoUpdatePacket.Action.class);
        b.writeCollection(List.of(de), (bb, id) -> {
            bb.writeUUID(id);
            bb.writeBoolean(visible);
        });
        return new ClientboundPlayerInfoUpdatePacket(b);
    }

    // ------------------------------------------------------------------ lo que el juego iba a contar a todos

    /**
     * Un mensaje del juego sobre alguien que está en vanish (ha entrado, ha salido): solo les llega, en gris, a quienes
     * pueden verlo.
     */
    public static void avisarAQuienVe(ServerPlayer de, Component mensaje) {
        Component gris = Component.empty().append(mensaje).append(Etiquetas.marcaVanish()).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC);
        for (ServerPlayer j : de.server.getPlayerList().getPlayers())
            if (j != de && puedeVer(j)) j.sendSystemMessage(gris);
    }

    /** Un mensaje del juego sobre algo que le ha pasado a alguien en vanish (ha muerto, un logro): a él y a quien lo ve. */
    public static void soloAQuienVe(ServerPlayer de, Component mensaje) {
        for (ServerPlayer j : de.server.getPlayerList().getPlayers())
            if (j == de || puedeVer(j)) j.sendSystemMessage(mensaje);
    }

    /** Los jugadores de la lista de servidores, sin los que están en vanish (ni en la cuenta ni en los nombres). */
    public static ServerStatus.Players paraLaListaDeServidores(MinecraftServer s, ServerStatus.Players jugadores) {
        int ocultos = 0;
        for (ServerPlayer j : s.getPlayerList().getPlayers())
            if (esta(j)) ocultos++;
        if (ocultos == 0) return jugadores;
        List<GameProfile> muestra = new ArrayList<>();
        for (GameProfile p : jugadores.sample())
            if (p.getId() == null || !esta(p.getId())) muestra.add(p);
        return new ServerStatus.Players(jugadores.max(), Math.max(0, jugadores.online() - ocultos), muestra);
    }

    /** Esos jugadores, sin los que están en vanish, si quien pregunta no puede verlos. */
    public static List<ServerPlayer> sinVanish(CommandSourceStack fuente, List<ServerPlayer> jugadores) {
        if (puedeVer(fuente)) return jugadores;
        List<ServerPlayer> l = new ArrayList<>();
        for (ServerPlayer j : jugadores)
            if (!esta(j) || j == fuente.getEntity()) l.add(j);
        return l;
    }

    /** Esos nombres de jugadores, sin los de los que están en vanish, si quien pregunta no puede verlos. */
    public static Collection<String> nombresSinVanish(CommandSourceStack fuente, Collection<String> nombres) {
        if (puedeVer(fuente)) return nombres;
        Set<String> ocultos = new HashSet<>();
        for (ServerPlayer j : fuente.getServer().getPlayerList().getPlayers())
            if (esta(j) && j != fuente.getEntity()) ocultos.add(j.getGameProfile().getName());
        if (ocultos.isEmpty()) return nombres;
        List<String> l = new ArrayList<>(nombres);
        l.removeAll(ocultos);
        return l;
    }
}
