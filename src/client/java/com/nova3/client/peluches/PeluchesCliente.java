package com.nova3.client.peluches;

import com.nova3.peluches.Peluches;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;

/** Lo de cliente de los peluches: cómo se dibujan. */
public final class PeluchesCliente {

    private PeluchesCliente() {}

    public static void registrar() {
        // los modelos tienen huecos transparentes: en Forge lo decía el propio modelo ("render_type"), aquí va por código
        Peluches.BLOQUES.values().forEach(b -> BlockRenderLayerMap.INSTANCE.putBlock(b, RenderType.cutout()));
        // en el aire se ve como el objeto que es, igual que una bola de nieve
        EntityRendererRegistry.register(Peluches.VUELO, ThrownItemRenderer::new);
    }
}
