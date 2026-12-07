package com.nova3.client.pociones;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.nova3.Nova3;
import com.nova3.client.admin.MapasCliente;
import com.nova3.pociones.EstadoPociones;
import com.nova3.pociones.Pociones;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Huellas: quien lleva la poción deja un rastro de pisadas en el suelo que todos los que están cerca ven durante
 * {@link #DURA} tics y que se va borrando. Quién la lleva lo dice el servidor (la marca del estado); cada cliente apunta
 * las pisadas de los que tiene cerca (a menos de {@link #RADIO} bloques) al verlos andar. Tope de {@link #MAX} pisadas
 * en total (se van las más viejas) y de una pisada por cada {@link #PASO} bloques. A quien está en vanish para este
 * jugador no se le apuntan.
 */
public final class HuellasCliente {

    private HuellasCliente() {}

    public static final int DURA = 30 * 20, MAX = 400;
    public static final double RADIO = 48.0D, PASO = 0.75D;
    private static final ResourceLocation TEXTURA = Nova3.id("textures/misc/huella.png");

    private record Huella(double x, double y, double z, float giro, boolean izquierda, int nace) {}

    private static final ArrayDeque<Huella> HUELLAS = new ArrayDeque<>();
    /** De cada criatura: dónde dejó la última pisada y con qué pie. */
    private static final Map<Integer, double[]> ULTIMA = new HashMap<>();
    private static int reloj;
    private static ClientLevel nivel;

    public static void registrar() {
        ClientTickEvents.END_CLIENT_TICK.register(HuellasCliente::tic);
        WorldRenderEvents.LAST.register(HuellasCliente::dibujar);
    }

    private static void tic(Minecraft mc) {
        if (mc.level != nivel) {
            HUELLAS.clear();
            ULTIMA.clear();
            nivel = mc.level;
        }
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        reloj++;
        while (!HUELLAS.isEmpty() && reloj - HUELLAS.peekFirst().nace() > DURA) HUELLAS.removeFirst();
        ULTIMA.keySet().removeIf(id -> !(mc.level.getEntity(id) instanceof LivingEntity v) || !EstadoPociones.tiene(v, Pociones.HUELLAS));
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof LivingEntity v) || !EstadoPociones.tiene(v, Pociones.HUELLAS)) continue;
            if (!e.onGround() || e.isSpectator() || MapasCliente.oculta(e) || e.distanceToSqr(mc.player) > RADIO * RADIO) continue;
            double[] u = ULTIMA.get(e.getId());
            if (u == null) {
                ULTIMA.put(e.getId(), new double[]{e.getX(), e.getY(), e.getZ(), 0});
                continue;
            }
            double dx = e.getX() - u[0], dz = e.getZ() - u[2];
            if (dx * dx + dz * dz < PASO * PASO) continue;
            boolean izquierda = u[3] == 0;
            float giro = (float) Math.atan2(dz, dx);
            // un poco a un lado según el pie
            double lado = (izquierda ? 1 : -1) * 0.16D * Math.max(0.5D, e.getBbWidth() / 0.6D);
            double x = e.getX() - Math.sin(giro) * lado, z = e.getZ() + Math.cos(giro) * lado;
            HUELLAS.addLast(new Huella(x, e.getY(), z, giro, izquierda, reloj));
            if (HUELLAS.size() > MAX) HUELLAS.removeFirst();
            u[0] = e.getX();
            u[1] = e.getY();
            u[2] = e.getZ();
            u[3] = izquierda ? 1 : 0;
        }
    }

    private static void dibujar(WorldRenderContext c) {
        if (HUELLAS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        PoseStack vista = RenderSystem.getModelViewStack();
        vista.pushPose();
        vista.setIdentity();
        RenderSystem.applyModelViewMatrix();
        try {
            PoseStack ps = c.matrixStack();
            Vec3 cam = c.camera().getPosition();
            MultiBufferSource.BufferSource bs = mc.renderBuffers().bufferSource();
            RenderType tipo = RenderType.entityTranslucent(TEXTURA);
            VertexConsumer vc = bs.getBuffer(tipo);
            BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            float parcial = c.tickDelta();
            for (Huella h : HUELLAS) {
                if (cam.distanceToSqr(h.x(), h.y(), h.z()) > RADIO * RADIO) continue;
                float edad = reloj - h.nace() + parcial;
                float a = Mth.clamp(1.0F - edad / DURA, 0.0F, 1.0F);
                a = Math.min(0.85F, a * 1.4F);
                if (a <= 0.02F) continue;
                int luz = LevelRenderer.getLightColor(mc.level, m.set(h.x(), h.y() + 0.2D, h.z()));
                ps.pushPose();
                ps.translate(h.x() - cam.x, h.y() - cam.y + 0.015D, h.z() - cam.z);
                ps.mulPose(com.mojang.math.Axis.YP.rotation(-h.giro()));
                Matrix4f m4 = ps.last().pose();
                Matrix3f m3 = ps.last().normal();
                // la pisada mira hacia +x (la textura ocupa la mitad del ancho: unos 0,2 bloques); el pie izquierdo, de espejo
                float l = 0.22F, an = 0.2F, u0 = h.izquierda() ? 1.0F : 0.0F, u1 = h.izquierda() ? 0.0F : 1.0F;
                esquina(vc, m4, m3, -l, -an, u0, 1.0F, a, luz);
                esquina(vc, m4, m3, -l, an, u1, 1.0F, a, luz);
                esquina(vc, m4, m3, l, an, u1, 0.0F, a, luz);
                esquina(vc, m4, m3, l, -an, u0, 0.0F, a, luz);
                ps.popPose();
            }
            bs.endBatch(tipo);
        } finally {
            vista.popPose();
            RenderSystem.applyModelViewMatrix();
        }
    }

    private static void esquina(VertexConsumer vc, Matrix4f m4, Matrix3f m3, float x, float z, float u, float v, float a, int luz) {
        vc.vertex(m4, x, 0.0F, z).color(0.32F, 0.22F, 0.14F, a).uv(u, v).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(luz)
                .normal(m3, 0.0F, 1.0F, 0.0F).endVertex();
    }

    /** Para la prueba en el juego: cuántas pisadas hay ahora. */
    public static int pisadas() {
        return HUELLAS.size();
    }
}
