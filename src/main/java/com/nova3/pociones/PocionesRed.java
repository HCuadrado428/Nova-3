package com.nova3.pociones;

import com.nova3.Nova3;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.function.BiConsumer;

/**
 * Lo único de las pociones que va por un paquete propio (el estado de cada criatura va por los datos sincronizados del
 * juego, ver {@link EstadoPociones}): la onda de una palmada para los que tienen ecolocalización. Del servidor al
 * cliente; el cliente no manda nada.
 */
public final class PocionesRed {

    private PocionesRed() {}

    public static final ResourceLocation ONDA = Nova3.id("pociones_onda");

    /** Por dónde sale. Solo se cambia en las pruebas. */
    public static BiConsumer<ServerPlayer, FriendlyByteBuf> salida = (j, b) -> ServerPlayNetworking.send(j, ONDA, b);

    static void registrar() {}

    /** Una onda en (x, y, z) para ese jugador: fuerte (palmada) o normal. */
    public static void onda(ServerPlayer j, double x, double y, double z, boolean fuerte) {
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        b.writeDouble(x);
        b.writeDouble(y);
        b.writeDouble(z);
        b.writeBoolean(fuerte);
        salida.accept(j, b);
    }
}
