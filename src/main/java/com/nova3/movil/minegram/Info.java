package com.nova3.movil.minegram;

import com.nova3.movil.fotos.Fotos;
import net.minecraft.network.FriendlyByteBuf;

import java.util.UUID;

/**
 * Lo que viaja de Minegram del servidor al cliente: siempre resúmenes (contadores, no listas de quién ha dado me
 * gusta o ha comentado), para que una publicación con muchísimos me gusta ocupe lo mismo que una sin ninguno.
 */
public final class Info {

    private Info() {}

    /** Lo más largo que puede ser un nombre de jugador en la red. */
    public static final int MAX_NOMBRE = 40;

    /** Una publicación tal como la ve quien la recibe ({@code meGusta}: si él le ha dado me gusta). */
    public record Publicacion(long n, UUID autor, String nombre, String foto, int ancho, int alto, int duracion, String pie, long cuando,
                              int megusta, int comentarios, boolean meGusta) {

        /** Si lo publicado es un vídeo ({@code duracion}, en ms). */
        public boolean video() {
            return duracion > 0;
        }

        public void escribir(FriendlyByteBuf b) {
            b.writeVarLong(n);
            b.writeUUID(autor);
            b.writeUtf(nombre, MAX_NOMBRE);
            b.writeUtf(foto, Fotos.LARGO_ID);
            b.writeVarInt(ancho);
            b.writeVarInt(alto);
            b.writeVarInt(duracion);
            b.writeUtf(pie, Minegram.MAX_PIE);
            b.writeLong(cuando);
            b.writeVarInt(megusta);
            b.writeVarInt(comentarios);
            b.writeBoolean(meGusta);
        }

        public static Publicacion leer(FriendlyByteBuf b) {
            return new Publicacion(b.readVarLong(), b.readUUID(), b.readUtf(MAX_NOMBRE), b.readUtf(Fotos.LARGO_ID), b.readVarInt(),
                    b.readVarInt(), b.readVarInt(), b.readUtf(Minegram.MAX_PIE), b.readLong(), b.readVarInt(), b.readVarInt(), b.readBoolean());
        }

        /** La misma con el me gusta puesto o quitado (lo que se ve mientras contesta el servidor). */
        public Publicacion conMeGusta(boolean si) {
            if (si == meGusta) return this;
            return new Publicacion(n, autor, nombre, foto, ancho, alto, duracion, pie, cuando, Math.max(0, megusta + (si ? 1 : -1)), comentarios, si);
        }
    }

    /** Un comentario ({@code puedoBorrar}: es mío o la publicación es mía). */
    public record Comentario(long n, UUID autor, String nombre, String texto, long cuando, boolean puedoBorrar) {

        public void escribir(FriendlyByteBuf b) {
            b.writeVarLong(n);
            b.writeUUID(autor);
            b.writeUtf(nombre, MAX_NOMBRE);
            b.writeUtf(texto, Minegram.MAX_COMENTARIO);
            b.writeLong(cuando);
            b.writeBoolean(puedoBorrar);
        }

        public static Comentario leer(FriendlyByteBuf b) {
            return new Comentario(b.readVarLong(), b.readUUID(), b.readUtf(MAX_NOMBRE), b.readUtf(Minegram.MAX_COMENTARIO), b.readLong(),
                    b.readBoolean());
        }
    }

    /** La cabecera de un perfil: los números, no las listas. */
    public record Perfil(UUID id, String nombre, String bio, int publicaciones, int seguidores, int seguidos, boolean loSigo,
                         boolean puedoSeguir) {

        public void escribir(FriendlyByteBuf b) {
            b.writeUUID(id);
            b.writeUtf(nombre, MAX_NOMBRE);
            b.writeUtf(bio, Minegram.MAX_BIO);
            b.writeVarInt(publicaciones);
            b.writeVarInt(seguidores);
            b.writeVarInt(seguidos);
            b.writeBoolean(loSigo);
            b.writeBoolean(puedoSeguir);
        }

        public static Perfil leer(FriendlyByteBuf b) {
            return new Perfil(b.readUUID(), b.readUtf(MAX_NOMBRE), b.readUtf(Minegram.MAX_BIO), b.readVarInt(), b.readVarInt(), b.readVarInt(),
                    b.readBoolean(), b.readBoolean());
        }
    }

    /** Alguien en la búsqueda. */
    public record Persona(UUID id, String nombre, int publicaciones) {

        public void escribir(FriendlyByteBuf b) {
            b.writeUUID(id);
            b.writeUtf(nombre, MAX_NOMBRE);
            b.writeVarInt(publicaciones);
        }

        public static Persona leer(FriendlyByteBuf b) {
            return new Persona(b.readUUID(), b.readUtf(MAX_NOMBRE), b.readVarInt());
        }
    }

    /**
     * Un aviso agrupado: quién fue el último ({@code quien}, {@code nombre}), el anterior ({@code otro}, o vacío),
     * cuánta gente en total, la foto de la publicación (o vacío) y lo último que se dijo.
     */
    public record Aviso(long n, int tipo, long pub, String foto, UUID quien, String nombre, String otro, int total, String texto,
                        long cuando, boolean nuevo) {

        public void escribir(FriendlyByteBuf b) {
            b.writeVarLong(n);
            b.writeVarInt(tipo);
            b.writeVarLong(pub);
            b.writeUtf(foto, Fotos.LARGO_ID);
            b.writeUUID(quien);
            b.writeUtf(nombre, MAX_NOMBRE);
            b.writeUtf(otro, MAX_NOMBRE);
            b.writeVarInt(total);
            b.writeUtf(texto, Minegram.TEXTO_AVISO + 1);
            b.writeLong(cuando);
            b.writeBoolean(nuevo);
        }

        public static Aviso leer(FriendlyByteBuf b) {
            return new Aviso(b.readVarLong(), b.readVarInt(), b.readVarLong(), b.readUtf(Fotos.LARGO_ID), b.readUUID(), b.readUtf(MAX_NOMBRE),
                    b.readUtf(MAX_NOMBRE), b.readVarInt(), b.readUtf(Minegram.TEXTO_AVISO + 1), b.readLong(), b.readBoolean());
        }
    }
}
