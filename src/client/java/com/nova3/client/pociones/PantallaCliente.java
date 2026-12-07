package com.nova3.client.pociones;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.nova3.Nova3;
import com.nova3.client.mixin.PostChainAccessor;
import com.nova3.pociones.PocionNova;
import com.nova3.pociones.Pociones;
import com.nova3.pociones.Rarezas;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.EffectInstance;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Los efectos de pantalla de las pociones, solo en el cliente de quien la toma (quién la lleva lo decide el servidor:
 * aquí se mira el efecto del propio jugador). Son shaders de pantalla del juego ({@link PostChain}) con sus programas en
 * {@code assets/minecraft/shaders/program/nova3_*} (los de pantalla no aceptan otro espacio de nombres en 1.20.1) y sus
 * cadenas en {@code assets/nova3/shaders/post/}:
 * <ul>
 *   <li><b>sepia</b> (la fuerte, blanco y negro) y <b>ciego al color</b> (deuteranopía, la más común);</li>
 *   <li><b>estática</b>: grano, líneas que saltan y colores separados, a ráfagas, con su chisporroteo;</li>
 *   <li><b>miedo</b>: verde enfermizo, la imagen que ondula, la viñeta que late y sombras que cruzan por el borde (lo
 *       demás del miedo, en {@link MiedoCliente});</li>
 *   <li><b>visión térmica</b>: el mundo en tonos fríos; se aplica antes que los contornos de calor
 *       ({@link TermicaCliente}) para que estos se vean de su color.</li>
 * </ul>
 * Los de después del mundo se aplican tras dibujar el mundo y la mano, y antes del HUD ({@code PantallaPocionesMixin}).
 * Lo que mueve o deforma la imagen va con el ajuste «Efectos de distorsión». Con un paquete de shaders de Iris en uso se
 * apagan (se avisa una vez) para no romper su dibujo; los contornos de la térmica y lo del HUD siguen. Si un shader no se
 * puede cargar, se apaga ese y se apunta en el registro ({@link #fallos()}); al recargar los recursos se cierran todos y
 * se vuelven a intentar. Si una cadena falla a medio crear, {@code PostChainCargaMixin} cierra lo que ya había hecho.
 *
 * <p>El <b>sedante</b> no usa shaders: párpados que se cierran a ratos y, el fuerte, pantalla negra (antes del HUD, así
 * que esconder el HUD no lo quita) con «Zzz…».
 */
public final class PantallaCliente {

    private PantallaCliente() {}

    /** Un shader de pantalla: su cadena (se crea al usarlo y se libera al rato de no usarlo). */
    private static final class Efecto {
        final String nombre;
        final ResourceLocation ruta;
        PostChain cadena;
        int ancho, alto, sinUso;
        boolean fallo;

        Efecto(String nombre) {
            this.nombre = nombre;
            this.ruta = Nova3.id("shaders/post/" + nombre + ".json");
        }
    }

    private static final Efecto SEPIA = new Efecto("sepia"), CIEGO = new Efecto("ciego_al_color"), ESTATICA = new Efecto("estatica"),
            MIEDO = new Efecto("miedo"), TERMICA = new Efecto("vision_termica");
    private static final Efecto[] TODOS = {SEPIA, CIEGO, ESTATICA, MIEDO, TERMICA};
    private static final List<String> FALLOS = new ArrayList<>();
    private static final RandomSource AZAR = RandomSource.create();

    private static boolean iris, avisadoIris;
    private static int miraIris;
    /** Estática: la ráfaga de ahora (fuerza y tics que le quedan) y cuánto falta para la siguiente. */
    private static float rafaga;
    private static int rafagaQueda, rafagaEspera = 40;
    /** Miedo: la sombra que cruza (de 0 a 1; negativo si no hay) y por qué lado. */
    private static float sombra = -1.0F, sombraAntes = -1.0F, ladoSombra;
    private static int esperaSombra = 100;
    /** Sedante: tics desde que empezó a dormir (para el fundido a negro). */
    private static int dormido;
    /** Térmica: donde se guarda la profundidad mientras se aplica su shader. */
    private static TextureTarget profundidad;

    public static void registrar() {
        ClientTickEvents.END_CLIENT_TICK.register(PantallaCliente::tic);
        // la térmica, antes que los contornos de calor (que el juego pone después del mundo)
        WorldRenderEvents.LAST.register(c -> {
            if (TermicaCliente.activa()) termica(c.tickDelta());
        });
        HudRenderCallback.EVENT.register(PantallaCliente::hud);
        ClientPlayConnectionEvents.DISCONNECT.register((c, mc) -> mc.execute(() -> {
            for (Efecto e : TODOS) cerrar(e);
            avisadoIris = false;
        }));
        // al recargar los recursos (F3+T, otro paquete de recursos) se cierran y se vuelven a intentar todos
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new SimpleSynchronousResourceReloadListener() {
            @Override
            public ResourceLocation getFabricId() {
                return Nova3.id("pociones_pantalla");
            }

            @Override
            public void onResourceManagerReload(ResourceManager recursos) {
                reiniciar();
            }
        });
    }

    /** Cierra todas las cadenas y les quita la marca de fallo (se vuelven a cargar al usarlas). */
    public static void reiniciar() {
        for (Efecto e : TODOS) {
            cerrar(e);
            e.fallo = false;
        }
    }

    /**
     * La térmica se aplica en {@code WorldRenderEvents.LAST} (antes de los contornos de calor) y el shader borra la
     * profundidad de la imagen principal: se guarda antes y se repone después, para que lo que se dibuje luego en
     * {@code LAST} (otros mods, las huellas) siga quedando detrás de las paredes.
     */
    private static void termica(float parcial) {
        if (TERMICA.fallo || irisActivo()) return;
        RenderTarget principal = Minecraft.getInstance().getMainRenderTarget();
        if (profundidad == null || profundidad.width != principal.width || profundidad.height != principal.height) {
            soltarProfundidad();
            profundidad = new TextureTarget(principal.width, principal.height, true, Minecraft.ON_OSX);
        }
        profundidad.copyDepthFrom(principal);
        try {
            aplicar(TERMICA, parcial, ef -> {});
        } finally {
            principal.copyDepthFrom(profundidad);
            principal.bindWrite(true);
        }
    }

    private static void soltarProfundidad() {
        if (profundidad != null) {
            profundidad.destroyBuffers();
            profundidad = null;
        }
    }

    /** Tras el mundo y la mano, antes del HUD (lo llama {@code PantallaPocionesMixin}). */
    public static void trasMundo(float parcial) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        float distorsion = mc.options.screenEffectScale().get().floatValue();
        float reloj = (mc.level.getGameTime() % 24000L + parcial) / 20.0F;
        MobEffectInstance miedo = mc.player.getEffect(Pociones.MIEDO.efecto);
        if (miedo != null) {
            float k = (miedo.getAmplifier() > 0 ? 1.0F : 0.6F) * entrada(miedo);
            float latido = latido(reloj, miedo.getAmplifier() > 0 ? 1.6F : 1.1F);
            float s = Mth.lerp(parcial, sombraAntes, sombra);
            aplicar(MIEDO, parcial, ef -> {
                ef.safeGetUniform("Intensidad").set(k);
                ef.safeGetUniform("Distorsion").set(distorsion);
                ef.safeGetUniform("Reloj").set(reloj);
                ef.safeGetUniform("Latido").set(latido);
                ef.safeGetUniform("Sombra").set(s);
                ef.safeGetUniform("LadoSombra").set(ladoSombra);
            });
        }
        MobEffectInstance estatica = mc.player.getEffect(Pociones.ESTATICA.efecto);
        if (estatica != null) {
            // las ráfagas (el parpadeo) van con el ajuste «Efectos de distorsión»; el grano, en el shader
            float k = (0.22F + rafaga * distorsion) * entrada(estatica);
            aplicar(ESTATICA, parcial, ef -> {
                ef.safeGetUniform("Intensidad").set(k);
                ef.safeGetUniform("Distorsion").set(distorsion);
                ef.safeGetUniform("Reloj").set(reloj);
            });
        }
        MobEffectInstance sepia = mc.player.getEffect(Pociones.SEPIA.efecto);
        if (sepia != null) {
            float gris = sepia.getAmplifier() > 0 ? 1.0F : 0.0F, k = entrada(sepia);
            aplicar(SEPIA, parcial, ef -> {
                ef.safeGetUniform("Gris").set(gris);
                ef.safeGetUniform("Intensidad").set(k);
            });
        }
        MobEffectInstance ciego = mc.player.getEffect(Pociones.CIEGO_AL_COLOR.efecto);
        if (ciego != null) {
            float k = entrada(ciego);
            aplicar(CIEGO, parcial, ef -> ef.safeGetUniform("Intensidad").set(k));
        }
        sedante(mc, parcial);
    }

    /** Entra y sale poco a poco (el primer y el último par de segundos). */
    private static float entrada(MobEffectInstance i) {
        if (i.isInfiniteDuration()) return 1.0F;
        return Mth.clamp(i.getDuration() / 40.0F, 0.0F, 1.0F);
    }

    /** Un latido (dos golpes seguidos) cada tanto: de 0 a 1. */
    private static float latido(float segundos, float porSegundo) {
        float f = (segundos * porSegundo) % 1.0F;
        float a = Math.max(0.0F, 1.0F - Math.abs(f - 0.05F) * 12.0F), b = Math.max(0.0F, 1.0F - Math.abs(f - 0.25F) * 14.0F) * 0.7F;
        return Math.min(1.0F, a + b);
    }

    private static void aplicar(Efecto ef, float parcial, Consumer<EffectInstance> uniformes) {
        if (ef.fallo || irisActivo()) return;
        Minecraft mc = Minecraft.getInstance();
        RenderTarget principal = mc.getMainRenderTarget();
        try {
            int w = principal.width, h = principal.height;
            if (ef.cadena == null) {
                ef.cadena = new PostChain(mc.getTextureManager(), mc.getResourceManager(), principal, ef.ruta);
                ef.cadena.resize(w, h);
                ef.ancho = w;
                ef.alto = h;
                Nova3.LOG.info("[nova3] Shader de pantalla de la poción cargado: {}", ef.nombre);
            } else if (ef.ancho != w || ef.alto != h) {
                ef.cadena.resize(w, h);
                ef.ancho = w;
                ef.alto = h;
            }
            ef.sinUso = 0;
            for (PostPass p : ((PostChainAccessor) ef.cadena).nova3$pasadas()) uniformes.accept(p.getEffect());
            RenderSystem.disableBlend();
            RenderSystem.disableDepthTest();
            RenderSystem.resetTextureMatrix();
            ef.cadena.process(parcial);
        } catch (Exception ex) {
            ef.fallo = true;
            cerrar(ef);
            FALLOS.add(ef.nombre + ": " + ex);
            Nova3.LOG.error("[nova3] No se pudo usar el shader de pantalla de la poción {}: se apaga", ef.nombre, ex);
        } finally {
            principal.bindWrite(true);
            RenderSystem.enableDepthTest();
        }
    }

    private static void cerrar(Efecto ef) {
        if (ef == TERMICA) soltarProfundidad();
        if (ef.cadena != null) {
            try {
                ef.cadena.close();
            } catch (Exception ignorada) {
                // ya estaba cerrada
            }
            ef.cadena = null;
        }
    }

    // ------------------------------------------------------------------ Iris

    /** Si hay un paquete de shaders de Iris en uso (entonces no se ponen los de las pociones). */
    public static boolean irisActivo() {
        return iris;
    }

    private static boolean mirarIris() {
        if (!FabricLoader.getInstance().isModLoaded("iris")) return false;
        try {
            Class<?> c = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            Object api = c.getMethod("getInstance").invoke(null);
            return (Boolean) c.getMethod("isShaderPackInUse").invoke(api);
        } catch (Throwable t) {
            // una versión de Iris que no conocemos: por si acaso, como si lo hubiera
            return true;
        }
    }

    // ------------------------------------------------------------------ cada tic

    private static void tic(Minecraft mc) {
        if (mc.player == null || mc.level == null) return;
        if (--miraIris <= 0) {
            miraIris = 40;
            iris = mirarIris();
        }
        boolean alguno = mc.player.hasEffect(Pociones.SEPIA.efecto) || mc.player.hasEffect(Pociones.CIEGO_AL_COLOR.efecto)
                || mc.player.hasEffect(Pociones.ESTATICA.efecto) || mc.player.hasEffect(Pociones.MIEDO.efecto) || TermicaCliente.activa();
        if (iris && alguno && !avisadoIris) {
            avisadoIris = true;
            mc.player.displayClientMessage(Component.translatable("pociones.nova3.iris"), true);
        }
        // las cadenas que no se usan se liberan al rato
        for (Efecto e : TODOS)
            if (e.cadena != null && ++e.sinUso > 100) cerrar(e);
        if (mc.isPaused()) return;
        ticEstatica(mc);
        ticSombra(mc);
        dormido = Rarezas.dormido(mc.player) ? dormido + 1 : 0;
    }

    private static void ticEstatica(Minecraft mc) {
        if (!mc.player.hasEffect(Pociones.ESTATICA.efecto)) {
            rafaga = 0.0F;
            rafagaQueda = 0;
            return;
        }
        if (rafagaQueda > 0) {
            rafagaQueda--;
            rafaga = 0.35F + AZAR.nextFloat() * 0.65F;
            if (rafagaQueda == 0) rafaga = 0.0F;
        } else if (--rafagaEspera <= 0) {
            rafagaQueda = 6 + AZAR.nextInt(16);
            rafagaEspera = 40 + AZAR.nextInt(120);
            mc.getSoundManager().play(SimpleSoundInstance.forUI(Pociones.INTERFERENCIA, 0.8F + AZAR.nextFloat() * 0.4F, 0.6F));
        }
    }

    private static void ticSombra(Minecraft mc) {
        MobEffectInstance miedo = mc.player.getEffect(Pociones.MIEDO.efecto);
        sombraAntes = sombra;
        if (miedo == null) {
            sombra = sombraAntes = -1.0F;
            return;
        }
        if (sombra >= 0.0F) {
            sombra += 0.04F;
            if (sombra > 1.0F) sombra = sombraAntes = -1.0F;
        } else if (--esperaSombra <= 0) {
            sombra = sombraAntes = 0.0F;
            ladoSombra = AZAR.nextBoolean() ? 1.0F : 0.0F;
            esperaSombra = (miedo.getAmplifier() > 0 ? 80 : 160) + AZAR.nextInt(160);
        }
    }

    // ------------------------------------------------------------------ sedante (sin shaders, antes del HUD: F1 no lo quita)

    /** Flojo: un velo y los párpados, que se cierran a ratos (cada 4 s, uno de cada tres más largo). Dormido: negro. */
    private static void sedante(Minecraft mc, float parcial) {
        if (!mc.player.hasEffect(Pociones.SEDANTE.efecto)) return;
        if (dormido > 0) {
            velo(-1.0F, -1.0F, 1.0F, 1.0F, 0.0F, 0.0F, 0.0F, Mth.clamp((dormido + parcial) / 30.0F, 0.0F, 1.0F));
            return;
        }
        velo(-1.0F, -1.0F, 1.0F, 1.0F, 0.0F, 0.0F, 0.06F, 0.16F);
        float t = mc.level.getGameTime() % 1000000L + parcial;
        float ciclo = t % 80.0F, largo = ((int) (t / 80.0F)) % 3 == 2 ? 30.0F : 16.0F;
        float cierre = ciclo < largo ? Mth.sin((float) Math.PI * ciclo / largo) : 0.0F;
        float alto = cierre * cierre * 1.04F;
        if (alto > 0.002F) {
            velo(-1.0F, 1.0F - alto, 1.0F, 1.0F, 0.0F, 0.0F, 0.0F, 0.94F);
            velo(-1.0F, -1.0F, 1.0F, -1.0F + alto, 0.0F, 0.0F, 0.0F, 0.94F);
        }
    }

    /** Un rectángulo de color encima de todo (en coordenadas de pantalla de -1 a 1). */
    private static void velo(float x0, float y0, float x1, float y1, float r, float g, float b, float a) {
        Matrix4f proyeccion = RenderSystem.getProjectionMatrix();
        VertexSorting orden = RenderSystem.getVertexSorting();
        PoseStack vista = RenderSystem.getModelViewStack();
        vista.pushPose();
        vista.setIdentity();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.setProjectionMatrix(new Matrix4f(), VertexSorting.ORTHOGRAPHIC_Z);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
        try {
            BufferBuilder bb = Tesselator.getInstance().getBuilder();
            bb.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            bb.vertex(x0, y0, 0.0D).color(r, g, b, a).endVertex();
            bb.vertex(x1, y0, 0.0D).color(r, g, b, a).endVertex();
            bb.vertex(x1, y1, 0.0D).color(r, g, b, a).endVertex();
            bb.vertex(x0, y1, 0.0D).color(r, g, b, a).endVertex();
            BufferUploader.drawWithShader(bb.end());
        } finally {
            RenderSystem.setProjectionMatrix(proyeccion, orden);
            vista.popPose();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.disableBlend();
            RenderSystem.depthMask(true);
            RenderSystem.enableDepthTest();
            RenderSystem.enableCull();
        }
    }

    /** Dormido: «Zzz…» en el HUD, encima del negro. */
    private static void hud(GuiGraphics g, float parcial) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || dormido < 25) return;
        float t = (mc.level.getGameTime() % 24000L + parcial) / 20.0F;
        int dy = (int) (Mth.sin(t * 1.5F) * 3.0F);
        g.drawCenteredString(mc.font, Component.translatable("pociones.nova3.dormido"), g.guiWidth() / 2, g.guiHeight() / 2 - 4 + dy, 0x8890B0);
    }

    /** Si quien juega lleva alguna poción que ya se nota en su pantalla (entonces, en primera persona, sin burbujitas propias). */
    public static boolean enPantalla(LivingEntity e) {
        for (PocionNova p : List.of(Pociones.SEPIA, Pociones.CIEGO_AL_COLOR, Pociones.ESTATICA, Pociones.MIEDO, Pociones.MAREO,
                Pociones.SEDANTE, Pociones.VISION_TERMICA, Pociones.CONTROLES_CAMBIADOS))
            if (e.hasEffect(p.efecto)) return true;
        return false;
    }

    // ------------------------------------------------------------------ para la prueba en el juego

    /** Los shaders que no se han podido cargar (vacío si todo va bien). */
    public static List<String> fallos() {
        return List.copyOf(FALLOS);
    }

    /** Si ese shader ({@code sepia}, {@code vision_termica}...) está cargado ahora. */
    public static boolean cargado(String nombre) {
        for (Efecto e : TODOS)
            if (e.nombre.equals(nombre)) return e.cadena != null && !e.fallo;
        return false;
    }
}
