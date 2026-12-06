package com.nova3.client.pociones;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.nova3.Nova3;
import com.nova3.pociones.EstadoPociones;
import com.nova3.pociones.Pociones;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/** Burbuja: una pompa transparente alrededor de quien la lleva (la ven todos, también uno mismo en tercera persona). */
public final class BurbujaCliente {

    private BurbujaCliente() {}

    private static final ResourceLocation TEXTURA = Nova3.id("textures/entity/burbuja.png");

    public static void dibujar(LivingEntity e, PoseStack pila, MultiBufferSource bufer) {
        if (!EstadoPociones.tiene(e, Pociones.BURBUJA)) return;
        float r = Math.max(e.getBbWidth(), e.getBbHeight()) * 0.62F + 0.2F;
        // un poco de vaivén para que parezca blanda
        float t = (e.tickCount + e.getId() * 7) * 0.15F;
        float rx = r * (1.0F + 0.03F * (float) Math.sin(t)), ry = r * (1.0F + 0.03F * (float) Math.cos(t * 1.3F));
        pila.pushPose();
        pila.translate(0.0F, e.getBbHeight() * 0.5F, 0.0F);
        pila.mulPose(Minecraft.getInstance().getEntityRenderDispatcher().cameraOrientation());
        pila.scale(rx, ry, r);
        VertexConsumer v = bufer.getBuffer(RenderType.entityTranslucent(TEXTURA));
        Matrix4f m = pila.last().pose();
        Matrix3f n = pila.last().normal();
        punto(v, m, n, -1.0F, -1.0F, 0.0F, 1.0F);
        punto(v, m, n, 1.0F, -1.0F, 1.0F, 1.0F);
        punto(v, m, n, 1.0F, 1.0F, 1.0F, 0.0F);
        punto(v, m, n, -1.0F, 1.0F, 0.0F, 0.0F);
        pila.popPose();
    }

    private static void punto(VertexConsumer v, Matrix4f m, Matrix3f n, float x, float y, float u, float w) {
        v.vertex(m, x, y, 0.0F).color(255, 255, 255, 220).uv(u, w).overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(0xF000F0).normal(n, 0.0F, 1.0F, 0.0F).endVertex();
    }
}
