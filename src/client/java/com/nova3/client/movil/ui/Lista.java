package com.nova3.client.movil.ui;

import com.nova3.client.movil.MovilScreen;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

/**
 * Una zona que se desplaza en vertical (lista de chats, mensajes de un chat, contactos). La vista dice dónde está y
 * cuánto mide su contenido, y dibuja el contenido ya desplazado dentro de {@link #dibujar}; lo que se sale no se ve.
 * Se mueve con la rueda o arrastrando.
 */
public class Lista {

    private int x, y, w, h, altoContenido;
    private double desplazado;

    /** Dónde está la lista y cuánto mide todo su contenido. Hay que llamarlo antes de dibujar. */
    public void colocar(int x, int y, int w, int h, int altoContenido) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        this.altoContenido = altoContenido;
        desplazado = Mth.clamp(desplazado, 0, maximo());
    }

    private int maximo() {
        return Math.max(0, altoContenido - h);
    }

    /** La coordenada y en la que hay que dibujar el principio del contenido. */
    public int origenY() {
        return y - (int) desplazado;
    }

    public boolean alFinal() {
        return desplazado >= maximo() - 1;
    }

    public void irAlFinal() {
        desplazado = maximo();
    }

    /** Desplaza el contenido esos píxeles (hacia abajo si es positivo), sin salirse. */
    public void mover(double cuanto) {
        desplazado = Mth.clamp(desplazado + cuanto, 0, maximo());
    }

    public boolean alPrincipio() {
        return desplazado <= 1;
    }

    public void irAlPrincipio() {
        desplazado = 0;
    }

    public boolean dentro(double mx, double my) {
        return Ui.dentro(mx, my, x, y, w, h);
    }

    /** Dibuja el contenido recortado a la zona de la lista, y la barrita de la derecha si no cabe todo. */
    public void dibujar(GuiGraphics g, MovilScreen movil, Runnable contenido) {
        movil.recortar(g, x, y, w, h, contenido);
        if (maximo() > 0) {
            int alto = Math.max(8, h * h / altoContenido);
            int arriba = y + (int) ((h - alto) * desplazado / maximo());
            Ui.rect(g, x + w - 2, arriba, 1, alto, 0x60FFFFFF);
        }
    }

    public boolean rueda(double mx, double my, double cuanto) {
        if (!dentro(mx, my) || maximo() == 0) return false;
        desplazado = Mth.clamp(desplazado - cuanto * 14, 0, maximo());
        return true;
    }

    public boolean arrastre(double mx, double my, double dy) {
        if (!dentro(mx, my) || maximo() == 0) return false;
        desplazado = Mth.clamp(desplazado - dy, 0, maximo());
        return true;
    }
}
