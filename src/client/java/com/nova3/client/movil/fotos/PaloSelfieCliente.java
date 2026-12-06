package com.nova3.client.movil.fotos;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.nova3.Nova3;
import com.nova3.movil.fotos.Selfies;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityFeatureRendererRegistrationCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * El palo selfie que se ve: quien se hace un selfie con palo lo sostiene extendido en la mano levantada, con el móvil
 * (de su color) sujeto en la punta mirándole. La cámara del selfie sale de la punta, así que en el propio visor se ve
 * el palo saliendo de la mano hacia la cámara, cortado por el borde, como en una foto de verdad.
 *
 * <p><b>Cómo se coloca.</b> Al posar el modelo ({@link SelfiesCliente#posar}) se calcula, en el mundo, dónde está el
 * móvil: el mismo encuadre del selfie ({@link EncuadreSelfie}), a la distancia elegida con la rueda (la propia) o a la
 * del palo de siempre (la de los demás, que no se reparte). El móvil se pone de forma que su cámara de delante quede
 * justo ahí, y el palo se engancha a la pinza por debajo del móvil (como los de verdad: la pantalla mira al jugador y
 * el palo llega por abajo), así que, visto desde la cámara, el palo entra por abajo. Todo se pasa al espacio del modelo del jugador. El brazo no apunta a la punta, sino algo por
 * debajo y hacia fuera ({@link #BRAZO_BAJA}, {@link #BRAZO_FUERA}), con la muñeca doblada: así, visto desde el móvil, el
 * puño queda junto al hombro, por debajo de la cara, en vez de taparla. La capa ({@link Capa}) dibuja desde la mano
 * hasta la punta: el mango, tres tramos cada vez más finos y, a los demás,
 * la pinza con el móvil. El largo sale solo: es lo que haya de la mano a la punta.
 */
public final class PaloSelfieCliente {

    private PaloSelfieCliente() {}

    public static final ResourceLocation TEXTURA = Nova3.id("textures/entity/palo_selfie.png");
    /** Lo que mide un bloque del mundo en el espacio del modelo del jugador (que se dibuja a 0,9375). */
    private static final float MODELO = 0.9375F;
    /** El tamaño del móvil de la punta, en el espacio del modelo (1 = un objeto entero, de 16 píxeles). */
    static final float ESCALA_MOVIL = 0.42F;
    /** Dónde tiene el móvil la cámara de delante respecto a su centro (bloques): hacia arriba y hacia la pantalla. */
    static final double LENTE_ARRIBA = 6.0D / 16.0D * ESCALA_MOVIL * MODELO, LENTE_DELANTE = 0.6D / 16.0D * ESCALA_MOVIL * MODELO;
    /** Medio alto y medio ancho del móvil de la punta, en el espacio del modelo. */
    static final float MEDIO_ALTO = 6.5F / 16.0F * ESCALA_MOVIL, MEDIO_ANCHO = 3.5F / 16.0F * ESCALA_MOVIL;
    /** Dónde se engancha el palo: por debajo del borde de abajo del móvil y un poco por detrás de la pantalla (bloques). */
    static final double PINZA_DEBAJO = (MEDIO_ALTO + 0.035F) * MODELO, PINZA_DETRAS = 0.015D;
    /** Adónde apunta el brazo: lo que queda por debajo de la punta del palo y hacia fuera (bloques). */
    static final double BRAZO_BAJA = 0.6D, BRAZO_FUERA = 0.35D;

    /** Lo calculado al posar al último jugador con palo (en el espacio de su modelo), para su capa. */
    record Pose(Player jugador, Vector3f punta, Vector3f movil, Vector3f adelante, Vector3f arriba, Quaternionf giro) {}

    private static Pose ultima;

    static void registrar() {
        LivingEntityFeatureRendererRegistrationCallback.EVENT.register((tipo, renderer, ayudante, contexto) -> {
            if (renderer instanceof PlayerRenderer jugador) ayudante.register(new Capa(jugador));
        });
    }

    /** Si está de pie, sentado o agachado (nadando, volando con élitros o montado en un animal, el palo no cuadraría). */
    private static boolean posturaNormal(Player j) {
        return j.isAlive() && !j.isFallFlying() && !j.isVisuallySwimming() && !j.isAutoSpinAttack() && !j.isSleeping()
                && !(j.getVehicle() instanceof LivingEntity);
    }

    /**
     * Apunta el brazo a la punta del palo y apunta dónde va todo para la capa. {@code parcial} es la fracción del tic
     * que se está dibujando. @return si se ha podido (si no, se posa como con la mano y no se dibuja el palo)
     */
    static boolean posar(Player j, ModelPart brazo, boolean derecho, float parcial) {
        ultima = null;
        if (!posturaNormal(j)) return false;
        boolean yo = j == Minecraft.getInstance().player;
        double d = yo ? CamaraCliente.distancia : CamaraCliente.DIST_PALO;
        EncuadreSelfie.Encuadre e = EncuadreSelfie.calcular(j.level(), j, parcial, d, derecho);
        double y = Math.toRadians(e.yaw()), p = Math.toRadians(e.pitch());
        // hacia donde mira la cámara (al jugador) y su «arriba»
        Vec3 adelante = new Vec3(-Math.sin(y) * Math.cos(p), -Math.sin(p), Math.cos(y) * Math.cos(p));
        Vec3 arriba = new Vec3(-Math.sin(y) * Math.sin(p), Math.cos(p), Math.cos(y) * Math.sin(p));
        Vec3 centro = e.posicion().subtract(arriba.scale(LENTE_ARRIBA)).subtract(adelante.scale(LENTE_DELANTE));
        Vec3 punta = centro.subtract(arriba.scale(PINZA_DEBAJO)).subtract(adelante.scale(PINZA_DETRAS));

        float cuerpo = Mth.rotLerp(parcial, j.yBodyRotO, j.yBodyRot);
        Vector3f puntaM = aModelo(j, parcial, cuerpo, punta), centroM = aModelo(j, parcial, cuerpo, centro);
        Vector3f adelanteM = direccion(cuerpo, adelante), arribaM = direccion(cuerpo, arriba);

        // el brazo, del hombro hacia algo por debajo y por fuera de la punta (el brazo baja por su +Y: con xRot
        // negativo se levanta hacia delante)
        double yaw = Math.toRadians(j.getViewYRot(parcial)), fuera = derecho ? BRAZO_FUERA : -BRAZO_FUERA;
        Vec3 apunta = punta.add(-Math.cos(yaw) * fuera, -BRAZO_BAJA, -Math.sin(yaw) * fuera);
        Vector3f dir = aModelo(j, parcial, cuerpo, apunta).sub(brazo.x / 16.0F, brazo.y / 16.0F, brazo.z / 16.0F);
        if (dir.lengthSquared() < 1.0E-6F) return false;
        dir.normalize();
        brazo.xRot = -(float) Math.acos(Mth.clamp(dir.y, -1.0F, 1.0F));
        brazo.yRot = (float) Math.atan2(-dir.x, -dir.z);
        brazo.zRot = 0.0F;

        // el móvil: su derecha, su arriba y su pantalla (que mira al jugador)
        Vector3f derecha = new Vector3f(arribaM).cross(adelanteM).normalize();
        Quaternionf giro = new Quaternionf().setFromNormalized(new Matrix3f(derecha, arribaM, adelanteM));
        ultima = new Pose(j, puntaM, centroM, adelanteM, arribaM, giro);
        return true;
    }

    /** Un punto del mundo en el espacio del modelo de ese jugador (como lo coloca su renderer: girado, volteado y a escala). */
    private static Vector3f aModelo(Player j, float parcial, float cuerpo, Vec3 mundo) {
        double x = Mth.lerp(parcial, j.xOld, j.getX()), y = Mth.lerp(parcial, j.yOld, j.getY()) + (j.isCrouching() ? -0.125D : 0.0D),
                z = Mth.lerp(parcial, j.zOld, j.getZ());
        Vector3f v = new Vector3f((float) (mundo.x - x), (float) (mundo.y - y), (float) (mundo.z - z));
        v.rotateY(-(180.0F - cuerpo) * Mth.DEG_TO_RAD);
        v.mul(-1.0F / MODELO, -1.0F / MODELO, 1.0F / MODELO);
        return v.add(0.0F, 1.501F, 0.0F);
    }

    /** Una dirección del mundo en el espacio del modelo. */
    private static Vector3f direccion(float cuerpo, Vec3 d) {
        Vector3f v = new Vector3f((float) d.x, (float) d.y, (float) d.z).rotateY(-(180.0F - cuerpo) * Mth.DEG_TO_RAD);
        return v.mul(-1.0F, -1.0F, 1.0F).normalize();
    }

    /** La capa del jugador que dibuja el palo (y, a los demás, el móvil en la punta). */
    static final class Capa extends RenderLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {

        /** Los trozos de la textura (columnas de 4 píxeles): mango, metal, anillas y pinza. */
        private static final float U_MANGO = 0.0F, U_METAL = 0.25F, U_ANILLA = 0.5F, U_PINZA = 0.75F;

        Capa(RenderLayerParent<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> padre) {
            super(padre);
        }

        @Override
        public void render(PoseStack ps, MultiBufferSource buffers, int luz, AbstractClientPlayer j, float paso, float cuantoPaso,
                           float parcial, float edad, float yawCabeza, float pitchCabeza) {
            Pose p = ultima;
            if (p == null || p.jugador() != j || j.isInvisible() || SelfiesCliente.modo(j) != Selfies.PALO) return;
            boolean derecho = SelfiesCliente.brazo(j) == HumanoidArm.RIGHT;
            ModelPart brazo = derecho ? getParentModel().rightArm : getParentModel().leftArm;
            Matrix4f b = new Matrix4f().translate(brazo.x / 16.0F, brazo.y / 16.0F, brazo.z / 16.0F)
                    .rotateZYX(brazo.zRot, brazo.yRot, brazo.xRot);
            // desde el puño (el mango asoma un poco por debajo) hasta la punta
            Vector3f puno = b.transformPosition(new Vector3f((derecho ? -0.75F : 0.75F) / 16.0F, 9.5F / 16.0F, 0.0F));
            Vector3f eje = new Vector3f(p.punta()).sub(puno);
            if (eje.length() < 0.3F) return;
            eje.normalize();
            Vector3f inicio = new Vector3f(puno).sub(new Vector3f(eje).mul(0.1F));
            float largo = inicio.distance(p.punta());

            VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURA));
            PoseStack.Pose pose = ps.last();
            Vector3f ref = p.arriba();
            // el mango (sale un poco del puño) y tres tramos, cada uno más fino, con su anilla al empezar
            float mango = Math.min(0.42F, largo * 0.45F);
            caja(vc, pose, punto(inicio, eje, 0.0F), punto(inicio, eje, mango), 0.032F, ref, U_MANGO, luz);
            float[] radios = {0.022F, 0.017F, 0.013F};
            float tramo = (largo - mango) / radios.length;
            for (int i = 0; i < radios.length; i++) {
                float a = mango + i * tramo;
                caja(vc, pose, punto(inicio, eje, a), punto(inicio, eje, a + tramo), radios[i], ref, U_METAL, luz);
                caja(vc, pose, punto(inicio, eje, a), punto(inicio, eje, a + 0.03F), radios[i] + 0.006F, ref, U_ANILLA, luz);
            }

            // en mi propio selfie el móvil es la cámara: ni pinza ni móvil (se verían por dentro)
            if (j == Minecraft.getInstance().player) return;
            // la pinza: una barra bajo el móvil, que llega a la punta del palo, y dos mordazas que suben por los lados
            float ancho = MEDIO_ANCHO + 0.014F;
            Vector3f derecha = new Vector3f(p.arriba()).cross(p.adelante()).normalize();
            Vector3f base = new Vector3f(p.movil()).sub(new Vector3f(p.arriba()).mul(MEDIO_ALTO + 0.014F))
                    .sub(new Vector3f(p.adelante()).mul(0.01F));
            caja(vc, pose, new Vector3f(base).sub(new Vector3f(derecha).mul(ancho)), new Vector3f(base).add(new Vector3f(derecha).mul(ancho)),
                    0.014F, p.adelante(), U_PINZA, luz);
            caja(vc, pose, p.punta(), base, 0.018F, p.adelante(), U_PINZA, luz);
            for (int s = -1; s <= 1; s += 2) {
                Vector3f lado = new Vector3f(base).add(new Vector3f(derecha).mul(s * ancho));
                caja(vc, pose, lado, new Vector3f(lado).add(new Vector3f(p.arriba()).mul(MEDIO_ALTO)), 0.012F, p.adelante(), U_PINZA, luz);
            }
            ps.pushPose();
            ps.translate(p.movil().x, p.movil().y, p.movil().z);
            ps.mulPose(p.giro());
            ps.scale(ESCALA_MOVIL, ESCALA_MOVIL, ESCALA_MOVIL);
            Minecraft.getInstance().getEntityRenderDispatcher().getItemInHandRenderer()
                    .renderItem(j, SelfiesCliente.movil(j), ItemDisplayContext.NONE, false, ps, buffers, luz);
            ps.popPose();
        }

        private static Vector3f punto(Vector3f inicio, Vector3f eje, float t) {
            return new Vector3f(eje).mul(t).add(inicio);
        }

        /** Una barra de sección cuadrada de {@code a} a {@code b}, con la columna de la textura que empieza en {@code u}. */
        private static void caja(VertexConsumer vc, PoseStack.Pose pose, Vector3f a, Vector3f b, float r, Vector3f ref, float u, int luz) {
            Vector3f eje = new Vector3f(b).sub(a);
            float largo = eje.length();
            if (largo < 1.0E-4F) return;
            eje.div(largo);
            Vector3f x = new Vector3f(eje).cross(ref);
            if (x.lengthSquared() < 1.0E-6F) x = new Vector3f(eje).cross(Math.abs(eje.x) < 0.9F ? 1.0F : 0.0F, Math.abs(eje.x) < 0.9F ? 0.0F : 1.0F, 0.0F);
            x.normalize().mul(r);
            Vector3f y = new Vector3f(eje).cross(x).normalize().mul(r);
            float u1 = u + 0.25F;
            // las cuatro caras de los lados y las dos tapas
            for (int k = 0; k < 4; k++) {
                Vector3f s0 = esquina(x, y, k), s1 = esquina(x, y, k + 1);
                Vector3f n = new Vector3f(s0).add(s1).normalize();
                cara(vc, pose, new Vector3f(a).add(s0), new Vector3f(b).add(s0), new Vector3f(b).add(s1), new Vector3f(a).add(s1), n, u, u1, luz);
            }
            Vector3f[] c = new Vector3f[4];
            for (int k = 0; k < 4; k++) c[k] = esquina(x, y, k);
            Vector3f atras = new Vector3f(eje).negate();
            cara(vc, pose, new Vector3f(a).add(c[0]), new Vector3f(a).add(c[1]), new Vector3f(a).add(c[2]), new Vector3f(a).add(c[3]), atras, u, u1, luz);
            cara(vc, pose, new Vector3f(b).add(c[3]), new Vector3f(b).add(c[2]), new Vector3f(b).add(c[1]), new Vector3f(b).add(c[0]), eje, u, u1, luz);
        }

        /** Las esquinas de la sección, en orden: (+x+y), (-x+y), (-x-y), (+x-y). */
        private static Vector3f esquina(Vector3f x, Vector3f y, int k) {
            int i = k & 3;
            float sx = i == 0 || i == 3 ? 1.0F : -1.0F, sy = i < 2 ? 1.0F : -1.0F;
            return new Vector3f(x).mul(sx).add(new Vector3f(y).mul(sy));
        }

        private static void cara(VertexConsumer vc, PoseStack.Pose pose, Vector3f p0, Vector3f p1, Vector3f p2, Vector3f p3, Vector3f n,
                                 float u0, float u1, int luz) {
            vertice(vc, pose, p0, u0, 0.0F, n, luz);
            vertice(vc, pose, p1, u0, 1.0F, n, luz);
            vertice(vc, pose, p2, u1, 1.0F, n, luz);
            vertice(vc, pose, p3, u1, 0.0F, n, luz);
        }

        private static void vertice(VertexConsumer vc, PoseStack.Pose pose, Vector3f p, float u, float v, Vector3f n, int luz) {
            vc.vertex(pose.pose(), p.x, p.y, p.z)
                    .color(255, 255, 255, 255)
                    .uv(u, v)
                    .overlayCoords(OverlayTexture.NO_OVERLAY)
                    .uv2(luz)
                    .normal(pose.normal(), n.x, n.y, n.z)
                    .endVertex();
        }
    }
}
