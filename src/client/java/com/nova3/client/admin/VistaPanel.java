package com.nova3.client.admin;

import net.minecraft.client.gui.GuiGraphics;

/**
 * Lo que se ve de una sección dentro del panel. Antes de cada llamada el panel le dice dónde está su hueco
 * ({@link #x}, {@link #y}, {@link #w}, {@link #h}, en coordenadas de la interfaz del juego): la vista dibuja ahí dentro.
 */
public abstract class VistaPanel {

    protected int x, y, w, h;

    /** Le dice a la vista dónde está su hueco. Lo llama quien la tiene dentro (el panel, o una vista que lleva otras). */
    public final void colocar(int x, int y, int w, int h) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
    }

    /** 20 veces por segundo mientras está a la vista. */
    public void tic() {}

    public abstract void dibujar(GuiGraphics g, int mx, int my);

    /** @return si el clic era para algo de la vista */
    public boolean clic(double mx, double my, int boton) {
        return false;
    }

    public boolean rueda(double mx, double my, double cuanto) {
        return false;
    }

    public boolean tecla(int codigo) {
        return false;
    }

    /** Una letra escrita con el teclado. */
    public boolean letra(char letra) {
        return false;
    }

    /** Si ahora mismo se está escribiendo texto: entonces la tecla del panel escribe su letra en vez de cerrarlo. */
    public boolean escribiendo() {
        return false;
    }
}
