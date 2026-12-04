package com.nova3.admin;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.scores.PlayerTeam;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * La etiqueta del rango junto al nombre del jugador, en los tres sitios donde se ve un nombre:
 * <ul>
 *   <li><b>en el chat</b> (y en todo mensaje del juego que nombre al jugador): el servidor la añade al nombre para
 *       mostrar ({@link #decorar}, desde {@code Player.getDisplayName});</li>
 *   <li><b>en el tabulador</b>: el servidor le da al jugador un nombre propio en la lista ({@link #nombreTab}) y lo
 *       vuelve a mandar cuando cambia ({@link #refrescarTab});</li>
 *   <li><b>encima de la cabeza</b>: lo pinta cada cliente, que recibe del servidor la etiqueta de cada conectado
 *       ({@link #CLIENTE}) y la añade al mismo nombre para mostrar.</li>
 * </ul>
 * No se usan los equipos del marcador: un jugador solo puede estar en un equipo y el servidor puede tener los suyos.
 * La etiqueta se pone <i>delante</i> de lo que el equipo ya haga con el nombre (color, prefijo, sufijo), sin quitarlo.
 */
public final class Etiquetas {

    private Etiquetas() {}

    /** Una etiqueta tal como la conoce un cliente: el texto y su color (0..15). */
    public record Etiqueta(String texto, int color) {}

    /** En el cliente: la etiqueta de cada jugador conectado, tal como la ha mandado el servidor. */
    public static final Map<UUID, Etiqueta> CLIENTE = new ConcurrentHashMap<>();
    /** En el cliente: quién está en vanish, y si este jugador puede verlos (si no, no se les pinta el nombre). */
    public static final Set<UUID> CLIENTE_VANISH = ConcurrentHashMap.newKeySet();
    public static volatile boolean clienteVeVanish;

    /** Por dónde se avisa a todos de que el nombre de alguien en el tabulador ha cambiado. Solo se cambia en las pruebas. */
    public static Consumer<ServerPlayer> salidaTab = j -> j.server.getPlayerList()
            .broadcastAll(new ClientboundPlayerInfoUpdatePacket(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_DISPLAY_NAME, j));

    /** El nombre del tabulador que ya se ha mandado de cada jugador (como texto JSON; "" si no tiene nombre propio). */
    private static final Map<UUID, String> TAB_ENVIADO = new HashMap<>();

    /** El color del chat número {@code color} (0..15). */
    public static ChatFormatting color(int color) {
        ChatFormatting c = ChatFormatting.getById(color);
        return c == null || !c.isColor() ? ChatFormatting.WHITE : c;
    }

    public static MutableComponent componente(String texto, int color) {
        return Component.literal(texto).withStyle(color(color));
    }

    /** La marca que ven los admins junto al nombre de quien está en vanish. */
    public static MutableComponent marcaVanish() {
        return Component.literal(" (vanish)").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC);
    }

    /**
     * El nombre para mostrar de ese jugador con su etiqueta delante, o null si se queda como está.
     *
     * @param nombre el nombre para mostrar que ha hecho el juego (con lo del equipo y lo de hacer clic en él)
     */
    public static Component decorar(Player j, Component nombre) {
        Etiqueta e;
        boolean marca = false;
        if (j instanceof ServerPlayer sp) {
            // en el servidor (chat, mensajes): la etiqueta y nada más; que esté en vanish no se le cuenta a nadie
            if (sp.server == null) return null;
            Rango r = Rangos.de(sp);
            e = r == null || r.etiqueta().isEmpty() ? null : new Etiqueta(r.etiqueta(), r.color());
        } else {
            // en el cliente (el nombre encima de la cabeza): lo que haya dicho el servidor
            e = CLIENTE.get(j.getUUID());
            marca = clienteVeVanish && CLIENTE_VANISH.contains(j.getUUID());
        }
        if (e == null && !marca) return null;
        MutableComponent c = Component.empty();
        if (e != null) c.append(componente(e.texto(), e.color())).append(" ");
        c.append(nombre);
        if (marca) c.append(marcaVanish());
        return c;
    }

    /**
     * El nombre de ese jugador en el tabulador, o null si no tiene etiqueta ni está en vanish (entonces lo pone el
     * juego, como siempre). Quien está en vanish sale marcado; a quien no puede verle, el nombre le llega sin la marca
     * ({@link Vanish#paraQuien}).
     */
    public static Component nombreTab(ServerPlayer j) {
        return nombreTab(j, true);
    }

    /**
     * El nombre de ese jugador en el tabulador.
     *
     * @param conMarca si lleva la marca «(vanish)» cuando está en vanish. A quien no puede verle se le manda sin ella
     *                 (aunque no lo tenga en la lista, su cliente guarda el nombre: que no lo delate)
     */
    public static Component nombreTab(ServerPlayer j, boolean conMarca) {
        if (j.server == null) return null;
        Rango r = Rangos.de(j);
        boolean etiqueta = r != null && !r.etiqueta().isEmpty(), vanish = conMarca && Vanish.esta(j);
        if (!etiqueta && !vanish) return null;
        MutableComponent c = Component.empty();
        if (etiqueta) c.append(componente(r.etiqueta(), r.color())).append(" ");
        c.append(PlayerTeam.formatNameForTeam(j.getTeam(), j.getName()));
        if (vanish) c.append(marcaVanish());
        return c;
    }

    /** Vuelve a mandar a todos el nombre del tabulador de aquellos a los que les haya cambiado. */
    public static void refrescarTab(Collection<ServerPlayer> conectados) {
        for (ServerPlayer j : conectados) {
            Component nombre = nombreTab(j);
            String ahora = nombre == null ? "" : Component.Serializer.toJson(nombre);
            String antes = TAB_ENVIADO.getOrDefault(j.getUUID(), "");
            if (ahora.equals(antes)) continue;
            TAB_ENVIADO.put(j.getUUID(), ahora);
            salidaTab.accept(j);
        }
    }

    /** Ese jugador entra o sale: el juego manda su nombre del tabulador por su cuenta. */
    public static void olvidar(UUID jugador) {
        TAB_ENVIADO.remove(jugador);
    }

    static void vaciar() {
        TAB_ENVIADO.clear();
    }
}
