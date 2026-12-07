package com.nova3.client.pociones;

import com.nova3.pociones.EstadoPociones;
import com.nova3.pociones.Pociones;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.network.chat.Component;

import java.util.UUID;

/**
 * Espejismo en el cliente: a quién se parece cada jugador, según el estado que manda el servidor. La piel, el modelo y
 * la capa salen de la entrada del imitado en la lista de jugadores (la que usa el tabulador); el nombre (sin etiqueta de
 * rango) y la puntuación de debajo del nombre, de la misma. Uno mismo en primera persona no cambia (sus manos siguen siendo suyas).
 */
public final class EspejismoCliente {

    private EspejismoCliente() {}

    /** La entrada del jugador al que imita, o null si no imita a nadie (o no se conoce). */
    public static PlayerInfo imitado(AbstractClientPlayer j) {
        UUID otro = EstadoPociones.espejo(j);
        if (otro == null || !EstadoPociones.tiene(j, Pociones.ESPEJISMO)) return null;
        Minecraft mc = Minecraft.getInstance();
        if (j == mc.player && mc.options.getCameraType().isFirstPerson()) return null;
        ClientPacketListener c = mc.getConnection();
        return c == null ? null : c.getPlayerInfo(otro);
    }

    /** El nombre que se le ve encima de la cabeza: el del imitado, sin etiqueta de rango (no se copia el rango). */
    public static Component nombre(AbstractClientPlayer j, Component nombre) {
        PlayerInfo otro = imitado(j);
        return otro == null ? nombre : Component.literal(otro.getProfile().getName());
    }

    /** El nombre con el que se busca la puntuación de debajo del nombre: la del imitado, para que no le delate. */
    public static String nombrePuntuacion(AbstractClientPlayer j, String nombre) {
        PlayerInfo otro = imitado(j);
        return otro == null ? nombre : otro.getProfile().getName();
    }
}
