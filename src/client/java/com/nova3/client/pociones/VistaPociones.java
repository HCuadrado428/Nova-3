package com.nova3.client.pociones;

import com.nova3.admin.Etiquetas;
import com.nova3.pociones.EstadoPociones;
import com.nova3.pociones.Pociones;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Fantasma y camaleón vistos por los demás: cuánto se ve a cada criatura (de 0, nada, a 1, normal). Lo usan los mixins
 * de dibujo ({@code VistaPocionesMixin}, {@code SombraPocionesMixin} y las burbujitas). Quién lleva cada una lo dice
 * el servidor (la marca del estado); aquí solo se decide cómo se ve.
 * <ul>
 *   <li><b>Fantasma</b>: solo de reojo. Si cae en el borde de la pantalla de quien mira (entre el {@link #REOJO_DENTRO}
 *       y el {@link #REOJO_FUERA} de la distancia al borde) se ve tal cual; mirado de frente, nada (ni modelo, ni lo que
 *       lleva, ni sombra, ni nombre, ni burbujitas). Se mira en cada fotograma con la proyección de verdad.</li>
 *   <li><b>Camaleón</b>: quieto, casi transparente ({@link #CAMALEON_MIN}); al moverse se ve más (y de cerca, algo
 *       más). Sube deprisa y vuelve a bajar despacio. Por debajo de {@link #CON_CAPAS} no se le ven la armadura, lo
 *       que lleva en la mano ni el nombre.</li>
 * </ul>
 * Uno mismo se ve medio transparente (para saber que funciona) y un espectador lo ve todo. Los admins que pueden ver a
 * los que están en vanish siguen viendo el nombre. Un cliente trucado puede no hacer nada de esto: es solo dibujo.
 */
public final class VistaPociones {

    private VistaPociones() {}

    public static final float REOJO_DENTRO = 0.72F, REOJO_FUERA = 1.15F;
    public static final float CAMALEON_MIN = 0.12F, CAMALEON_CERCA = 0.35F, CON_CAPAS = 0.6F, UNO_MISMO = 0.45F;

    /** La proyección del último fotograma (para saber dónde cae cada cosa en la pantalla). */
    private static float m00 = 1.0F, m11 = 1.0F;
    /** Camaleón: de cada criatura, cuánto se ve ahora y en el tic anterior, y dónde estaba. */
    private static final Map<Integer, double[]> CAMALEONES = new HashMap<>();
    private static ClientLevel nivel;

    public static void registrar() {
        WorldRenderEvents.START.register(c -> {
            Matrix4f p = c.projectionMatrix();
            if (p != null && p.m00() != 0.0F && p.m11() != 0.0F) {
                m00 = Math.abs(p.m00());
                m11 = Math.abs(p.m11());
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(VistaPociones::tic);
    }

    /** Si esa criatura se esconde de alguna manera (fantasma o camaleón): sin burbujitas. */
    public static boolean seEsconde(LivingEntity e) {
        return EstadoPociones.tiene(e, Pociones.FANTASMA) || EstadoPociones.tiene(e, Pociones.CAMALEON);
    }

    /** Cuánto se ve esa criatura en este fotograma: 1 normal, 0 nada. */
    public static float alfa(LivingEntity e, float parcial) {
        if (!seEsconde(e)) return 1.0F;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.player.isSpectator()) return 1.0F;
        if (e == mc.player) return UNO_MISMO;
        float a = 1.0F;
        if (EstadoPociones.tiene(e, Pociones.FANTASMA) && !deReojo(mc.gameRenderer.getMainCamera(), e)) return 0.0F;
        if (EstadoPociones.tiene(e, Pociones.CAMALEON)) a = Math.min(a, camaleon(e, parcial));
        return a;
    }

    /** Si al dibujar esa criatura hay que quitarle el nombre de encima de la cabeza. */
    public static boolean sinNombre(LivingEntity e) {
        Minecraft mc = Minecraft.getInstance();
        return e != mc.player && !Etiquetas.clienteVeVanish && alfa(e, mc.getFrameTime()) < CON_CAPAS;
    }

    /**
     * Si cae en el borde de la vista: se pasa la dirección a la criatura a la pantalla (con la proyección del fotograma)
     * y se mira lo lejos que queda del centro, siendo 1 el borde. Detrás de la cámara, nunca.
     */
    public static boolean deReojo(Camera cam, Entity e) {
        Vec3 d = e.getBoundingBox().getCenter().subtract(cam.getPosition());
        Vector3f mira = cam.getLookVector(), arriba = cam.getUpVector(), izq = cam.getLeftVector();
        double z = d.x * mira.x() + d.y * mira.y() + d.z * mira.z();
        if (z <= 0.05D) return false;
        double x = d.x * izq.x() + d.y * izq.y() + d.z * izq.z();
        double y = d.x * arriba.x() + d.y * arriba.y() + d.z * arriba.z();
        double borde = Math.max(Math.abs(x / z * m00), Math.abs(y / z * m11));
        return borde >= REOJO_DENTRO && borde <= REOJO_FUERA;
    }

    private static float camaleon(LivingEntity e, float parcial) {
        double[] v = CAMALEONES.get(e.getId());
        if (v == null) return CAMALEON_MIN;
        return (float) Mth.lerp(parcial, v[1], v[0]);
    }

    private static void tic(Minecraft mc) {
        if (mc.level != nivel) {
            CAMALEONES.clear();
            nivel = mc.level;
        }
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        for (Iterator<Map.Entry<Integer, double[]>> it = CAMALEONES.entrySet().iterator(); it.hasNext(); ) {
            Entity e = mc.level.getEntity(it.next().getKey());
            if (!(e instanceof LivingEntity v) || !EstadoPociones.tiene(v, Pociones.CAMALEON)) it.remove();
        }
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof LivingEntity v) || !EstadoPociones.tiene(v, Pociones.CAMALEON)) continue;
            double[] s = CAMALEONES.computeIfAbsent(e.getId(), k -> new double[]{CAMALEON_MIN, CAMALEON_MIN, e.getX(), e.getY(), e.getZ()});
            double dx = e.getX() - s[2], dy = e.getY() - s[3], dz = e.getZ() - s[4];
            s[2] = e.getX();
            s[3] = e.getY();
            s[4] = e.getZ();
            double rapidez = Math.sqrt(dx * dx + dy * dy * 0.3D + dz * dz);
            double objetivo = Mth.clamp(CAMALEON_MIN + rapidez * 4.5D, CAMALEON_MIN, 1.0D);
            if (v.swinging) objetivo = Math.max(objetivo, 0.7D);
            if (e.distanceToSqr(mc.player) < 9.0D) objetivo = Math.max(objetivo, CAMALEON_CERCA);
            s[1] = s[0];
            s[0] += objetivo > s[0] ? Math.min(0.25D, objetivo - s[0]) : Math.max(-0.04D, objetivo - s[0]);
        }
    }

    /** Para la prueba en el juego: cuánto se ve ahora a esa criatura con camaleón. */
    public static float camaleonAhora(LivingEntity e) {
        return camaleon(e, 1.0F);
    }
}
