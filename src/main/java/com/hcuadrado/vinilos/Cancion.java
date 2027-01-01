package com.hcuadrado.vinilos;

import java.nio.file.Path;

/** Una canción de un disco. {@code archivo} es null si todavía no se ha puesto el audio. */
public record Cancion(String titulo, Path archivo, double segundos) {
    public boolean tieneAudio() {
        return archivo != null && segundos > 0;
    }

    public long ticks() {
        return (long) Math.ceil(segundos * 20);
    }
}
