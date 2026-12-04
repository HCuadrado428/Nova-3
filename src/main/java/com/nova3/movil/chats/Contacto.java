package com.nova3.movil.chats;

import net.minecraft.network.FriendlyByteBuf;

import java.util.UUID;

/**
 * Una persona, como la ve el móvil de otro: en la agenda o entre la gente de un grupo.
 *
 * @param conectado si está ahora mismo en el servidor
 * @param conMovil  si lleva móvil (o lo llevaba al salir). En la agenda siempre es verdad: quien no lo lleva no sale
 */
public record Contacto(UUID id, String nombre, boolean conectado, boolean conMovil) {

    public void escribir(FriendlyByteBuf b) {
        b.writeUUID(id);
        b.writeUtf(nombre);
        b.writeBoolean(conectado);
        b.writeBoolean(conMovil);
    }

    public static Contacto leer(FriendlyByteBuf b) {
        return new Contacto(b.readUUID(), b.readUtf(), b.readBoolean(), b.readBoolean());
    }
}
