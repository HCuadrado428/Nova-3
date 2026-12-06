package com.nova3.client.movil;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * Una pantalla dentro del móvil: la de inicio, la de una app, una subpantalla de una app...
 *
 * <p>Las coordenadas son las de la pantalla del móvil, de (0,0) a ({@link #W},{@link #H}). Arriba, los primeros
 * {@link #ARRIBA} píxeles son de la barra de estado (y de la cabecera, si la vista tiene {@link #titulo()}); abajo, los
 * últimos {@link #ABAJO} son de la barra para volver al inicio. Lo demás es de la vista.
 */
public abstract class Vista {

    public static final int W = MovilScreen.SW, H = MovilScreen.SH;
    /** Alto de la barra de estado. */
    public static final int ESTADO = 11;
    /** Alto de la cabecera de una app (debajo de la barra de estado). */
    public static final int CABECERA = 19;
    /** Dónde empieza el contenido de una vista con cabecera. */
    public static final int ARRIBA = ESTADO + CABECERA;
    /** Lo que hay que dejar libre abajo. */
    public static final int ABAJO = 12;

    /** El móvil en el que está abierta. Lo pone {@link MovilScreen} antes de {@link #alAbrir()}. */
    protected MovilScreen movil;

    /** El título de la cabecera (con su flecha de volver), o null si la vista se dibuja entera ella sola. */
    public Component titulo() {
        return null;
    }

    /** Un botón a la derecha de la cabecera: su glifo ({@code Ui.G_*}), o -1 si no hay. */
    public int glifoCabecera() {
        return -1;
    }

    /** Han tocado el botón de la cabecera. */
    public void clicCabecera() {}

    /** Un segundo botón en la cabecera, a la izquierda del primero (solo si hay primero): su glifo, o -1. */
    public int glifoCabecera2() {
        return -1;
    }

    /** Han tocado el segundo botón de la cabecera. */
    public void clicCabecera2() {}

    public void alAbrir() {}

    public void alCerrar() {}

    /** 20 veces por segundo mientras está a la vista. */
    public void tic() {}

    public abstract void dibujar(GuiGraphics g, int mx, int my, float parcial);

    /** @return si el clic era para algo de la vista */
    public boolean clic(double mx, double my, int boton) {
        return false;
    }

    public boolean rueda(double mx, double my, double cuanto) {
        return false;
    }

    public boolean tecla(int codigo, int escaneo, int modificadores) {
        return false;
    }

    /** Una letra escrita con el teclado. */
    public boolean letra(char letra, int modificadores) {
        return false;
    }

    /** El ratón se mueve con un botón pulsado (dx, dy: cuánto se ha movido, en píxeles del móvil). */
    public boolean arrastre(double mx, double my, int boton, double dx, double dy) {
        return false;
    }

    public boolean soltar(double mx, double my, int boton) {
        return false;
    }

    /** Si ahora mismo se está escribiendo texto: entonces la tecla del móvil escribe su letra en vez de guardarlo. */
    public boolean escribiendo() {
        return false;
    }

    /**
     * Un hueco en la pantalla del móvil por el que se ve el mundo tal como lo dibuja el juego (el visor de la cámara):
     * {@code {x, y, ancho, alto}} en coordenadas de la vista, o null si no hay. Con hueco, la pantalla del móvil no
     * oscurece el fondo ni pinta la carcasa ahí, y el HUD del juego no se dibuja. La vista no debe rellenarlo.
     */
    public int[] hueco() {
        return null;
    }

    /**
     * Si el ratón mueve la cabeza del jugador (como una mira: sin puntero) en vez de mover el puntero. Entonces los
     * movimientos llegan a {@link #mirar} y los clics a {@link #clicMira}; el clic derecho sigue siendo «atrás».
     */
    public boolean mira() {
        return false;
    }

    /** Con {@link #mira()}: el ratón se ha movido esos píxeles (del puntero, como al girar jugando). */
    public void mirar(double dx, double dy) {}

    /** Con {@link #mira()}: un clic (de cualquier botón menos el derecho). */
    public boolean clicMira(int boton) {
        return false;
    }

    /**
     * Se llama al principio de cada fotograma, antes de dibujar el móvil, con el {@code GuiGraphics} sin mover (en
     * coordenadas de la interfaz del juego). Si devuelve true, en este fotograma no se dibuja el móvil: la vista se
     * encarga (la cámara, al hacer la foto).
     */
    public boolean fotogramaPropio(GuiGraphics g) {
        return false;
    }
}
