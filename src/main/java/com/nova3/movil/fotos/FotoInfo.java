package com.nova3.movil.fotos;

import net.minecraft.network.FriendlyByteBuf;

/**
 * Lo que el cliente sabe de una foto sin bajarla: lo que sale en la galería.
 *
 * @param id     su nombre (lo pone el servidor; no se puede adivinar)
 * @param n      su número de orden en el servidor (crece siempre: sirve para pedir páginas)
 * @param cuando cuándo se hizo (hora de verdad, en milisegundos)
 * @param ancho  sus medidas en píxeles
 * @param alto
 * @param duracion si es un vídeo, lo que dura (ms); 0 si es una foto
 */
public record FotoInfo(String id, long n, long cuando, int ancho, int alto, int duracion) {

    public boolean video() {
        return duracion > 0;
    }

    public void escribir(FriendlyByteBuf b) {
        b.writeUtf(id, Fotos.LARGO_ID);
        b.writeVarLong(n);
        b.writeLong(cuando);
        b.writeVarInt(ancho);
        b.writeVarInt(alto);
        b.writeVarInt(duracion);
    }

    public static FotoInfo leer(FriendlyByteBuf b) {
        return new FotoInfo(b.readUtf(Fotos.LARGO_ID), b.readVarLong(), b.readLong(), b.readVarInt(), b.readVarInt(), b.readVarInt());
    }
}
