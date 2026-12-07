package com.nova3.client.pociones;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.nova3.pociones.Pociones;
import com.nova3.pociones.PocionesRed;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Ecolocalización en el cliente de quien la lleva. Todo se ve negro (el mundo, el cielo, las criaturas y los nombres; el
 * HUD y la mano sí se ven) y cada sonido cercano lanza desde donde suena una onda que, al pasar, deja un momento dibujadas
 * en azul las aristas de los bloques y las siluetas de las criaturas que toca. La palmada (agacharse) la decide el
 * servidor y manda una onda más grande ({@link PocionesRed#ONDA}). La visión nocturna no lo anula: el negro se pone
 * encima de todo lo demás.
 *
 * <p>Rendimiento: ondas de como mucho {@link #RADIO_FUERTE} bloques, cada bloque se mira una sola vez (cuando el frente
 * de la onda pasa por él: solo se recorre la capa de la esfera), solo las caras que dan al aire, con tope de aristas, de
 * ondas a la vez y de ondas nuevas por tic. Las criaturas invisibles para uno no se revelan.
 */
public final class EcoCliente {

    private EcoCliente() {}

    public static final float VELOCIDAD = 0.7F, RADIO = 12.0F, RADIO_FUERTE = 20.0F;
    private static final int DURA_BLOQUE = 30, DURA_ENTE = 32, MAX_BLOQUES = 4000, MAX_ONDAS = 16;
    /** Cuántas ondas nuevas (de sonidos) pueden salir en un mismo tic; la palmada sale siempre. */
    private static final int MAX_NUEVAS_POR_TIC = 3;
    private static int nuevasEsteTic;
    private static final float CR = 0.45F, CG = 0.82F, CB = 1.0F;

    private static final class Onda {
        final double x, y, z;
        final float max;
        float r, rAntes;

        Onda(double x, double y, double z, float max) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.max = max;
        }
    }

    private static final List<Onda> ONDAS = new ArrayList<>();
    /** Bloques vistos: su posición y cuándo los tocó la onda. */
    private static final LinkedHashMap<Long, Integer> BLOQUES = new LinkedHashMap<>();
    /** Criaturas vistas: su número y cuándo las tocó la onda. */
    private static final Map<Integer, Integer> ENTES = new HashMap<>();
    private static int reloj;
    private static boolean oyendo, estaba;
    private static ClientLevel nivel;

    /** Para la prueba en el juego: ondas lanzadas desde que empezó. */
    public static int ondasLanzadas;

    public static void registrar() {
        ClientTickEvents.END_CLIENT_TICK.register(EcoCliente::tic);
        WorldRenderEvents.LAST.register(EcoCliente::dibujar);
        ClientPlayConnectionEvents.DISCONNECT.register((c, mc) -> mc.execute(EcoCliente::limpiar));
        ClientPlayNetworking.registerGlobalReceiver(PocionesRed.ONDA, (mc, conexion, b, respuesta) -> {
            double x = b.readDouble(), y = b.readDouble(), z = b.readDouble();
            boolean fuerte = b.readBoolean();
            mc.execute(() -> {
                if (activo()) onda(x, y, z, fuerte);
            });
        });
    }

    public static boolean activo() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && mc.player.hasEffect(Pociones.ECOLOCALIZACION.efecto);
    }

    /** Lanza una onda desde ahí (si no hay ya una recién salida del mismo sitio). */
    public static void onda(double x, double y, double z, boolean fuerte) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        float max = fuerte ? RADIO_FUERTE : RADIO;
        if (mc.player.distanceToSqr(x, y, z) > (max + 8) * (max + 8)) return;
        for (Onda o : ONDAS)
            if (o.r < VELOCIDAD * 3 && Math.abs(o.x - x) + Math.abs(o.y - y) + Math.abs(o.z - z) < 0.8D && o.max >= max) return;
        if (!fuerte && nuevasEsteTic >= MAX_NUEVAS_POR_TIC) return;
        nuevasEsteTic++;
        if (ONDAS.size() >= MAX_ONDAS) ONDAS.remove(0);
        ONDAS.add(new Onda(x, y, z, max));
        ondasLanzadas++;
    }

    /** Cada sonido que suena cerca (con sitio en el mundo) es una onda. */
    private static void oir(SoundInstance s) {
        if (s == null || s.isRelative() || s.getAttenuation() == SoundInstance.Attenuation.NONE || !activo()) return;
        onda(s.getX(), s.getY(), s.getZ(), false);
    }

    private static void tic(Minecraft mc) {
        nuevasEsteTic = 0;
        if (!oyendo && mc.getSoundManager() != null) {
            oyendo = true;
            mc.getSoundManager().addListener((sonido, eventos) -> oir(sonido));
        }
        if (mc.level != nivel) {
            limpiar();
            nivel = mc.level;
        }
        if (mc.level == null || mc.player == null) return;
        if (!activo()) {
            if (estaba) limpiar();
            return;
        }
        estaba = true;
        if (mc.isPaused()) return;
        reloj++;
        for (Iterator<Onda> it = ONDAS.iterator(); it.hasNext(); ) {
            Onda o = it.next();
            o.rAntes = o.r;
            o.r += VELOCIDAD;
            revelar(mc.level, o, o.rAntes, Math.min(o.r, o.max));
            if (o.r > o.max) it.remove();
        }
        BLOQUES.values().removeIf(t -> reloj - t > DURA_BLOQUE);
        ENTES.values().removeIf(t -> reloj - t > DURA_ENTE);
    }

    private static void limpiar() {
        ONDAS.clear();
        BLOQUES.clear();
        ENTES.clear();
        estaba = false;
    }

    /**
     * Los bloques (que dan al aire) y las criaturas que quedan entre r0 y r1 del centro de la onda. Solo se recorre esa
     * capa de la esfera: para cada columna (dx, dy) se calcula qué dz caen dentro.
     */
    private static void revelar(ClientLevel l, Onda o, float r0, float r1) {
        if (r1 <= r0) return;
        int R = Mth.ceil(r1);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos(), v = new BlockPos.MutableBlockPos();
        int cx = Mth.floor(o.x), cy = Mth.floor(o.y), cz = Mth.floor(o.z);
        double a = r0 * r0, b = r1 * r1;
        for (int dx = -R; dx <= R; dx++)
            for (int dy = -R; dy <= R; dy++) {
                double xy = dx * dx + dy * dy;
                if (xy >= b) continue;
                int zMin = xy >= a ? 0 : Mth.ceil(Math.sqrt(a - xy)), zMax = Mth.ceil(Math.sqrt(b - xy));
                for (int dz = zMin; dz <= zMax; dz++) {
                    double d = xy + dz * dz;
                    if (d < a || d >= b) continue;
                    mirar(l, m.set(cx + dx, cy + dy, cz + dz), v);
                    if (dz != 0) mirar(l, m.set(cx + dx, cy + dy, cz - dz), v);
                }
            }
        Minecraft mc = Minecraft.getInstance();
        for (Entity e : l.getEntities((Entity) null, new AABB(o.x - r1, o.y - r1, o.z - r1, o.x + r1, o.y + r1, o.z + r1),
                x -> x != mc.player && mc.player != null && !x.isInvisibleTo(mc.player))) {
            double d = e.position().add(0.0D, e.getBbHeight() * 0.5D, 0.0D).distanceToSqr(o.x, o.y, o.z);
            if (d >= a && d < b) ENTES.put(e.getId(), reloj);
        }
    }

    /** Apunta ese bloque si es sólido y da al aire. */
    private static void mirar(ClientLevel l, BlockPos.MutableBlockPos m, BlockPos.MutableBlockPos v) {
        BlockState s = l.getBlockState(m);
        if (s.isAir() || s.getCollisionShape(l, m).isEmpty()) return;
        boolean alAire = false;
        for (Direction dir : Direction.values())
            if (l.getBlockState(v.setWithOffset(m, dir)).isAir()) {
                alAire = true;
                break;
            }
        if (!alAire) return;
        long clave = m.asLong();
        BLOQUES.remove(clave);
        BLOQUES.put(clave, reloj);
        if (BLOQUES.size() > MAX_BLOQUES) {
            Iterator<Long> it = BLOQUES.keySet().iterator();
            it.next();
            it.remove();
        }
    }

    /** Para la prueba en el juego: cuántas aristas de bloques se ven ahora. */
    public static int bloquesVistos() {
        return BLOQUES.size();
    }

    // ------------------------------------------------------------------ dibujar

    private static void dibujar(WorldRenderContext c) {
        if (!activo()) return;
        Minecraft mc = Minecraft.getInstance();
        PoseStack vista = RenderSystem.getModelViewStack();
        vista.pushPose();
        vista.setIdentity();
        RenderSystem.applyModelViewMatrix();
        try {
            negro();
            if (!ONDAS.isEmpty() || !BLOQUES.isEmpty() || !ENTES.isEmpty())
                pintar(mc, c.matrixStack(), c.camera().getPosition(), c.tickDelta(), mc.renderBuffers().bufferSource());
        } finally {
            vista.popPose();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
        }
    }

    /** Tapa de negro todo lo dibujado hasta ahora sin tocar la profundidad: lo de después sigue chocando con el mundo. */
    private static void negro() {
        Matrix4f proyeccion = RenderSystem.getProjectionMatrix();
        VertexSorting orden = RenderSystem.getVertexSorting();
        RenderSystem.setProjectionMatrix(new Matrix4f(), VertexSorting.ORTHOGRAPHIC_Z);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.disableBlend();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        try {
            BufferBuilder b = Tesselator.getInstance().getBuilder();
            b.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            b.vertex(-1.0D, -1.0D, 0.0D).color(0, 0, 0, 255).endVertex();
            b.vertex(1.0D, -1.0D, 0.0D).color(0, 0, 0, 255).endVertex();
            b.vertex(1.0D, 1.0D, 0.0D).color(0, 0, 0, 255).endVertex();
            b.vertex(-1.0D, 1.0D, 0.0D).color(0, 0, 0, 255).endVertex();
            BufferUploader.drawWithShader(b.end());
        } finally {
            RenderSystem.setProjectionMatrix(proyeccion, orden);
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
        }
    }

    private static void pintar(Minecraft mc, PoseStack ps, Vec3 cam, float parcial, MultiBufferSource.BufferSource bs) {
        float nieblaIni = RenderSystem.getShaderFogStart(), nieblaFin = RenderSystem.getShaderFogEnd();
        RenderSystem.setShaderFogStart(1.0E6F);
        RenderSystem.setShaderFogEnd(1.0E6F + 1.0F);
        try {
            ps.pushPose();
            ps.translate(-cam.x, -cam.y, -cam.z);
            VertexConsumer vc = bs.getBuffer(RenderType.lines());
            BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
            for (Map.Entry<Long, Integer> b : BLOQUES.entrySet()) {
                float edad = reloj - b.getValue() + parcial;
                float a = edad < 4 ? 1.0F : Mth.clamp(1.0F - (edad - 4) / (DURA_BLOQUE - 4), 0.0F, 1.0F);
                m.set(b.getKey());
                LevelRenderer.renderLineBox(ps, vc, new AABB(m), CR, CG, CB, a * a);
            }
            if (mc.level != null)
                for (Map.Entry<Integer, Integer> en : ENTES.entrySet()) {
                    Entity e = mc.level.getEntity(en.getKey());
                    if (e == null || mc.player != null && e.isInvisibleTo(mc.player)) continue;
                    float a = Mth.clamp(1.0F - (reloj - en.getValue() + parcial) / DURA_ENTE, 0.0F, 1.0F);
                    AABB caja = e.getBoundingBox().move(Mth.lerp(parcial, e.xOld, e.getX()) - e.getX(),
                            Mth.lerp(parcial, e.yOld, e.getY()) - e.getY(), Mth.lerp(parcial, e.zOld, e.getZ()) - e.getZ());
                    LevelRenderer.renderLineBox(ps, vc, caja, 0.85F, 0.95F, 1.0F, a);
                }
            Matrix4f m4 = ps.last().pose();
            Matrix3f m3 = ps.last().normal();
            for (Onda o : ONDAS) {
                float r = Mth.lerp(parcial, o.rAntes, o.r);
                float a = Mth.clamp(1.0F - r / o.max, 0.0F, 1.0F) * 0.9F;
                for (int plano = 0; plano < 3; plano++) circulo(vc, m4, m3, o, r, plano, a);
            }
            ps.popPose();
            bs.endBatch(RenderType.lines());
        } finally {
            RenderSystem.setShaderFogStart(nieblaIni);
            RenderSystem.setShaderFogEnd(nieblaFin);
        }
    }

    /** Un círculo de la onda en uno de los tres planos. */
    private static void circulo(VertexConsumer vc, Matrix4f m4, Matrix3f m3, Onda o, float r, int plano, float a) {
        int n = 48;
        for (int i = 0; i < n; i++) {
            double a0 = i * Math.PI * 2 / n, a1 = (i + 1) * Math.PI * 2 / n;
            float[] p0 = punto(o, r, plano, a0), p1 = punto(o, r, plano, a1);
            float nx = p1[0] - p0[0], ny = p1[1] - p0[1], nz = p1[2] - p0[2];
            float l = Mth.sqrt(nx * nx + ny * ny + nz * nz);
            if (l < 1.0E-5F) continue;
            nx /= l;
            ny /= l;
            nz /= l;
            vc.vertex(m4, p0[0], p0[1], p0[2]).color(CR, CG, CB, a).normal(m3, nx, ny, nz).endVertex();
            vc.vertex(m4, p1[0], p1[1], p1[2]).color(CR, CG, CB, a).normal(m3, nx, ny, nz).endVertex();
        }
    }

    private static float[] punto(Onda o, float r, int plano, double ang) {
        float c = (float) (Math.cos(ang) * r), s = (float) (Math.sin(ang) * r);
        return switch (plano) {
            case 0 -> new float[]{(float) o.x + c, (float) o.y, (float) o.z + s};
            case 1 -> new float[]{(float) o.x + c, (float) o.y + s, (float) o.z};
            default -> new float[]{(float) o.x, (float) o.y + s, (float) o.z + c};
        };
    }
}
