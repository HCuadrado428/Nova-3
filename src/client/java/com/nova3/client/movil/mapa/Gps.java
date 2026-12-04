package com.nova3.client.movil.mapa;

import com.nova3.client.mixin.BarrasJefeAccessor;
import com.nova3.client.movil.MovilScreen;
import com.nova3.client.movil.chats.AvisoChat;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.Movil;
import com.nova3.registro.Sonidos;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * El GPS: mientras hay un destino ({@link MapaCliente#destino}), una flecha arriba en el HUD apunta hacia él, con su
 * nombre y la distancia. Al llegar (a menos de {@link #LLEGADA} bloques) se quita sola. Si el destino está en otra
 * dimensión, en vez de la flecha dice en cuál. Va debajo de las barras de jefe (si las hay) y no sale si el jugador no
 * lleva el móvil o la app Mapa está apagada.
 */
public final class Gps {

    private Gps() {}

    public static final double LLEGADA = 5.0D;
    private static final int ANCHO = 112, ALTO = 24;
    /** Dónde se dibujó la caja en el último fotograma (-1 si no se dibujó). Para la prueba en el juego. */
    public static int ultimaY = -1;

    public static void registrar() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> comprobarLlegada());
        HudRenderCallback.EVENT.register((g, parcial) -> dibujar(g, parcial));
    }

    private static Vec3 centro(MapaCliente.Destino d) {
        return new Vec3(d.x() + 0.5D, d.y() + 0.5D, d.z() + 0.5D);
    }

    private static boolean mismaDimension(MapaCliente.Destino d) {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null && mc.level.dimension().location().toString().equals(d.dim());
    }

    private static void comprobarLlegada() {
        Minecraft mc = Minecraft.getInstance();
        MapaCliente.Destino d = MapaCliente.destino;
        if (d == null || mc.player == null || !mismaDimension(d)) return;
        if (mc.player.position().distanceTo(centro(d)) >= LLEGADA) return;
        MapaCliente.destino = null;
        mc.player.displayClientMessage(Component.translatable("movil.nova3.mapa.llegado", d.nombre()), true);
        mc.getSoundManager().play(SimpleSoundInstance.forUI(Sonidos.MOVIL_MENSAJE, 1.2F));
    }

    /** Una distancia en bloques para leer: «85 m» o «1,4 km». */
    public static String distancia(double bloques) {
        if (bloques < 1000) return Math.round(bloques) + " m";
        return String.format("%.1f km", bloques / 1000.0D).replace('.', ',');
    }

    /**
     * Hasta dónde llegan las barras de jefe (0 si no hay). Se dibujan desde y = 12, una cada 19 píxeles, y el juego deja
     * de dibujarlas al pasar de un tercio de la pantalla.
     */
    static int bajoLasBarrasDeJefe(Minecraft mc, int altoPantalla) {
        int n = ((BarrasJefeAccessor) mc.gui.getBossOverlay()).nova3$barras().size();
        int y = 12, dibujadas = 0;
        for (int i = 0; i < n; i++) {
            dibujadas++;
            y += 19;
            if (y >= altoPantalla / 3) break;
        }
        // la última barra acaba 5 píxeles por debajo de su y
        return dibujadas == 0 ? 0 : 12 + 19 * (dibujadas - 1) + 5;
    }

    private static void dibujar(GuiGraphics g, float parcial) {
        ultimaY = -1;
        Minecraft mc = Minecraft.getInstance();
        MapaCliente.Destino d = MapaCliente.destino;
        if (d == null || mc.player == null || mc.options.hideGui || MovilScreen.sinHud()) return;
        if (!MapaCliente.activa() || !Movil.tieneMovil(mc.player)) return;
        String linea2;
        boolean misma = mismaDimension(d);
        if (!misma) linea2 = I18n.get("movil.nova3.mapa.en_dimension", MapaCliente.nombreDimension(d.dim()));
        else linea2 = "";
        int ancho = Math.min(220, Math.max(ANCHO, 31 + Math.max(Ui.ancho(d.nombre()), Ui.ancho(linea2) + 20)));
        int jefes = bajoLasBarrasDeJefe(mc, g.guiHeight());
        int x = (g.guiWidth() - ancho) / 2, y = Math.max(AvisoChat.visible() ? 40 : 4, jefes == 0 ? 0 : jefes + 4);
        ultimaY = y;
        Ui.redondo(g, x - 1, y - 1, ancho + 2, ALTO + 2, 7, 0xC02E3944);
        Ui.redondo(g, x, y, ancho, ALTO, 6, 0xD0151B22);
        int cx = x + 12, cy = y + ALTO / 2;
        Ui.circulo(g, cx, cy, 9, 0xFF1F5E43);
        if (misma) {
            Vec3 yo = mc.player.getPosition(parcial), aDonde = centro(d);
            double dx = aDonde.x - yo.x, dz = aDonde.z - yo.z;
            // hacia dónde habría que mirar, menos hacia dónde se mira: 0 es «de frente»
            float rumbo = (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG);
            float giro = Mth.wrapDegrees(rumbo - mc.player.getViewYRot(parcial));
            Flecha.dibujar(g, cx + 0.5F, cy + 0.5F, giro, 6, Ui.BLANCO, 0xFF0C2E20);
            linea2 = distancia(yo.distanceTo(aDonde));
            double alto = aDonde.y - yo.y;
            if (Math.abs(alto) >= 8) linea2 += "  Y" + (alto > 0 ? "+" : "-") + Math.round(Math.abs(alto));
        } else {
            Ui.glifo(g, MapaCliente.G_PIN, cx - 4, cy - 4, Ui.BLANCO);
        }
        Ui.texto(g, Ui.cortar(d.nombre(), ancho - 30), x + 25, y + 3, Ui.BLANCO);
        Ui.texto(g, Ui.cortar(linea2, ancho - 30), x + 25, y + 13, Ui.TEXTO2);
    }
}
