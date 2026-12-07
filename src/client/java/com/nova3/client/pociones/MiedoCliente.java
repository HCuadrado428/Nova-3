package com.nova3.client.pociones;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nova3.pociones.Pociones;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Miedo: alucinaciones solo en el cliente de quien lo lleva. Nada de esto existe en el servidor ni lo ve nadie más.
 * <ul>
 *   <li><b>Sonidos falsos</b> a su alrededor, casi siempre a la espalda: pasos, un creeper que sisea, gruñidos, una
 *       puerta... y, con el fuerte, el latido.</li>
 *   <li><b>Mobs falsos</b>: un zombi, un esqueleto, un creeper o un enderman quieto a lo lejos, de reojo, mirándote. Si lo
 *       miras de frente un momento, te acercas o pasa un rato, ya no está (sin humo: no estaba). No se dibuja más que
 *       uno a la vez y no hace nada.</li>
 *   <li><b>Sombras</b> que cruzan por el borde de la pantalla, el verde enfermizo y la viñeta que late
 *       ({@link PantallaCliente}).</li>
 * </ul>
 * Con el fuerte todo es más seguido. Ningún efecto de pantalla parpadea deprisa: todo son fundidos lentos.
 */
public final class MiedoCliente {

    private MiedoCliente() {}

    private static final RandomSource AZAR = RandomSource.create();
    private static final EntityType<?>[] MOBS = {EntityType.ZOMBIE, EntityType.SKELETON, EntityType.CREEPER, EntityType.ENDERMAN};

    private static int esperaSonido = 60, esperaMob = 100, esperaLatido;
    /** El mob falso de ahora (o null), lo que le queda y cuánto lleva mirándolo de frente. */
    private static LivingEntity falso;
    private static int vidaFalso, mirado;
    private static ClientLevel nivel;

    /** Para la prueba en el juego: sonidos falsos sonados y mobs falsos que han aparecido. */
    public static int sonidos, apariciones;

    public static void registrar() {
        ClientTickEvents.END_CLIENT_TICK.register(MiedoCliente::tic);
        WorldRenderEvents.AFTER_ENTITIES.register(MiedoCliente::dibujar);
    }

    private static MobEffectInstance miedo() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player == null ? null : mc.player.getEffect(Pociones.MIEDO.efecto);
    }

    private static void tic(Minecraft mc) {
        if (mc.level != nivel) {
            falso = null;
            nivel = mc.level;
        }
        MobEffectInstance m = miedo();
        if (m == null || mc.level == null) {
            falso = null;
            return;
        }
        if (mc.isPaused()) return;
        boolean fuerte = m.getAmplifier() > 0;
        LocalPlayer yo = mc.player;
        if (--esperaSonido <= 0) {
            sonidoFalso(mc, yo);
            esperaSonido = (fuerte ? 70 : 140) + AZAR.nextInt(fuerte ? 120 : 200);
        }
        if (fuerte && --esperaLatido <= 0) {
            esperaLatido = 30;
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.WARDEN_HEARTBEAT, 1.0F, 0.35F));
        }
        if (falso != null) {
            vidaFalso--;
            boolean deFrente = mirandoA(yo, falso.position().add(0.0D, falso.getBbHeight() * 0.6D, 0.0D), 14.0D);
            mirado = deFrente ? mirado + 1 : 0;
            if (vidaFalso <= 0 || mirado > 6 || falso.distanceToSqr(yo) < 25.0D) falso = null;
        } else if (--esperaMob <= 0) {
            esperaMob = (fuerte ? 120 : 240) + AZAR.nextInt(fuerte ? 160 : 300);
            aparecer(mc, yo, fuerte);
        }
    }

    /** Si el jugador mira hacia ese punto (dentro de ese ángulo, en grados). */
    private static boolean mirandoA(LocalPlayer yo, Vec3 p, double grados) {
        Vec3 d = p.subtract(yo.getEyePosition()).normalize();
        return d.dot(yo.getViewVector(1.0F)) > Math.cos(Math.toRadians(grados));
    }

    private static void sonidoFalso(Minecraft mc, LocalPlayer yo) {
        SoundEvent[] sonidos = {SoundEvents.ZOMBIE_AMBIENT, SoundEvents.SKELETON_AMBIENT, SoundEvents.CREEPER_PRIMED, SoundEvents.SPIDER_AMBIENT,
                SoundEvents.STONE_STEP, SoundEvents.GRAVEL_STEP, SoundEvents.WOODEN_DOOR_OPEN, SoundEvents.ENDERMAN_AMBIENT,
                SoundEvents.WOODEN_DOOR_CLOSE};
        SoundEvent s = sonidos[AZAR.nextInt(sonidos.length)];
        // casi siempre a la espalda
        double giro = Math.toRadians(yo.getYRot() + 180.0F + (AZAR.nextFloat() - 0.5F) * 140.0F);
        double d = 4.0D + AZAR.nextDouble() * 8.0D;
        double x = yo.getX() - Math.sin(giro) * d, z = yo.getZ() + Math.cos(giro) * d;
        mc.getSoundManager().play(new SimpleSoundInstance(s, SoundSource.HOSTILE, 0.9F, 0.9F + AZAR.nextFloat() * 0.2F, AZAR,
                x, yo.getY() + 0.5D, z));
        sonidos++;
    }

    /** Un mob falso, quieto a lo lejos y de reojo (a un lado de la vista), en el suelo. */
    private static void aparecer(Minecraft mc, LocalPlayer yo, boolean fuerte) {
        float lado = (AZAR.nextBoolean() ? 1.0F : -1.0F) * (35.0F + AZAR.nextFloat() * 20.0F);
        double giro = Math.toRadians(yo.getYRot() + lado);
        double d = (fuerte ? 8.0D : 11.0D) + AZAR.nextDouble() * 6.0D;
        double x = yo.getX() - Math.sin(giro) * d, z = yo.getZ() + Math.cos(giro) * d;
        Double y = suelo(mc.level, x, yo.getY(), z);
        if (y == null) return;
        LivingEntity e = crear(mc.level, MOBS[AZAR.nextInt(MOBS.length)]);
        if (e == null) return;
        colocar(e, x, y, z, yo);
        falso = e;
        vidaFalso = 60 + AZAR.nextInt(80);
        mirado = 0;
        apariciones++;
    }

    private static LivingEntity crear(ClientLevel l, EntityType<?> tipo) {
        return tipo.create(l) instanceof LivingEntity v ? v : null;
    }

    private static void colocar(LivingEntity e, double x, double y, double z, LocalPlayer yo) {
        float mira = (float) Math.toDegrees(Math.atan2(yo.getZ() - z, yo.getX() - x)) - 90.0F;
        e.moveTo(x, y, z, mira, 0.0F);
        e.yBodyRot = e.yBodyRotO = mira;
        e.yHeadRot = e.yHeadRotO = mira;
    }

    /** La altura del suelo en esa columna cerca de esa altura (null si no hay dónde ponerse). */
    private static Double suelo(ClientLevel l, double x, double y0, double z) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int bx = Mth.floor(x), bz = Mth.floor(z);
        for (int y = Mth.floor(y0) + 3; y >= Mth.floor(y0) - 6; y--) {
            m.set(bx, y, bz);
            if (!l.getBlockState(m).getCollisionShape(l, m).isEmpty() && l.getBlockState(m.above()).getCollisionShape(l, m.above()).isEmpty()
                    && l.getBlockState(m.above(2)).getCollisionShape(l, m.above(2)).isEmpty())
                return (double) (y + 1);
        }
        return null;
    }

    private static void dibujar(WorldRenderContext c) {
        LivingEntity e = falso;
        if (e == null) return;
        Minecraft mc = Minecraft.getInstance();
        Vec3 cam = c.camera().getPosition();
        PoseStack ps = c.matrixStack();
        MultiBufferSource.BufferSource bs = mc.renderBuffers().bufferSource();
        int luz = mc.getEntityRenderDispatcher().getPackedLightCoords(e, c.tickDelta());
        mc.getEntityRenderDispatcher().render(e, e.getX() - cam.x, e.getY() - cam.y, e.getZ() - cam.z, e.getYRot(), c.tickDelta(), ps, bs, luz);
        bs.endBatch();
    }

    // ------------------------------------------------------------------ para la prueba en el juego

    /** Pone un mob falso ahí mismo (para la captura). */
    public static void aparecerEn(double x, double y, double z, EntityType<?> tipo) {
        Minecraft mc = Minecraft.getInstance();
        LivingEntity e = crear(mc.level, tipo);
        if (e == null) return;
        colocar(e, x, y, z, mc.player);
        falso = e;
        vidaFalso = 200;
        mirado = -1000;
        apariciones++;
    }

    /** Si ahora hay un mob falso (que el servidor no conoce). */
    public static LivingEntity falso() {
        return falso;
    }
}
