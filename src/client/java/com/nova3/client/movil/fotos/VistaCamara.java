package com.nova3.client.movil.fotos;

import com.nova3.client.movil.MovilCliente;
import com.nova3.client.movil.Vista;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.fotos.Fotos;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import org.lwjgl.glfw.GLFW;

/**
 * La app Cámara: arriba y abajo, franjas negras con los controles; en medio, el visor, que es un hueco por el que se
 * ve el mundo (no se copia nada). Se maneja como una mira: el ratón mueve la cabeza (sin puntero), clic izquierdo (o
 * Espacio) dispara, la rueda hace zoom, A/D (o las flechas) cambian el filtro, R pasa al selfie, G abre la galería y
 * el clic derecho (o Esc) sale. Mientras se mantiene Alt, el puntero queda suelto y los botones dibujados (disparar,
 * selfie, galería, flechas del filtro) se pueden pulsar con el ratón. El primer clic después de volver a la ventana
 * no dispara (es el que la devuelve al juego).
 */
public class VistaCamara extends Vista {

    /** El visor: 3:4 en vertical. */
    public static final int VISOR_Y = 12, VISOR_H = 176, BARRA_Y = VISOR_Y + VISOR_H;
    private static final int NEGRO = 0xFF000000, AYUDA_TICS = 20 * 6;
    private static final int OBTURADOR_X = W / 2, OBTURADOR_Y = BARRA_Y + 15, GIRAR_X = W - 24, MINI_X = 12;

    private int ayuda = AYUDA_TICS, cambioFiltro;

    @Override
    public int[] hueco() {
        return new int[]{0, VISOR_Y, W, VISOR_H};
    }

    /** Si la ventana acaba de recuperar el foco: el siguiente clic no dispara (es el que la devuelve al juego). */
    private boolean sinFoco, activaAntes = true;

    @Override
    public boolean mira() {
        return !Screen.hasAltDown();
    }

    @Override
    public void alAbrir() {
        ayuda = AYUDA_TICS;
        CamaraCliente.abrir();
    }

    @Override
    public void alCerrar() {
        CamaraCliente.restaurar();
    }

    @Override
    public void tic() {
        boolean activa = Minecraft.getInstance().isWindowActive();
        if (activa && !activaAntes) sinFoco = true;
        activaAntes = activa;
        if (ayuda > 0) ayuda--;
        if (cambioFiltro > 0) cambioFiltro--;
    }

    @Override
    public void mirar(double dx, double dy) {
        CamaraCliente.girar(dx, dy);
    }

    private void disparar() {
        if (CamaraCliente.disparar(movil.enVentana(0, VISOR_Y, W, VISOR_H))) return;
        if (CamaraCliente.enUso()) CamaraCliente.avisar("movil.nova3.camara.espera", false);
    }

    @Override
    public boolean clicMira(int boton) {
        if (sinFoco) {
            sinFoco = false;
            return true;
        }
        if (boton == GLFW.GLFW_MOUSE_BUTTON_LEFT) disparar();
        return true;
    }

    /** Con el puntero suelto (Alt): los botones dibujados. */
    @Override
    public boolean clic(double mx, double my, int boton) {
        sinFoco = false;
        if (Ui.enCirculo(mx, my, OBTURADOR_X, OBTURADOR_Y, 12)) {
            disparar();
            return true;
        }
        if (Ui.enCirculo(mx, my, GIRAR_X, OBTURADOR_Y, 10)) {
            Ui.clic();
            CamaraCliente.selfie = !CamaraCliente.selfie;
            return true;
        }
        if (Ui.dentro(mx, my, MINI_X - 1, OBTURADOR_Y - 12, 24, 24) && MovilCliente.APPS_ACTIVAS.contains(Fotos.APP.id())) {
            Ui.clic();
            movil.abrir(new VistaGaleria());
            return true;
        }
        if (my >= BARRA_Y - 22 && my < BARRA_Y) {
            if (mx < W / 2.0 - 10) filtro(-1);
            else if (mx > W / 2.0 + 10) filtro(1);
            return true;
        }
        return false;
    }

    @Override
    public boolean rueda(double mx, double my, double cuanto) {
        CamaraCliente.cambiarZoom(cuanto);
        return true;
    }

    @Override
    public boolean tecla(int codigo, int escaneo, int modificadores) {
        switch (codigo) {
            case GLFW.GLFW_KEY_A, GLFW.GLFW_KEY_LEFT -> filtro(-1);
            case GLFW.GLFW_KEY_D, GLFW.GLFW_KEY_RIGHT -> filtro(1);
            case GLFW.GLFW_KEY_R -> {
                Ui.clic();
                CamaraCliente.selfie = !CamaraCliente.selfie;
            }
            case GLFW.GLFW_KEY_SPACE, GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> disparar();
            case GLFW.GLFW_KEY_G -> {
                if (!MovilCliente.APPS_ACTIVAS.contains(Fotos.APP.id())) return false;
                Ui.clic();
                movil.abrir(new VistaGaleria());
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private void filtro(int cuanto) {
        Ui.clic();
        CamaraCliente.filtro = CamaraCliente.filtro.mover(cuanto);
        cambioFiltro = 30;
    }

    /** El fotograma de la foto: se lee la imagen (sin el móvil) y se tapa con el destello. */
    @Override
    public boolean fotogramaPropio(GuiGraphics g) {
        if (!CamaraCliente.disparando()) return false;
        CamaraCliente.fotogramaDeFoto();
        g.fill(0, 0, g.guiWidth(), g.guiHeight(), 0xFFFFFFFF);
        return true;
    }

    /** Una pastilla oscura y translúcida con un texto en letra mini, centrada en cx. */
    private static void pastilla(GuiGraphics g, String s, int cx, int y, int color) {
        int w = Ui.anchoMini(s) + 8;
        Ui.redondo(g, cx - w / 2, y, w, 9, 4, 0x99000000);
        Ui.miniCentrado(g, s, cx, y + 2, color);
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my, float parcial) {
        CamaraCliente.mantener();
        // las franjas de arriba y abajo; el visor se queda sin pintar
        Ui.rect(g, 0, 0, W, VISOR_Y, NEGRO);
        Ui.rect(g, 0, BARRA_Y, W, H - BARRA_Y, NEGRO);

        // el destello, sobre el visor
        if (CamaraCliente.flash > 0) {
            float a = Math.max(0F, (CamaraCliente.flash - parcial) / CamaraCliente.FLASH);
            Ui.rect(g, 0, VISOR_Y, W, VISOR_H, ((int) (a * 230) << 24) | 0xFFFFFF);
        }

        // las esquinas del encuadre
        int c = 0xB0FFFFFF, m = 6, l = 9;
        int x0 = m, y0 = VISOR_Y + m, x1 = W - m, y1 = BARRA_Y - m;
        Ui.rect(g, x0, y0, l, 1, c);
        Ui.rect(g, x0, y0, 1, l, c);
        Ui.rect(g, x1 - l, y0, l, 1, c);
        Ui.rect(g, x1 - 1, y0, 1, l, c);
        Ui.rect(g, x0, y1 - 1, l, 1, c);
        Ui.rect(g, x0, y1 - l, 1, l, c);
        Ui.rect(g, x1 - l, y1 - 1, l, 1, c);
        Ui.rect(g, x1 - 1, y1 - l, 1, l, c);

        // arriba del visor: el aviso (guardando, guardada...) o, al abrir, cómo se usa
        if (CamaraCliente.avisoTics > 0 && !CamaraCliente.aviso.isEmpty()) {
            String clave = CamaraCliente.aviso;
            String texto = I18n.exists(clave) ? I18n.get(clave) : I18n.get("movil.nova3.camara.error");
            pastilla(g, Ui.cortarMini(texto, W - 24), W / 2, VISOR_Y + 5, CamaraCliente.avisoMalo ? 0xFFFF8080 : Ui.BLANCO);
        } else if (ayuda > 0 || !mira()) {
            for (int i = 1; i <= 4; i++)
                pastilla(g, Ui.cortarMini(I18n.get("movil.nova3.camara.ayuda" + i), W - 20), W / 2, VISOR_Y + 5 + (i - 1) * 11, Ui.BLANCO);
        }
        if (CamaraCliente.zoom > 1F) {
            String z = String.format("%.1fx", CamaraCliente.zoom).replace(',', '.');
            pastilla(g, z, W - 18, VISOR_Y + 5 + (ayuda > 0 && CamaraCliente.avisoTics == 0 ? 44 : 11), Ui.AMARILLO);
        }

        // abajo del visor: el filtro elegido, con las flechas y sus bolitas
        Filtro f = CamaraCliente.filtro;
        String nombre = I18n.get(f.clave());
        int yF = BARRA_Y - 19;
        int anchoF = Ui.anchoMini(nombre) + 22;
        Ui.redondo(g, W / 2 - anchoF / 2, yF, anchoF, 11, 5, cambioFiltro > 0 ? 0xCC000000 : 0x99000000);
        Ui.mini(g, "<", W / 2 - anchoF / 2 + 4, yF + 3, Ui.TEXTO2);
        Ui.mini(g, ">", W / 2 + anchoF / 2 - 7, yF + 3, Ui.TEXTO2);
        Ui.miniCentrado(g, nombre, W / 2, yF + 3, Ui.BLANCO);
        int n = Filtro.values().length, paso = 6, xB = W / 2 - (n - 1) * paso / 2;
        for (Filtro o : Filtro.values()) {
            int cx = xB + o.ordinal() * paso;
            if (o == f) Ui.circulo(g, cx, yF + 15, 2, Ui.BLANCO);
            Ui.circulo(g, cx, yF + 15, o == f ? 1 : 1, o == f ? o.muestra : 0x80FFFFFF);
        }

        // la barra de abajo: la última foto, el disparador y el selfie
        boolean listo = CamaraCliente.listo();
        Ui.circulo(g, OBTURADOR_X, OBTURADOR_Y, 12, Ui.BLANCO);
        Ui.circulo(g, OBTURADOR_X, OBTURADOR_Y, 10, NEGRO);
        Ui.circulo(g, OBTURADOR_X, OBTURADOR_Y, 9, listo ? Ui.BLANCO : 0xFF8A8A8A);

        Ui.boton(g, GIRAR_X, OBTURADOR_Y, 10, CamaraCliente.selfie ? Ui.AZUL : 0xFF2A2F35, G_GIRAR, Ui.BLANCO);
        Ui.miniCentrado(g, "R", GIRAR_X, OBTURADOR_Y + 12, Ui.TEXTO2);

        Ui.redondo(g, MINI_X - 1, OBTURADOR_Y - 12, 24, 24, 4, 0xFF3A424B);
        FotosCliente.Imagen ultima = CamaraCliente.ultimaMiniatura == null ? null : FotosCliente.local(CamaraCliente.ultimaMiniatura);
        if (ultima != null) ultima.llenar(g, MINI_X, OBTURADOR_Y - 11, 22, 22);
        else Ui.rect(g, MINI_X, OBTURADOR_Y - 11, 22, 22, 0xFF1C2228);
        if (MovilCliente.APPS_ACTIVAS.contains(Fotos.APP.id())) Ui.miniCentrado(g, "G", MINI_X + 11, OBTURADOR_Y + 12, Ui.TEXTO2);
    }

    /** El glifo de las dos flechas (cambiar de cámara). */
    private static final int G_GIRAR = 33;
}
