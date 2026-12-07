package com.nova3.client.admin;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.Tooltip;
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

    /** Alto de la banda de arriba (con una fila de pestañas) y de la de abajo, margen de los lados y ancho máximo del contenido. */
    private static final int CABECERA = 46, PIE = 32, MARGEN = 8, MAX_ANCHO = 520;
    /** Dónde empieza la primera fila de pestañas, lo que se separan dos filas y el relleno de cada pestaña a los lados de su texto. */
    private static final int Y_PESTANAS = 20, ENTRE_FILAS = 2, RELLENO = 12;

    /** El alto de la banda de arriba ahora: crece si las pestañas no caben en una fila. */
    private int cabecera = CABECERA;

    private final Map<String, VistaPanel> vistas = new HashMap<>();
    private String elegida;
    /** La vista montada ahora y las secciones que había al montar (si cambian, se rehace todo). */
    private VistaPanel montada;
    private List<String> montadas = List.of();
    /**
     * Las pestañas puestas: de qué sección es cada una, cuántos avisos decía al ponerla, su botón y su sitio (x, y,
     * ancho). Si cambian los avisos solo se cambia el texto del botón; si con eso cambia el sitio, se rehace.
     */
    private List<SeccionCliente> pestanasDe = List.of();
    private int[] avisosMontados = new int[0];
    private Button[] pestanas = new Button[0];
    private int[][] huecosPestanas = new int[0][];
    private int anchoPestanas;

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
        pestanasDe = disponibles;
        avisosMontados = new int[0];
        pestanas = new Button[0];
        huecosPestanas = new int[0][];
        if (disponibles.isEmpty()) return;
        SeccionCliente suya = disponibles.get(0);
        for (SeccionCliente s : disponibles)
            if (s.seccion().id().equals(elegida)) suya = s;
        elegida = suya.seccion().id();

        int ancho = Math.min(width - 2 * MARGEN, MAX_ANCHO), x = (width - ancho) / 2;
        // las secciones, como los botones de categoría de las estadísticas: la elegida, apagada
        int filas = colocarPestanas(disponibles, ancho);
        cabecera = CABECERA + (filas - 1) * (VistaPanel.BOTON + ENTRE_FILAS);

        SeccionCliente s = suya;
        VistaPanel v = vistas.computeIfAbsent(elegida, k -> s.abrir().get());
        int anchoHecho = (ancho - 3 * VistaPanel.HUECO) / 4, yPie = height - PIE + 6;
        if (v.usaPie())
            addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).bounds(x + ancho - anchoHecho, yPie, anchoHecho, VistaPanel.BOTON).build());
        else
            addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).bounds(width / 2 - 100, yPie, 200, VistaPanel.BOTON).build());
        montada = v;
        v.montar(this, x, cabecera + 6, ancho, height - PIE - 6 - (cabecera + 6), x, yPie, ancho - anchoHecho - VistaPanel.HUECO);
    }

    /**
     * Pone un botón por sección, cada uno del ancho de su texto, centrados en una fila. Si no caben en {@code ancho}, en
     * dos filas (la mitad en cada una); y si aun así no caben, los de esa fila se reparten el sitio a partes iguales y el
     * texto que no quepa se corta con «…» (entero, al pasar el ratón por encima).
     *
     * @return cuántas filas han hecho falta
     */
    private int colocarPestanas(List<SeccionCliente> disponibles, int ancho) {
        int n = disponibles.size();
        anchoPestanas = ancho;
        avisosMontados = new int[n];
        for (int i = 0; i < n; i++) avisosMontados[i] = disponibles.get(i).avisos().getAsInt();
        Component[] textos = textosPestanas(disponibles, avisosMontados);
        huecosPestanas = huecos(textos, ancho);
        pestanas = new Button[n];
        int filas = 1;
        for (int i = 0; i < n; i++) {
            String id = disponibles.get(i).seccion().id();
            int[] h = huecosPestanas[i];
            Button b = addRenderableWidget(Button.builder(textos[i], btn -> ir(id)).bounds(h[0], h[1], h[2], VistaPanel.BOTON).build());
            ponerTexto(b, textos[i]);
            b.active = !id.equals(elegida);
            pestanas[i] = b;
            if (h[1] > Y_PESTANAS) filas = 2;
        }
        return filas;
    }

    /** El texto de cada pestaña: el nombre de la sección y, si tiene avisos, cuántos entre paréntesis. */
    private static Component[] textosPestanas(List<SeccionCliente> disponibles, int[] avisos) {
        Component[] textos = new Component[disponibles.size()];
        for (int i = 0; i < textos.length; i++) {
            textos[i] = Component.translatable("panel.nova3.seccion." + disponibles.get(i).seccion().id());
            if (avisos[i] > 0) textos[i] = Component.empty().append(textos[i]).append(" (" + avisos[i] + ")");
        }
        return textos;
    }

    /** Dónde va cada pestaña con esos textos: x, y y ancho. */
    private int[][] huecos(Component[] textos, int ancho) {
        int n = textos.length, hueco = VistaPanel.HUECO;
        int[] natural = new int[n];
        for (int i = 0; i < n; i++) natural[i] = font.width(textos[i]) + RELLENO;
        int filas = suma(natural, 0, n) + (n - 1) * hueco <= ancho ? 1 : 2;
        int porFila = (n + filas - 1) / filas;
        int[][] h = new int[n][];
        for (int f = 0; f < filas; f++) {
            int desde = f * porFila, hasta = Math.min(n, desde + porFila), k = hasta - desde;
            if (k <= 0) continue;
            boolean caben = suma(natural, desde, hasta) + (k - 1) * hueco <= ancho;
            int igual = (ancho - (k - 1) * hueco) / k;
            int total = caben ? suma(natural, desde, hasta) + (k - 1) * hueco : k * igual + (k - 1) * hueco;
            int px = (width - total) / 2, y = Y_PESTANAS + f * (VistaPanel.BOTON + ENTRE_FILAS);
            for (int i = desde; i < hasta; i++) {
                int w = caben ? natural[i] : igual;
                h[i] = new int[]{px, y, w};
                px += w + hueco;
            }
        }
        return h;
    }

    /** Pone ese texto en la pestaña; si no cabe, cortado con «…» y entero al pasar el ratón por encima. */
    private void ponerTexto(Button b, Component texto) {
        int w = b.getWidth();
        boolean cortado = font.width(texto) > w - 8;
        b.setMessage(cortado ? Component.literal(font.plainSubstrByWidth(texto.getString(), Math.max(0, w - 8 - font.width("…"))) + "…") : texto);
        b.setTooltip(cortado ? Tooltip.create(texto) : null);
    }

    /** Si ha cambiado el número de avisos de alguna pestaña (sin crear nada: se mira en cada fotograma). */
    private boolean avisosCambiados() {
        if (pestanasDe.size() != avisosMontados.length) return false;
        for (int i = 0; i < avisosMontados.length; i++)
            if (pestanasDe.get(i).avisos().getAsInt() != avisosMontados[i]) return true;
        return false;
    }

    /** Pone los avisos nuevos en las pestañas: solo su texto, salvo que con él cambie el sitio de alguna (entonces se rehace). */
    private void ponerAvisos() {
        int n = avisosMontados.length;
        int[] nuevos = new int[n];
        for (int i = 0; i < n; i++) nuevos[i] = pestanasDe.get(i).avisos().getAsInt();
        Component[] textos = textosPestanas(pestanasDe, nuevos);
        if (!java.util.Arrays.deepEquals(huecos(textos, anchoPestanas), huecosPestanas) || pestanas.length != n) {
            rebuildWidgets();
            return;
        }
        for (int i = 0; i < n; i++) ponerTexto(pestanas[i], textos[i]);
        avisosMontados = nuevos;
    }

    private static int suma(int[] v, int desde, int hasta) {
        int s = 0;
        for (int i = desde; i < hasta; i++) s += v[i];
        return s;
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
        else if (avisosCambiados()) ponerAvisos();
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
        PanelUi.marco(g, width, height, cabecera, PIE);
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
