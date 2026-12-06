package com.nova3.client.admin;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * La pantalla del panel de admins, como una pantalla de opciones del juego: arriba, el título y una fila de botones con
 * las secciones que el servidor deja usar a este jugador (la elegida, apagada); en medio, sobre la tierra oscura de las
 * listas, la vista de la sección; abajo, los botones de la sección y «Hecho». No sabe nada de ninguna sección en
 * concreto: las saca de {@link SeccionesCliente}.
 */
public class PanelScreen extends Screen implements VistaPanel.Anfitrion {

    /** Alto de la banda de arriba y de la de abajo, margen de los lados y ancho máximo del contenido. */
    private static final int CABECERA = 46, PIE = 32, MARGEN = 8, MAX_ANCHO = 520, MAX_PESTANA = 100;

    private final Map<String, VistaPanel> vistas = new HashMap<>();
    private String elegida;
    /** La vista montada ahora y las secciones que había al montar (si cambian, se rehace todo). */
    private VistaPanel montada;
    private List<String> montadas = List.of();

    public PanelScreen() {
        super(Component.translatable("panel.nova3.titulo"));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static List<String> ids() {
        return SeccionesCliente.disponibles().stream().map(s -> s.seccion().id()).toList();
    }

    @Override
    protected void init() {
        if (montada != null) montada.desmontar();
        montada = null;
        List<SeccionCliente> disponibles = SeccionesCliente.disponibles();
        montadas = ids();
        if (disponibles.isEmpty()) return;
        SeccionCliente suya = disponibles.get(0);
        for (SeccionCliente s : disponibles)
            if (s.seccion().id().equals(elegida)) suya = s;
        elegida = suya.seccion().id();

        int ancho = Math.min(width - 2 * MARGEN, MAX_ANCHO), x = (width - ancho) / 2;
        // las secciones, como los botones de categoría de las estadísticas: la elegida, apagada
        int n = disponibles.size(), anchoP = Math.min(MAX_PESTANA, (ancho - VistaPanel.HUECO * (n - 1)) / n);
        int px = (width - n * anchoP - (n - 1) * VistaPanel.HUECO) / 2;
        for (int i = 0; i < n; i++) {
            String id = disponibles.get(i).seccion().id();
            Button b = addRenderableWidget(Button.builder(Component.translatable("panel.nova3.seccion." + id), btn -> ir(id))
                    .bounds(px + i * (anchoP + VistaPanel.HUECO), 20, anchoP, VistaPanel.BOTON).build());
            b.active = !id.equals(elegida);
        }

        SeccionCliente s = suya;
        VistaPanel v = vistas.computeIfAbsent(elegida, k -> s.abrir().get());
        int anchoHecho = (ancho - 3 * VistaPanel.HUECO) / 4, yPie = height - PIE + 6;
        if (v.usaPie())
            addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).bounds(x + ancho - anchoHecho, yPie, anchoHecho, VistaPanel.BOTON).build());
        else
            addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).bounds(width / 2 - 100, yPie, 200, VistaPanel.BOTON).build());
        montada = v;
        v.montar(this, x, CABECERA + 6, ancho, height - PIE - 6 - (CABECERA + 6), x, yPie, ancho - anchoHecho - VistaPanel.HUECO);
    }

    // ------------------------------------------------------------------ lo que la vista le pide a la pantalla

    @Override
    public <T extends GuiEventListener & Renderable & NarratableEntry> T anadir(T widget) {
        return addRenderableWidget(widget);
    }

    @Override
    public void quitar(GuiEventListener widget) {
        if (getFocused() == widget) setFocused(null);
        removeWidget(widget);
    }

    @Override
    public void enfocar(GuiEventListener widget) {
        setFocused(widget);
    }

    // ------------------------------------------------------------------

    /** Cambia a esa sección, si este jugador la tiene. */
    public boolean ir(String seccion) {
        if (!ids().contains(seccion)) return false;
        elegida = seccion;
        rebuildWidgets();
        return true;
    }

    /** La vista de la sección elegida, o null si no queda ninguna. */
    public VistaPanel vista() {
        if (!ids().equals(montadas)) rebuildWidgets();
        return montada;
    }

    @Override
    public void tick() {
        // el servidor ha cambiado las secciones de este jugador: se rehace; si no le queda ninguna, ya no hay panel
        VistaPanel v = vista();
        if (v == null) {
            onClose();
            return;
        }
        for (GuiEventListener l : children())
            if (l instanceof EditBox caja) caja.tick();
        v.tic();
    }

    @Override
    public void render(GuiGraphics g, int ratonX, int ratonY, float parcial) {
        VistaPanel v = vista();
        if (v != null) v.ponerAlDia();
        renderBackground(g);
        PanelUi.marco(g, width, height, CABECERA, PIE);
        g.drawCenteredString(font, title, width / 2, 7, PanelUi.BLANCO);
        if (v != null) v.dibujar(g, ratonX, ratonY);
        super.render(g, ratonX, ratonY, parcial);
        if (v != null) v.dibujarEncima(g, ratonX, ratonY);
    }

    /** Si se está escribiendo en una caja de texto: entonces la tecla del panel escribe su letra en vez de cerrarlo. */
    private boolean escribiendo() {
        return getFocused() instanceof EditBox caja && caja.isFocused();
    }

    @Override
    public boolean keyPressed(int codigo, int escaneo, int modificadores) {
        if (montada != null && montada.tecla(codigo)) return true;
        if (!escribiendo() && PanelCliente.TECLA != null && PanelCliente.TECLA.matches(codigo, escaneo)) {
            onClose();
            return true;
        }
        return super.keyPressed(codigo, escaneo, modificadores);
    }
}
