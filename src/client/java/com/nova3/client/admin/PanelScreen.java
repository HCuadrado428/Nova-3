package com.nova3.client.admin;

import com.nova3.client.movil.ui.Ui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * La pantalla del panel de admins: a la izquierda, el menú con las secciones que el servidor deja usar a este jugador;
 * a la derecha, la vista de la sección elegida. No sabe nada de ninguna sección en concreto: las saca de
 * {@link SeccionesCliente}.
 */
public class PanelScreen extends Screen {

    /** Tamaño máximo del panel, alto de la cabecera, ancho del menú y margen del contenido. */
    private static final int ANCHO = 410, ALTO = 222, CABECERA = 22, MENU = 82, FILA = 20, MARGEN = 10;

    private final Map<String, VistaPanel> vistas = new HashMap<>();
    private String elegida;
    private int x0, y0, w, h;

    public PanelScreen() {
        super(Component.translatable("panel.nova3.titulo"));
    }

    @Override
    protected void init() {
        w = Math.min(ANCHO, width - 16);
        h = Math.min(ALTO, height - 16);
        x0 = (width - w) / 2;
        y0 = (height - h) / 2;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** Cambia a esa sección, si este jugador la tiene. */
    public boolean ir(String seccion) {
        for (SeccionCliente s : SeccionesCliente.disponibles())
            if (s.seccion().id().equals(seccion)) {
                elegida = seccion;
                return true;
            }
        return false;
    }

    /** La vista de la sección elegida (si la que había ya no se puede usar, la primera), o null si no queda ninguna. */
    public VistaPanel vista() {
        List<SeccionCliente> disponibles = SeccionesCliente.disponibles();
        SeccionCliente suya = null;
        for (SeccionCliente s : disponibles)
            if (s.seccion().id().equals(elegida)) suya = s;
        if (suya == null) {
            if (disponibles.isEmpty()) return null;
            suya = disponibles.get(0);
            elegida = suya.seccion().id();
        }
        SeccionCliente s = suya;
        VistaPanel v = vistas.computeIfAbsent(elegida, id -> s.abrir().get());
        v.colocar(x0 + MENU + 1 + MARGEN, y0 + CABECERA + 1 + MARGEN, w - MENU - 1 - 2 * MARGEN, h - CABECERA - 1 - 2 * MARGEN);
        return v;
    }

    @Override
    public void tick() {
        VistaPanel v = vista();
        // el servidor le ha quitado todas las secciones: ya no hay panel
        if (v == null) onClose();
        else v.tic();
    }

    private int yDeFila(int i) {
        return y0 + CABECERA + 7 + i * (FILA + 2);
    }

    @Override
    public void render(GuiGraphics g, int ratonX, int ratonY, float parcial) {
        renderBackground(g);
        VistaPanel v = vista();
        if (v == null) return;

        // el marco: borde, fondo y cabecera
        Ui.redondo(g, x0 - 1, y0 - 1, w + 2, h + 2, 6, Ui.LINEA);
        Ui.redondo(g, x0, y0, w, h, 5, Ui.FONDO);
        Ui.redondo(g, x0, y0, w, CABECERA, 5, Ui.CABECERA);
        Ui.rect(g, x0, y0 + CABECERA - 6, w, 6, Ui.CABECERA);
        Ui.rect(g, x0, y0 + CABECERA, w, 1, Ui.LINEA);
        Ui.rect(g, x0 + MENU, y0 + CABECERA + 1, 1, h - CABECERA - 1, Ui.LINEA);
        Ui.circulo(g, x0 + 12, y0 + CABECERA / 2, 3, Ui.ACENTO);
        Ui.texto(g, title, x0 + 21, y0 + 7, Ui.TEXTO);
        Ui.mini(g, "NOVA 3", x0 + w - 10 - Ui.anchoMini("NOVA 3"), y0 + 9, PanelUi.APAGADO);

        // el menú
        List<SeccionCliente> disponibles = SeccionesCliente.disponibles();
        for (int i = 0; i < disponibles.size(); i++) {
            String id = disponibles.get(i).seccion().id();
            int fy = yDeFila(i);
            boolean actual = id.equals(elegida), encima = Ui.dentro(ratonX, ratonY, x0 + 5, fy, MENU - 10, FILA);
            if (actual || encima) Ui.redondo(g, x0 + 5, fy, MENU - 10, FILA, 3, actual ? PanelUi.ELEGIDO : PanelUi.ENCIMA);
            if (actual) Ui.rect(g, x0 + 5, fy + 4, 2, FILA - 8, Ui.ACENTO);
            Ui.texto(g, Ui.cortar(I18n.get("panel.nova3.seccion." + id), MENU - 24), x0 + 13, fy + 6, actual ? Ui.TEXTO : Ui.TEXTO2);
        }

        v.dibujar(g, ratonX, ratonY);
    }

    @Override
    public boolean mouseClicked(double ratonX, double ratonY, int boton) {
        List<SeccionCliente> disponibles = SeccionesCliente.disponibles();
        for (int i = 0; i < disponibles.size(); i++)
            if (Ui.dentro(ratonX, ratonY, x0 + 5, yDeFila(i), MENU - 10, FILA)) {
                Ui.clic();
                elegida = disponibles.get(i).seccion().id();
                return true;
            }
        VistaPanel v = vista();
        return v != null && v.clic(ratonX, ratonY, boton);
    }

    @Override
    public boolean mouseScrolled(double ratonX, double ratonY, double cuanto) {
        VistaPanel v = vista();
        return v != null && v.rueda(ratonX, ratonY, cuanto);
    }

    @Override
    public boolean keyPressed(int codigo, int escaneo, int modificadores) {
        VistaPanel v = vista();
        if (v != null && v.tecla(codigo)) return true;
        // la tecla del panel también lo cierra (salvo que se esté escribiendo)
        if ((v == null || !v.escribiendo()) && PanelCliente.TECLA != null && PanelCliente.TECLA.matches(codigo, escaneo)) {
            onClose();
            return true;
        }
        return super.keyPressed(codigo, escaneo, modificadores);
    }

    @Override
    public boolean charTyped(char letra, int modificadores) {
        VistaPanel v = vista();
        return v != null && v.letra(letra);
    }
}
