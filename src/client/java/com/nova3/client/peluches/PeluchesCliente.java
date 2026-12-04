package com.nova3.client.peluches;

import com.nova3.peluches.Peluches;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.minecraft.client.renderer.RenderType;

/** Lo de cliente de los peluches: cómo se dibujan. */
public final class PeluchesCliente {

    private PeluchesCliente() {}

    public static void registrar() {
        // los modelos tienen huecos transparentes: en Forge lo decía el propio modelo ("render_type"), aquí va por código
        Peluches.BLOQUES.values().forEach(b -> BlockRenderLayerMap.INSTANCE.putBlock(b, RenderType.cutout()));
    }
}
