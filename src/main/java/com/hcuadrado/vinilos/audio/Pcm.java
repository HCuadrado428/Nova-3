package com.hcuadrado.vinilos.audio;

import javazoom.jl.decoder.Bitstream;
import javazoom.jl.decoder.Decoder;
import javazoom.jl.decoder.Header;
import javazoom.jl.decoder.SampleBuffer;
import org.jflac.FLACDecoder;
import org.jflac.frame.Frame;
import org.jflac.metadata.StreamInfo;
import org.jflac.util.ByteData;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Audio descomprimido a trozos, de 16 bits y ya en mono: OpenAL solo baja el volumen
 * con la distancia en los sonidos mono.
 */
public abstract class Pcm implements AutoCloseable {
    protected int hz;

    public int hz() {
        return hz;
    }

    /** Siguiente trozo, o null al terminar. */
    public abstract short[] leer() throws IOException;

    @Override
    public abstract void close() throws IOException;

    public static short[] aMono(short[] datos, int largo, int canales) {
        int n = largo / canales;
        short[] r = new short[n];
        for (int i = 0; i < n; i++) {
            int suma = 0;
            for (int c = 0; c < canales; c++) suma += datos[i * canales + c];
            r[i] = (short) (suma / canales);
        }
        return r;
    }

    private static InputStream abrirArchivo(Path p) throws IOException {
        return new BufferedInputStream(Files.newInputStream(p), 1 << 16);
    }

    public static final class Mp3 extends Pcm {
        private final InputStream in;
        private final Bitstream bs;
        private final Decoder dec = new Decoder();
        private short[] primero;

        public Mp3(Path p) throws IOException {
            in = abrirArchivo(p);
            bs = new Bitstream(in);
            primero = trozo(); // la frecuencia se conoce al decodificar el primer bloque
            if (primero == null) {
                in.close();
                throw new IOException("MP3 sin audio");
            }
        }

        private short[] trozo() throws IOException {
            for (int fallos = 0; fallos < 50; fallos++) {
                try {
                    Header h = bs.readFrame();
                    if (h == null) return null;
                    try {
                        SampleBuffer sb = (SampleBuffer) dec.decodeFrame(h, bs);
                        hz = sb.getSampleFrequency();
                        return aMono(sb.getBuffer(), sb.getBufferLength(), sb.getChannelCount());
                    } finally {
                        bs.closeFrame();
                    }
                } catch (Exception e) {
                    // un bloque dañado no debe cortar la canción
                }
            }
            throw new IOException("MP3 dañado");
        }

        @Override
        public short[] leer() throws IOException {
            if (primero != null) {
                short[] r = primero;
                primero = null;
                return r;
            }
            return trozo();
        }

        @Override
        public void close() throws IOException {
            in.close();
        }
    }

    public static final class Flac extends Pcm {
        private final InputStream in;
        private final FLACDecoder dec;
        private final int canales;
        private final int bytes;

        public Flac(Path p) throws IOException {
            in = abrirArchivo(p);
            dec = new FLACDecoder(in);
            StreamInfo info = null;
            for (var m : dec.readMetadata()) if (m instanceof StreamInfo s) info = s;
            if (info == null) {
                in.close();
                throw new IOException("FLAC sin cabecera");
            }
            hz = info.getSampleRate();
            canales = info.getChannels();
            bytes = info.getBitsPerSample() / 8;
        }

        @Override
        public short[] leer() throws IOException {
            Frame f = dec.readNextFrame();
            if (f == null) return null;
            ByteData d = dec.decodeFrame(f, null);
            byte[] b = d.getData();
            short[] s = new short[d.getLen() / bytes];
            for (int i = 0; i < s.length; i++) {
                int o = i * bytes;
                // little endian: los dos bytes altos son la muestra de 16 bits
                s[i] = bytes == 1 ? (short) (((b[o] & 0xFF) - 128) << 8)
                        : (short) ((b[o + bytes - 1] << 8) | (b[o + bytes - 2] & 0xFF));
            }
            return aMono(s, s.length, canales);
        }

        @Override
        public void close() throws IOException {
            in.close();
        }
    }

    public static final class Wav extends Pcm {
        private final AudioInputStream in;
        private final int canales;

        public Wav(Path p) throws IOException {
            try {
                AudioInputStream crudo = AudioSystem.getAudioInputStream(p.toFile());
                AudioFormat f = crudo.getFormat();
                hz = (int) f.getSampleRate();
                canales = f.getChannels();
                in = AudioSystem.getAudioInputStream(new AudioFormat(AudioFormat.Encoding.PCM_SIGNED,
                        f.getSampleRate(), 16, canales, canales * 2, f.getSampleRate(), false), crudo);
            } catch (javax.sound.sampled.UnsupportedAudioFileException | IllegalArgumentException e) {
                throw new IOException("WAV no compatible", e);
            }
        }

        @Override
        public short[] leer() throws IOException {
            byte[] b = in.readNBytes(4096 * canales * 2);
            if (b.length < canales * 2) return null;
            short[] s = new short[b.length / 2];
            for (int i = 0; i < s.length; i++) s[i] = (short) ((b[i * 2 + 1] << 8) | (b[i * 2] & 0xFF));
            return aMono(s, s.length, canales);
        }

        @Override
        public void close() throws IOException {
            in.close();
        }
    }
}
