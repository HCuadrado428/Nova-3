package com.hcuadrado.vinilos.client;

import com.hcuadrado.vinilos.Album;
import com.hcuadrado.vinilos.Cancion;
import com.hcuadrado.vinilos.TocadiscosBlock;
import com.hcuadrado.vinilos.TocadiscosBlockEntity;
import com.hcuadrado.vinilos.ViniloItem;
import com.hcuadrado.vinilos.Vinilos;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.ColorProviderRegistry;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactories;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;

public class VinilosClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        BlockRenderLayerMap.INSTANCE.putBlock(Vinilos.TOCADISCOS, RenderLayer.getCutout());
        BlockEntityRendererFactories.register(Vinilos.TOCADISCOS_BE, TocadiscosRenderer::new);
        ColorProviderRegistry.ITEM.register((s, capa) -> {
            Album a = capa == 1 ? ViniloItem.album(s) : null;
            return a == null ? 0xFFFFFF : a.color();
        }, Vinilos.VINILO);
        TocadiscosBlock.tickCliente = VinilosClient::tick;
        ClientPlayNetworking.registerGlobalReceiver(Vinilos.PAQUETE_ABRIR, (mc, handler, buf, respuesta) -> {
            BlockPos pos = buf.readBlockPos();
            mc.execute(() -> mc.setScreen(new TocadiscosScreen(pos)));
        });
    }

    private static void tick(TocadiscosBlockEntity t) {
        if (!t.sonando()) {
            t.sonido = null;
            return;
        }
        Album a = t.album();
        Cancion c = a == null ? null : a.cancion(t.cancion());
        if (c == null || !c.tieneAudio() || t.transcurrido() >= c.ticks()) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (t.sonido instanceof SonidoVinilo s && s.vigente()) {
            // Cambiar de altavoz o recargar recursos corta todos los sonidos: se retoma por donde iba.
            boolean cortado = s.edad > 60 && !mc.getSoundManager().isPlaying(s);
            if (s.fallo || !cortado || c.ticks() - t.transcurrido() < 60) return;
        }
        SonidoVinilo nuevo = new SonidoVinilo(t, c);
        t.sonido = nuevo;
        mc.getSoundManager().play(nuevo);
        mc.inGameHud.setRecordPlayingOverlay(Text.literal(a.artista().isEmpty() ? c.titulo() : a.artista() + " - " + c.titulo()));
    }
}
