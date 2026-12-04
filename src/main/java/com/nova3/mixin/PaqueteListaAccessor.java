package com.nova3.mixin;

import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

/**
 * El juego solo sabe hacer el paquete de la lista de jugadores a partir de jugadores enteros (y siempre «listados»).
 * Con esto se le pueden poner las entradas que hagan falta: así se manda a quien no puede verle la entrada de alguien
 * en vanish ya corregida.
 */
@Mixin(ClientboundPlayerInfoUpdatePacket.class)
public interface PaqueteListaAccessor {

    @Mutable
    @Accessor("entries")
    void setNova3Entradas(List<ClientboundPlayerInfoUpdatePacket.Entry> entradas);
}
