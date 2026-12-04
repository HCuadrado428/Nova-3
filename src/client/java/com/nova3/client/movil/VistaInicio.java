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

    private static final int COLUMNAS = 4, CELDA = W / COLUMNAS, FILA = 34, REJILLA_Y = 116;
    /** Apps por página (4 × 3). Si hay más, se pasa de página con la rueda o tocando los puntos. */
    private static final int POR_PAGINA = 12, PUNTOS_Y = 104;

    private int pagina;

    private static int paginas(int apps) {
        return Math.max(1, (apps + POR_PAGINA - 1) / POR_PAGINA);
    }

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
        int paginas = paginas(apps.size());
        pagina = Mth.clamp(pagina, 0, paginas - 1);
        if (paginas > 1)
            for (int p = 0; p < paginas; p++)
                Ui.circulo(g, W / 2 - (paginas - 1) * 4 + p * 8, PUNTOS_Y, 2, p == pagina ? Ui.BLANCO : 0x80FFFFFF);
        for (int i = pagina * POR_PAGINA; i < Math.min(apps.size(), (pagina + 1) * POR_PAGINA); i++) {
            int k = i - pagina * POR_PAGINA;
            int x = (k % COLUMNAS) * CELDA, y = REJILLA_Y + (k / COLUMNAS) * FILA;
            boolean encima = Ui.dentro(mx, my, x, y - 3, CELDA, FILA - 2);
            if (encima) Ui.redondo(g, x + 2, y - 3, CELDA - 4, FILA - 2, 5, 0x40FFFFFF);
            Ui.icono(g, apps.get(i).icono(), x + (CELDA - 24) / 2, y);
            String nombre = Ui.cortarMini(apps.get(i).nombre().getString(), CELDA - 2);
            Ui.miniCentrado(g, nombre, x + CELDA / 2 + 1, y + 27, 0x90000000);
            Ui.miniCentrado(g, nombre, x + CELDA / 2, y + 26, Ui.BLANCO);
            int avisos = apps.get(i).avisos().getAsInt();
            if (avisos > 0) Ui.insignia(g, avisos, x + CELDA - 6, y + 1);
        }
    }

    @Override
    public boolean rueda(double mx, double my, double cuanto) {
        int paginas = paginas(AppsCliente.activas().size());
        if (paginas <= 1) return false;
        pagina = Mth.clamp(pagina + (cuanto < 0 ? 1 : -1), 0, paginas - 1);
        return true;
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        List<AppCliente> apps = AppsCliente.activas();
        int paginas = paginas(apps.size());
        if (paginas > 1 && Ui.dentro(mx, my, 0, PUNTOS_Y - 5, W, 10)) {
            pagina = (pagina + 1) % paginas;
            Ui.clic();
            return true;
        }
        for (int i = pagina * POR_PAGINA; i < Math.min(apps.size(), (pagina + 1) * POR_PAGINA); i++) {
            int k = i - pagina * POR_PAGINA;
            int x = (k % COLUMNAS) * CELDA, y = REJILLA_Y + (k / COLUMNAS) * FILA;
            if (Ui.dentro(mx, my, x, y - 3, CELDA, FILA - 2)) {
                Ui.clic();
                movil.abrir(apps.get(i).abrir().get());
                return true;
            }
        }
        return false;
    }
}
