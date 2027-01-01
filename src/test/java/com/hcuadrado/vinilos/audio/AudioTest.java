package com.hcuadrado.vinilos.audio;

import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Genera tonos de 3 s con ffmpeg y comprueba duración, volumen y tono tras decodificar. */
class AudioTest {
    @TempDir
    Path tmp;

    private Path tono(String nombre, String... extra) throws Exception {
        Path p = tmp.resolve(nombre);
        List<String> cmd = new java.util.ArrayList<>(List.of("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i",
                "sine=frequency=440:sample_rate=44100:duration=3", "-ac", "2"));
        cmd.addAll(List.of(extra));
        cmd.add(p.toString());
        assertEquals(0, new ProcessBuilder(cmd).inheritIO().start().waitFor());
        return p;
    }

    @ParameterizedTest
    @ValueSource(strings = {"a.mp3", "vbr.mp3", "a.flac", "24.flac", "a.wav", "24.wav", "a.ogg"})
    void duracion(String n) throws Exception {
        assertEquals(3.0, Duracion.segundos(crear(n)), 0.1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"a.mp3", "vbr.mp3", "a.flac", "24.flac", "a.wav", "24.wav"})
    void decodifica(String n) throws Exception {
        Path p = crear(n);
        int total = 0, cruces = 0, max = 0;
        boolean abajo = false; // solo cuentan oscilaciones completas, no el relleno casi mudo del MP3
        try (Pcm pcm = n.endsWith("mp3") ? new Pcm.Mp3(p) : n.endsWith("flac") ? new Pcm.Flac(p) : new Pcm.Wav(p)) {
            assertEquals(44100, pcm.hz());
            for (short[] t; (t = pcm.leer()) != null; ) {
                for (short s : t) {
                    if (s < -1000) abajo = true;
                    else if (s > 1000 && abajo) {
                        abajo = false;
                        cruces++;
                    }
                    max = Math.max(max, Math.abs(s));
                }
                total += t.length;
            }
        }
        assertEquals(3.0, total / 44100.0, 0.1);
        assertEquals(440 * 3, cruces, 4);
        assertTrue(max > 2000 && max < 8000, "volumen " + max);
    }

    private Path crear(String n) throws Exception {
        return switch (n) {
            case "vbr.mp3" -> tono(n, "-q:a", "4");
            case "24.flac" -> tono(n, "-sample_fmt", "s32", "-bits_per_raw_sample", "24");
            case "24.wav" -> tono(n, "-c:a", "pcm_s24le");
            case "a.ogg" -> tono(n, "-c:a", "libvorbis");
            default -> tono(n);
        };
    }
}
