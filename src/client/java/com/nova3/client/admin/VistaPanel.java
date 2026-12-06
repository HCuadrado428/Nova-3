package com.nova3.client.admin;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Lo que se ve de una sección dentro del panel, hecho con los widgets del juego ({@code Button}, {@code EditBox},
 * {@code CycleButton}, {@link PanelUi.Lista}...).
 *
 * <p>El panel le da su hueco ({@link #x}, {@link #y}, {@link #w}, {@link #h}, en coordenadas de la interfaz) y, si
 * {@link #usaPie()}, un trozo de la fila de botones de abajo ({@link #pieX}, {@link #pieY}, {@link #pieW}, botones de 20
 * de alto). En {@link #iniciar()} la vista crea sus widgets con {@link #anadir}; el panel los quita al cambiar de
 * sección o de tamaño y vuelve a llamar a {@link #iniciar()}. Si lo que hay que enseñar cambia (otra pestaña, ha llegado
 * algo del servidor), la vista llama a {@link #rehacer()} y se monta otra vez en el siguiente fotograma. Lo que no es un
 * widget (rótulos, textos, iconos) lo dibuja en {@link #dibujar}.
 */
public abstract class VistaPanel {

    /** Quien tiene dentro la vista y le pone y quita los widgets: la pantalla del panel. */
    public interface Anfitrion {
        <T extends GuiEventListener & Renderable & NarratableEntry> T anadir(T widget);

        void quitar(GuiEventListener widget);

        /** Le da el foco del teclado a ese widget (una caja de texto, para escribir ya). */
        void enfocar(GuiEventListener widget);
    }

    /** El alto de un botón y el hueco entre dos. */
    public static final int BOTON = 20, HUECO = 4;

    protected int x, y, w, h;
    protected int pieX, pieY, pieW;
    private Anfitrion anfitrion;
    private final List<GuiEventListener> mios = new ArrayList<>();
    private final List<VistaPanel> hijas = new ArrayList<>();
    private boolean pendiente;

    /** Pone la vista en su hueco y crea sus widgets (quitando antes los que tuviera). */
    public final void montar(Anfitrion a, int x, int y, int w, int h, int pieX, int pieY, int pieW) {
        desmontar();
        this.anfitrion = a;
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        this.pieX = pieX;
        this.pieY = pieY;
        this.pieW = pieW;
        pendiente = false;
        iniciar();
    }

    /** Quita sus widgets (y los de las vistas que lleva dentro). */
    public final void desmontar() {
        for (VistaPanel v : hijas) v.desmontar();
        hijas.clear();
        if (anfitrion != null)
            for (GuiEventListener l : mios) anfitrion.quitar(l);
        mios.clear();
        anfitrion = null;
    }

    /** Si está puesta en la pantalla. */
    public final boolean montada() {
        return anfitrion != null;
    }

    /** Pide volver a montar la vista (en el siguiente fotograma, no en mitad de un clic). */
    public final void rehacer() {
        pendiente = true;
    }

    /** Lo llama el panel antes de dibujar: monta otra vez lo que lo haya pedido. */
    public final void ponerAlDia() {
        if (pendiente && anfitrion != null) montar(anfitrion, x, y, w, h, pieX, pieY, pieW);
        for (VistaPanel v : new ArrayList<>(hijas)) v.ponerAlDia();
    }

    /** Crea los widgets de la vista con {@link #anadir}. */
    protected abstract void iniciar();

    /** Pone un widget en la pantalla; se quita solo al desmontar la vista. */
    protected final <T extends GuiEventListener & Renderable & NarratableEntry> T anadir(T widget) {
        mios.add(widget);
        return anfitrion.anadir(widget);
    }

    protected final void enfocar(GuiEventListener widget) {
        if (anfitrion != null) anfitrion.enfocar(widget);
    }

    /** Monta otra vista dentro de esta, en ese hueco y con el mismo pie. */
    protected final void montarDentro(VistaPanel hija, int x, int y, int w, int h) {
        hijas.add(hija);
        hija.montar(anfitrion, x, y, w, h, pieX, pieY, pieW);
    }

    /** Si la sección pone botones en la fila de abajo (si no, el panel centra su botón «Hecho»). */
    public boolean usaPie() {
        return false;
    }

    /** Un botón de vanilla en el hueco {@code i} de {@code n} del pie, todos del mismo ancho. */
    protected final Button botonPie(int i, int n, Component texto, Button.OnPress alPulsar) {
        int ancho = (pieW - HUECO * (n - 1)) / n;
        return anadir(Button.builder(texto, alPulsar).bounds(pieX + i * (ancho + HUECO), pieY, ancho, BOTON).build());
    }

    /** Un botón de vanilla, con su texto de ayuda si lo tiene. */
    protected final Button boton(int bx, int by, int ancho, Component texto, String ayuda, Button.OnPress alPulsar) {
        Button.Builder b = Button.builder(texto, alPulsar).bounds(bx, by, ancho, BOTON);
        if (ayuda != null) b.tooltip(Tooltip.create(Component.translatable(ayuda)));
        return anadir(b.build());
    }

    /** 20 veces por segundo mientras está a la vista. */
    public void tic() {}

    /** Lo que no son widgets: se dibuja antes que ellos (encima de la tierra del panel). */
    public void dibujar(GuiGraphics g, int mx, int my) {}

    /** Lo que va encima de los widgets (el nombre de un objeto bajo el ratón, por ejemplo). */
    public void dibujarEncima(GuiGraphics g, int mx, int my) {}

    /** Una tecla, antes de que la vea la pantalla (Escape la cierra). @return si era para la vista */
    public boolean tecla(int codigo) {
        return false;
    }
}
