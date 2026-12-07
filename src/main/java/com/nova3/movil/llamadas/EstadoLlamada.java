package com.nova3.movil.llamadas;

import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Lo que le llega a cada uno de su llamada (el {@code estado}), igual para el cliente y las pruebas.
 *
 * @param nombre      cómo se llama la llamada para él: el grupo o la otra persona
 * @param msEnCurso   lo que lleva desde que la cogió el primero (ms), o -1 si aún no la ha cogido nadie
 * @param tonoQueda   segundos que le quedan sonando
 * @param vozServidor si el servidor tiene el chat de voz (sin él, la llamada no lleva sonido)
 * @param presupuesto bytes por segundo que le tocan a cada uno que manda vídeo
 */
public record EstadoLlamada(int id, boolean video, int chat, String nombre, UUID quien, int msEnCurso, int tonoQueda,
                            boolean vozServidor, int presupuesto, List<Persona> gente) {

    /** Una persona de la llamada. @param voz si tiene el chat de voz encendido */
    public record Persona(UUID id, String nombre, int estado, int camara, boolean silenciado, boolean voz) {}

    /** Esa persona, o null. */
    public Persona persona(UUID quien) {
        for (Persona p : gente)
            if (p.id().equals(quien)) return p;
        return null;
    }

    public void escribir(FriendlyByteBuf b) {
        b.writeVarInt(id);
        b.writeBoolean(video);
        b.writeVarInt(chat);
        b.writeUtf(nombre);
        b.writeUUID(quien);
        b.writeVarInt(msEnCurso);
        b.writeVarInt(tonoQueda);
        b.writeBoolean(vozServidor);
        b.writeVarInt(presupuesto);
        b.writeVarInt(gente.size());
        for (Persona p : gente) {
            b.writeUUID(p.id());
            b.writeUtf(p.nombre());
            b.writeByte(p.estado());
            b.writeByte(p.camara());
            b.writeBoolean(p.silenciado());
            b.writeBoolean(p.voz());
        }
    }

    public static EstadoLlamada leer(FriendlyByteBuf b) {
        int id = b.readVarInt();
        boolean video = b.readBoolean();
        int chat = b.readVarInt();
        String nombre = b.readUtf();
        UUID quien = b.readUUID();
        int ms = b.readVarInt(), tono = b.readVarInt();
        boolean voz = b.readBoolean();
        int presupuesto = b.readVarInt();
        int n = b.readVarInt();
        if (n < 0 || n > 64) throw new IllegalArgumentException("demasiada gente: " + n);
        List<Persona> gente = new ArrayList<>();
        for (int i = 0; i < n; i++)
            gente.add(new Persona(b.readUUID(), b.readUtf(), b.readByte(), b.readByte(), b.readBoolean(), b.readBoolean()));
        return new EstadoLlamada(id, video, chat, nombre, quien, ms, tono, voz, presupuesto, List.copyOf(gente));
    }
}
