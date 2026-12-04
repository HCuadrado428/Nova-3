package com.nova3.movil.mapa;

import net.minecraft.network.FriendlyByteBuf;

/**
 * Un punto guardado en el mapa.
 *
 * @param n      su número (único entre los puntos de su dueño)
 * @param nombre cómo lo ha llamado
 * @param color  cuál de los {@link Mapa#COLORES}
 * @param dim    la dimensión ({@code minecraft:overworld}...)
 */
public record Punto(long n, String nombre, int color, int x, int y, int z, String dim) {

    public void escribir(FriendlyByteBuf b) {
        b.writeVarLong(n);
        b.writeUtf(nombre);
        b.writeByte(color);
        b.writeInt(x);
        b.writeInt(y);
        b.writeInt(z);
        b.writeUtf(dim);
    }

    public static Punto leer(FriendlyByteBuf b) {
        return new Punto(b.readVarLong(), b.readUtf(), b.readByte(), b.readInt(), b.readInt(), b.readInt(), b.readUtf());
    }
}
