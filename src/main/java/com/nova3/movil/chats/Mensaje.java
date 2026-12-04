package com.nova3.movil.chats;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

import java.util.UUID;

/**
 * Un mensaje de un chat, tal como lo guarda el servidor.
 *
 * @param n       su número dentro del chat (crece siempre: sirve para pedir páginas y para saber hasta dónde se ha leído)
 * @param autor   quién lo escribió
 * @param nombre  cómo se llamaba entonces
 * @param texto   lo que dice (ya limpio)
 * @param cuando  la hora de verdad en que se escribió (milisegundos, como {@code System.currentTimeMillis()})
 * @param adjunto lo que lleva pegado (una foto, una nota de voz...), o null. Un adjunto es un trozo de datos con su
 *                {@code tipo} (una foto: {@code tipo=foto}, {@code id}, {@code ancho}, {@code alto}). Viaja entero al
 *                cliente: no se mete en él nada que los del chat no deban ver
 * @param otros   lo que venía guardado y esta versión no entiende, para devolverlo tal cual al guardar (o null)
 */
public record Mensaje(long n, UUID autor, String nombre, String texto, long cuando, CompoundTag adjunto, CompoundTag otros) {

    private static final String[] CONOCIDAS = {"n", "autor", "nombre", "texto", "cuando", "adjunto"};

    public CompoundTag guardar() {
        CompoundTag t = otros == null ? new CompoundTag() : otros.copy();
        t.putLong("n", n);
        t.putUUID("autor", autor);
        t.putString("nombre", nombre);
        t.putString("texto", texto);
        t.putLong("cuando", cuando);
        if (adjunto != null) t.put("adjunto", adjunto.copy());
        return t;
    }

    /** @return el mensaje, o null si ese trozo no es un mensaje que se entienda */
    public static Mensaje cargar(CompoundTag t) {
        if (!t.hasUUID("autor") || !t.contains("n", CompoundTag.TAG_LONG)) return null;
        CompoundTag adjunto = t.contains("adjunto", CompoundTag.TAG_COMPOUND) ? t.getCompound("adjunto").copy() : null;
        return new Mensaje(t.getLong("n"), t.getUUID("autor"), t.getString("nombre"), t.getString("texto"), t.getLong("cuando"),
                adjunto, DatosChats.sobrante(t, CONOCIDAS));
    }

    /** El tipo de lo que lleva adjunto ({@code ""} si no lleva nada). */
    public String tipoAdjunto() {
        return adjunto == null ? "" : adjunto.getString("tipo");
    }

    /** Lo que viaja al cliente. Del adjunto va lo que dice qué es (una foto: su id y medidas), no su contenido. */
    public void escribir(FriendlyByteBuf b) {
        b.writeLong(n);
        b.writeUUID(autor);
        b.writeUtf(nombre);
        b.writeUtf(texto);
        b.writeLong(cuando);
        b.writeUtf(tipoAdjunto());
        if (!tipoAdjunto().isEmpty()) b.writeNbt(adjunto);
    }

    public static Mensaje leer(FriendlyByteBuf b) {
        long n = b.readLong();
        UUID autor = b.readUUID();
        String nombre = b.readUtf(), texto = b.readUtf();
        long cuando = b.readLong();
        String tipo = b.readUtf();
        CompoundTag adjunto = null;
        if (!tipo.isEmpty()) {
            adjunto = b.readNbt();
            if (adjunto == null) adjunto = new CompoundTag();
            adjunto.putString("tipo", tipo);
        }
        return new Mensaje(n, autor, nombre, texto, cuando, adjunto, null);
    }
}
