package com.hcuadrado.vinilos;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class BibliotecaTest {
    @TempDir
    Path tmp;

    private static void tono(Path p) throws Exception {
        assertEquals(0, new ProcessBuilder("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i",
                "sine=duration=1", p.toString()).inheritIO().start().waitFor());
    }

    @Test
    void creaLosDosDiscosLaPrimeraVez() {
        Path raiz = tmp.resolve("vinilos");
        Biblioteca.cargar(raiz);
        assertEquals(2, Biblioteca.todos().size());
        assertEquals(6, Biblioteca.buscar("material_defectuoso").canciones().size());
        assertEquals(10, Biblioteca.buscar("yo_minoria_absoluta").canciones().size());
        assertEquals(0, Biblioteca.buscar("yo_minoria_absoluta").conAudio());
        assertTrue(Files.exists(raiz.resolve("LEEME.txt")));
    }

    @Test
    void emparejaPorNombreYNumero() throws Exception {
        Path raiz = tmp.resolve("vinilos");
        Biblioteca.cargar(raiz);
        Path d = raiz.resolve("yo_minoria_absoluta");
        tono(d.resolve("01 - A fuego.wav"));
        tono(d.resolve("07.wav"));
        tono(d.resolve("Extremoduro - La vereda de la puerta de atras.wav"));
        tono(d.resolve("03 PUTA.wav")); // el título manda sobre el número
        Files.writeString(d.resolve("08 rota.mp3"), "esto no es audio");
        Biblioteca.cargar(raiz);
        Album a = Biblioteca.buscar("yo_minoria_absoluta");
        for (int i : new int[]{0, 1, 6, 7}) assertTrue(a.cancion(i).tieneAudio(), "canción " + (i + 1));
        assertFalse(a.cancion(2).tieneAudio());
        assertEquals(1, a.siguienteConAudio(1));
        assertEquals(6, a.siguienteConAudio(2));
        assertEquals(1, a.anteriorConAudio(6));
        assertEquals(-1, a.siguienteConAudio(8));
    }

    @Test
    void carpetaSinJson() throws Exception {
        Path d = Files.createDirectories(tmp.resolve("v/Grupo - Título"));
        tono(d.resolve("2 Segunda.wav"));
        tono(d.resolve("10 Décima.wav"));
        tono(d.resolve("1 Primera.wav"));
        Album a = Biblioteca.leerAlbum(d);
        assertEquals("Grupo", a.artista());
        assertEquals("Título", a.titulo());
        assertEquals(java.util.List.of("Primera", "Segunda", "Décima"), a.canciones().stream().map(Cancion::titulo).toList());
    }
}
