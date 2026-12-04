package com.nova3.client.movil;

import com.nova3.Nova3;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.apps.Ajustes;
import com.nova3.movil.apps.Reloj;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

import java.util.List;

/**
 * La pantalla de inicio: el fondo, una tarjeta con la hora, el día, la luna y el tiempo que hace, y los iconos de las
 * apps que el servidor tiene activas.
 */
public class VistaInicio extends Vista {

    /** Cuántos fondos de pantalla hay ({@code textures/gui/movil/fondo_<n>.png}). */
    public static final int FONDOS = Ajustes.FONDOS;
    private static final ResourceLocation[] FONDO = new ResourceLocation[FONDOS];

    static {
        for (int i = 0; i < FONDOS; i++) FONDO[i] = Nova3.id("textures/gui/movil/fondo_" + i + ".png");
    }

    private static final int COLUMNAS = 4, CELDA = W / COLUMNAS, FILA = 40, REJILLA_Y = 118;

    /** El fondo que tiene puesto el jugador (lo guarda el servidor, en los datos de Ajustes). */
    public static int fondoElegido() {
        return Mth.clamp(MovilCliente.datos(Ajustes.APP.id()).getInt("fondo"), 0, FONDOS - 1);
    }

    public static void dibujarFondo(GuiGraphics g, int cual, int x, int y, int w, int h) {
        g.blit(FONDO[cual], x, y, w, h, 0, 0, W, H, W, H);
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my, float parcial) {
        dibujarFondo(g, fondoElegido(), 0, 0, W, H);

        ClientLevel l = Minecraft.getInstance().level;
        if (l != null) {
            String hora = Reloj.hora(Reloj.minutoDelDia(l.getDayTime()));
            Ui.grande(g, hora, W / 2 + 1, 33, 3, 0x60000000);
            Ui.grande(g, hora, W / 2, 32, 3, Ui.BLANCO);
            String dia = I18n.get("movil.nova3.dia", l.getDayTime() / 24000L + 1) + " · " + I18n.get("movil.nova3.luna" + l.getMoonPhase());
            String tiempo = I18n.get("movil.nova3.tiempo." + (l.isThundering() ? "tormenta" : l.isRaining() ? "lluvia" : "despejado"));
            Ui.redondo(g, 8, 62, W - 16, 28, 5, 0x70000000);
            Ui.centrado(g, Ui.cortar(dia, W - 24), W / 2, 67, Ui.BLANCO);
            Ui.centrado(g, tiempo, W / 2, 78, 0xFFD5DEE6);
        }

        List<AppCliente> apps = AppsCliente.activas();
        if (apps.isEmpty()) {
            Ui.redondo(g, 8, REJILLA_Y, W - 16, 30, 5, 0x90000000);
            int y = REJILLA_Y + 6;
            for (var linea : Ui.fuente().split(net.minecraft.network.chat.Component.translatable("movil.nova3.sin_apps"), W - 28)) {
                g.drawString(Ui.fuente(), linea, W / 2 - Ui.fuente().width(linea) / 2, y, Ui.BLANCO, false);
                y += 10;
            }
            return;
        }
        for (int i = 0; i < apps.size(); i++) {
            int x = (i % COLUMNAS) * CELDA, y = REJILLA_Y + (i / COLUMNAS) * FILA;
            boolean encima = Ui.dentro(mx, my, x, y, CELDA, FILA - 4);
            if (encima) Ui.redondo(g, x + 2, y - 3, CELDA - 4, FILA - 4, 5, 0x40FFFFFF);
            Ui.icono(g, apps.get(i).icono(), x + (CELDA - 24) / 2, y);
            String nombre = Ui.cortarMini(apps.get(i).nombre().getString(), CELDA - 2);
            Ui.miniCentrado(g, nombre, x + CELDA / 2 + 1, y + 28, 0x90000000);
            Ui.miniCentrado(g, nombre, x + CELDA / 2, y + 27, Ui.BLANCO);
        }
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        List<AppCliente> apps = AppsCliente.activas();
        for (int i = 0; i < apps.size(); i++) {
            int x = (i % COLUMNAS) * CELDA, y = REJILLA_Y + (i / COLUMNAS) * FILA;
            if (Ui.dentro(mx, my, x, y - 3, CELDA, FILA - 4)) {
                Ui.clic();
                movil.abrir(apps.get(i).abrir().get());
                return true;
            }
        }
        return false;
    }
}
