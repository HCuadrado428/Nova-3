package com.nova3.movil.llamadas;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;

import java.util.UUID;

/**
 * Lo que hace falta para dibujar a alguien de la llamada en el móvil de los demás, sin vídeo: si habla y, si tiene la
 * cámara de delante, cómo tiene girada la cabeza respecto al cuerpo, lo que lleva en ella y el color de su cielo.
 */
public record Cara(UUID id, float giro, float inclinacion, boolean habla, ItemStack casco, int cielo) {

    public void escribir(FriendlyByteBuf b) {
        b.writeUUID(id);
        b.writeFloat(giro);
        b.writeFloat(inclinacion);
        b.writeBoolean(habla);
        b.writeItem(casco);
        b.writeInt(cielo);
    }

    public static Cara leer(FriendlyByteBuf b) {
        UUID id = b.readUUID();
        float giro = b.readFloat(), inclinacion = b.readFloat();
        boolean habla = b.readBoolean();
        ItemStack casco = b.readItem();
        int cielo = b.readInt();
        // lo que venga raro, a lo que tiene sentido
        if (!Float.isFinite(giro)) giro = 0F;
        if (!Float.isFinite(inclinacion)) inclinacion = 0F;
        return new Cara(id, Math.max(-75F, Math.min(75F, giro)), Math.max(-90F, Math.min(90F, inclinacion)), habla, casco, cielo);
    }
}
