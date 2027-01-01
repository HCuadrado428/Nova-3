package com.hcuadrado.vinilos.client;

import com.hcuadrado.vinilos.Cancion;
import com.hcuadrado.vinilos.TocadiscosBlockEntity;
import com.hcuadrado.vinilos.Vinilos;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.AudioStream;
import net.minecraft.client.sound.MovingSoundInstance;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.client.sound.SoundLoader;
import net.minecraft.sound.SoundCategory;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/** Una canción sonando en un tocadiscos. Se calla sola si el bloque cambia o desaparece. */
public class SonidoVinilo extends MovingSoundInstance {
    private final TocadiscosBlockEntity bloque;
    private final Cancion cancion;
    final int indice;
    final long inicio;
    int edad;
    volatile boolean fallo;

    public SonidoVinilo(TocadiscosBlockEntity bloque, Cancion cancion) {
        super(Vinilos.SONIDO, SoundCategory.RECORDS, SoundInstance.createRandom());
        this.bloque = bloque;
        this.cancion = cancion;
        this.indice = bloque.cancion();
        this.inicio = bloque.inicio();
        this.volume = 4; // como la caja de música: se oye hasta unos 64 bloques
        this.x = bloque.getPos().getX() + 0.5;
        this.y = bloque.getPos().getY() + 0.5;
        this.z = bloque.getPos().getZ() + 0.5;
    }

    boolean vigente() {
        return bloque.cancion() == indice && bloque.inicio() == inicio;
    }

    @Override
    public void tick() {
        edad++;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null || bloque.isRemoved() || !vigente() || mc.world.getBlockEntity(bloque.getPos()) != bloque) setDone();
    }

    /** Aunque el volumen esté a 0 al empezar, para que se oiga al subirlo. */
    @Override
    public boolean shouldAlwaysPlay() {
        return true;
    }

    @Override
    public CompletableFuture<AudioStream> getAudioStream(SoundLoader cargador, Identifier id, boolean repetir) {
        long ticks = bloque.transcurrido();
        double desde = ticks > 20 ? ticks / 20.0 : 0;
        return CompletableFuture.supplyAsync(() -> {
            try {
                return FlujoMono.abrir(cancion.archivo(), desde);
            } catch (Exception e) {
                fallo = true;
                Vinilos.LOG.error("No se pudo reproducir {}", cancion.archivo(), e);
                MinecraftClient mc = MinecraftClient.getInstance();
                mc.execute(() -> {
                    if (mc.player != null) mc.player.sendMessage(Text.translatable("vinilos.error_audio",
                            cancion.archivo().getFileName().toString()), false);
                });
                throw new CompletionException(e);
            }
        }, Util.getMainWorkerExecutor());
    }
}
