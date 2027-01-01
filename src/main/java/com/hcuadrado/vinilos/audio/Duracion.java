package com.hcuadrado.vinilos.audio;

import javazoom.jl.decoder.Bitstream;
import javazoom.jl.decoder.Header;
import org.jflac.FLACDecoder;
import org.jflac.metadata.StreamInfo;

import javax.sound.sampled.AudioFileFormat;
import javax.sound.sampled.AudioSystem;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/** Duración exacta de un archivo. El tocadiscos la usa para saber cuándo pasar de canción. */
public final class Duracion {
    private Duracion() {}

    public static boolean esAudio(String nombre) {
        String n = nombre.toLowerCase(Locale.ROOT);
        return n.endsWith(".mp3") || n.endsWith(".flac") || n.endsWith(".ogg") || n.endsWith(".wav");
    }

    public static double segundos(Path p) throws Exception {
        String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
        double s;
        if (n.endsWith(".mp3")) s = mp3(p);
        else if (n.endsWith(".flac")) s = flac(p);
        else if (n.endsWith(".ogg")) s = ogg(p);
        else if (n.endsWith(".wav")) s = wav(p);
        else throw new IOException("Formato no compatible");
        if (!(s > 0)) throw new IOException("El archivo no tiene audio");
        return s;
    }

    private static double mp3(Path p) throws Exception {
        double ms = 0;
        try (InputStream in = new BufferedInputStream(Files.newInputStream(p), 1 << 16)) {
            Bitstream bs = new Bitstream(in);
            Header h;
            while ((h = bs.readFrame()) != null) {
                ms += h.ms_per_frame();
                bs.closeFrame();
            }
        }
        return ms / 1000;
    }

    private static double flac(Path p) throws IOException {
        try (InputStream in = new BufferedInputStream(Files.newInputStream(p), 1 << 16)) {
            StreamInfo info = new FLACDecoder(in).readStreamInfo();
            return (double) info.getTotalSamples() / info.getSampleRate();
        }
    }

    private static double wav(Path p) throws Exception {
        AudioFileFormat f = AudioSystem.getAudioFileFormat(p.toFile());
        return f.getFrameLength() / (double) f.getFormat().getFrameRate();
    }

    /** Frecuencia en la primera página y última posición (granule) en la página final. */
    private static double ogg(Path p) throws IOException {
        try (RandomAccessFile f = new RandomAccessFile(p.toFile(), "r")) {
            byte[] ini = new byte[(int) Math.min(f.length(), 256)];
            f.readFully(ini);
            int v = new String(ini, StandardCharsets.ISO_8859_1).indexOf("\u0001vorbis");
            if (v < 0) throw new IOException("No es OGG Vorbis (¿quizá Opus?)");
            int hz = ByteBuffer.wrap(ini).order(ByteOrder.LITTLE_ENDIAN).getInt(v + 12);
            byte[] fin = new byte[(int) Math.min(f.length(), 1 << 17)];
            f.seek(f.length() - fin.length);
            f.readFully(fin);
            ByteBuffer b = ByteBuffer.wrap(fin).order(ByteOrder.LITTLE_ENDIAN);
            for (int i = fin.length - 14; i >= 0; i--) {
                if (fin[i] == 'O' && fin[i + 1] == 'g' && fin[i + 2] == 'g' && fin[i + 3] == 'S') {
                    long g = b.getLong(i + 6);
                    if (g > 0) return (double) g / hz;
                }
            }
            throw new IOException("OGG incompleto");
        }
    }
}
