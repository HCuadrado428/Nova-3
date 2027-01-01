package com.hcuadrado.vinilos.client;

import com.hcuadrado.vinilos.audio.Pcm;
import net.minecraft.client.sound.AudioStream;
import net.minecraft.client.sound.OggAudioStream;
import org.lwjgl.BufferUtils;

import javax.sound.sampled.AudioFormat;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/** Da a Minecraft el audio de un archivo del disco duro, empezando donde haga falta. */
public class FlujoMono implements AudioStream {
    private final Pcm pcm;
    private final AudioFormat formato;
    private short[] trozo = new short[0];
    private int usado;

    private FlujoMono(Pcm pcm) {
        this.pcm = pcm;
        this.formato = new AudioFormat(pcm.hz(), 16, 1, true, false);
    }

    public static FlujoMono abrir(Path p, double desdeSegundo) throws IOException {
        String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
        Pcm pcm = n.endsWith(".mp3") ? new Pcm.Mp3(p)
                : n.endsWith(".flac") ? new Pcm.Flac(p)
                : n.endsWith(".wav") ? new Pcm.Wav(p)
                : new Ogg(p);
        FlujoMono f = new FlujoMono(pcm);
        long saltar = (long) (desdeSegundo * pcm.hz());
        while (saltar > 0 && f.rellenar()) {
            int k = (int) Math.min(saltar, f.trozo.length - f.usado);
            f.usado += k;
            saltar -= k;
        }
        return f;
    }

    /** Deja muestras disponibles en {@code trozo}; false si se acabó. */
    private boolean rellenar() throws IOException {
        while (usado >= trozo.length) {
            short[] t = pcm.leer();
            if (t == null) return false;
            trozo = t;
            usado = 0;
        }
        return true;
    }

    @Override
    public AudioFormat getFormat() {
        return formato;
    }

    @Override
    public ByteBuffer getBuffer(int bytes) throws IOException {
        ByteBuffer b = BufferUtils.createByteBuffer(Math.max(2, bytes & ~1)).order(ByteOrder.LITTLE_ENDIAN);
        while (b.remaining() >= 2 && rellenar()) {
            int k = Math.min(b.remaining() / 2, trozo.length - usado);
            b.asShortBuffer().put(trozo, usado, k);
            b.position(b.position() + k * 2);
            usado += k;
        }
        b.flip();
        return b.hasRemaining() ? b : null;
    }

    @Override
    public void close() throws IOException {
        pcm.close();
    }

    private static final class Ogg extends Pcm {
        private final OggAudioStream in;
        private final int canales;

        Ogg(Path p) throws IOException {
            in = new OggAudioStream(new BufferedInputStream(Files.newInputStream(p), 1 << 16));
            hz = (int) in.getFormat().getSampleRate();
            canales = in.getFormat().getChannels();
        }

        @Override
        public short[] leer() throws IOException {
            ByteBuffer b = in.getBuffer(16384);
            if (b == null || b.remaining() < 2) return null;
            short[] s = new short[b.remaining() / 2];
            b.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(s);
            return aMono(s, s.length, canales);
        }

        @Override
        public void close() throws IOException {
            in.close();
        }
    }
}
