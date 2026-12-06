package com.nova3.movil.chats;

import net.minecraft.network.FriendlyByteBuf;

import java.util.UUID;

/**
 * Lo que el móvil de un jugador sabe de uno de sus chats sin abrirlo: es lo que sale en la lista de chats. Los
 * mensajes no van aquí: se piden por páginas al abrir el chat.
 *
 * @param id           el número del chat
 * @param grupo        si es un grupo (si no, es un chat entre dos)
 * @param nombre       el nombre del grupo, o el de la otra persona
 * @param quien        en un chat entre dos, la otra persona; en un grupo, quien lo creó
 * @param miembros     cuánta gente hay
 * @param activo       si se puede escribir (un chat entre dos se queda en gris si el otro no lleva móvil)
 * @param sinLeer      mensajes de otros que este jugador aún no ha visto
 * @param orden        la hora del último mensaje (o la de creación, si está vacío): los más recientes salen arriba
 * @param ultimoAutor  quién escribió el último mensaje (null si el chat está vacío)
 * @param ultimoNombre cómo se llama
 * @param ultimoTexto  el principio del último mensaje
 * @param ultimoTipo   lo que llevaba pegado el último mensaje ({@code "foto"}, {@code "video"}...), o {@code ""}
 */
public record Resumen(int id, boolean grupo, String nombre, UUID quien, int miembros, boolean activo, int sinLeer,
                      long orden, UUID ultimoAutor, String ultimoNombre, String ultimoTexto, String ultimoTipo) {

    public void escribir(FriendlyByteBuf b) {
        b.writeVarInt(id);
        b.writeBoolean(grupo);
        b.writeUtf(nombre);
        b.writeUUID(quien);
        b.writeVarInt(miembros);
        b.writeBoolean(activo);
        b.writeVarInt(sinLeer);
        b.writeLong(orden);
        b.writeBoolean(ultimoAutor != null);
        if (ultimoAutor != null) {
            b.writeUUID(ultimoAutor);
            b.writeUtf(ultimoNombre);
            b.writeUtf(ultimoTexto);
            b.writeUtf(ultimoTipo);
        }
    }

    public static Resumen leer(FriendlyByteBuf b) {
        int id = b.readVarInt();
        boolean grupo = b.readBoolean();
        String nombre = b.readUtf();
        UUID quien = b.readUUID();
        int miembros = b.readVarInt();
        boolean activo = b.readBoolean();
        int sinLeer = b.readVarInt();
        long orden = b.readLong();
        if (!b.readBoolean()) return new Resumen(id, grupo, nombre, quien, miembros, activo, sinLeer, orden, null, "", "", "");
        return new Resumen(id, grupo, nombre, quien, miembros, activo, sinLeer, orden, b.readUUID(), b.readUtf(), b.readUtf(), b.readUtf());
    }
}
