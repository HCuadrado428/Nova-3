package com.hcuadrado.vinilos.client;

import com.hcuadrado.vinilos.Album;
import com.hcuadrado.vinilos.TocadiscosBlockEntity;
import com.hcuadrado.vinilos.Vinilos;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;

/** Dibuja el vinilo encima del plato, girando mientras suena. */
public class TocadiscosRenderer implements BlockEntityRenderer<TocadiscosBlockEntity> {
    private static final Identifier DISCO = Vinilos.id("textures/entity/disco.png");
    private static final Identifier ETIQUETA = Vinilos.id("textures/entity/etiqueta.png");
    private static final float RADIO = 6f / 16;

    public TocadiscosRenderer(BlockEntityRendererFactory.Context c) {}

    @Override
    public void render(TocadiscosBlockEntity t, float delta, MatrixStack m, VertexConsumerProvider v, int luz, int overlay) {
        if (t.disco().isEmpty() || t.getWorld() == null) return;
        Album a = t.album();
        int arriba = WorldRenderer.getLightmapCoordinates(t.getWorld(), t.getPos().up());
        m.push();
        m.translate(0.5, 16.5 / 16, 0.5);
        if (t.sonando()) {
            float giro = (t.getWorld().getTime() % 36 + delta) * 10; // 33 rpm
            m.multiply(RotationAxis.NEGATIVE_Y.rotationDegrees(giro));
        }
        cara(m, v.getBuffer(RenderLayer.getEntityCutoutNoCull(DISCO)), 0, 0xFFFFFF, arriba);
        cara(m, v.getBuffer(RenderLayer.getEntityCutoutNoCull(ETIQUETA)), 0.004f, a == null ? 0xFFFFFF : a.color(), arriba);
        m.pop();
    }

    private static void cara(MatrixStack m, VertexConsumer b, float y, int color, int luz) {
        float[][] p = {{-1, -1, 0, 0}, {-1, 1, 0, 1}, {1, 1, 1, 1}, {1, -1, 1, 0}};
        for (float[] q : p) {
            b.vertex(m.peek().getPositionMatrix(), q[0] * RADIO, y, q[1] * RADIO)
                    .color(color >> 16 & 255, color >> 8 & 255, color & 255, 255)
                    .texture(q[2], q[3]).overlay(OverlayTexture.DEFAULT_UV).light(luz)
                    .normal(m.peek().getNormalMatrix(), 0, 1, 0).next();
        }
    }
}
