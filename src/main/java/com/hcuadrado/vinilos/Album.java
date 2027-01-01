package com.hcuadrado.vinilos;

import java.nio.file.Path;
import java.util.List;

public record Album(String id, String titulo, String artista, int color, Path portada, List<Cancion> canciones) {
    public int conAudio() {
        return (int) canciones.stream().filter(Cancion::tieneAudio).count();
    }

    /** Índice de la siguiente canción con audio a partir de {@code desde} (incluida), o -1. */
    public int siguienteConAudio(int desde) {
        for (int i = Math.max(0, desde); i < canciones.size(); i++) {
            if (canciones.get(i).tieneAudio()) return i;
        }
        return -1;
    }

    /** Índice de la canción con audio anterior a {@code desde} (sin incluirla), o -1. */
    public int anteriorConAudio(int desde) {
        for (int i = Math.min(desde, canciones.size()) - 1; i >= 0; i--) {
            if (canciones.get(i).tieneAudio()) return i;
        }
        return -1;
    }

    public Cancion cancion(int i) {
        return i >= 0 && i < canciones.size() ? canciones.get(i) : null;
    }
}
