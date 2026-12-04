package com.nova3.client.admin;

import com.nova3.admin.Etiquetas;
import com.nova3.client.movil.ui.Ui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

/** Piezas que comparten las vistas del panel, con la paleta del móvil ({@link Ui}). */
public final class PanelUi {

    private PanelUi() {}

    /** Fondo de una fila o un botón con el ratón encima, y de lo que está elegido. */
    public static final int ENCIMA = 0xFF232C35, ELEGIDO = 0xFF26323D, APAGADO = 0xFF59636D;

    /** El color (opaco) de la etiqueta número {@code color} de la paleta de rangos. */
    public static int color(int color) {
        Integer rgb = Etiquetas.color(color).getColor();
        return 0xFF000000 | (rgb == null ? 0xFFFFFF : rgb);
    }

    /** Un rótulo pequeño de apartado. */
    public static void rotulo(GuiGraphics g, String texto, int x, int y) {
        Ui.texto(g, texto, x, y, Ui.TEXTO2);
    }

    /** Un botón de texto. */
    public static void boton(GuiGraphics g, int x, int y, int w, int h, String texto, int fondo, int colorTexto, boolean encima) {
        Ui.redondo(g, x, y, w, h, 3, encima ? aclarar(fondo) : fondo);
        Ui.centrado(g, Ui.cortar(texto, w - 6), x + w / 2, y + (h - 8) / 2, colorTexto);
    }

    public static int aclarar(int c) {
        int r = Math.min(255, ((c >> 16) & 0xFF) + 18), v = Math.min(255, ((c >> 8) & 0xFF) + 18), a = Math.min(255, (c & 0xFF) + 18);
        return (c & 0xFF000000) | (r << 16) | (v << 8) | a;
    }

    /** Una lista de filas de la misma altura que se desplaza con la rueda; lo que se sale de su hueco no se ve. */
    public static final class Filas {

        private int x, y, w, h, alto, total;
        private int desplazado;

        /** Dónde está, cuánto mide cada fila y cuántas hay. Hay que llamarlo antes de dibujar. */
        public void colocar(int x, int y, int w, int h, int alto, int total) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.alto = alto;
            this.total = total;
            desplazado = Mth.clamp(desplazado, 0, maximo());
        }

        private int maximo() {
            return Math.max(0, total * alto - h);
        }

        /** La y de la fila {@code i}. */
        public int yDe(int i) {
            return y + i * alto - desplazado;
        }

        /** La fila que hay bajo el ratón, o -1. */
        public int filaEn(double mx, double my) {
            if (!Ui.dentro(mx, my, x, y, w, h)) return -1;
            int i = (int) ((my - y + desplazado) / alto);
            return i >= 0 && i < total ? i : -1;
        }

        /** Dibuja las filas recortadas a su hueco y la barrita de la derecha si no caben todas. */
        public void dibujar(GuiGraphics g, Runnable filas) {
            g.flush();
            g.enableScissor(x, y, x + w, y + h);
            filas.run();
            g.flush();
            g.disableScissor();
            if (maximo() > 0) {
                int barra = Math.max(8, h * h / (total * alto));
                Ui.rect(g, x + w - 2, y + (h - barra) * desplazado / maximo(), 2, barra, 0x60FFFFFF);
            }
        }

        public boolean rueda(double mx, double my, double cuanto) {
            if (!Ui.dentro(mx, my, x, y, w, h) || maximo() == 0) return false;
            desplazado = Mth.clamp(desplazado - (int) Math.signum(cuanto) * alto, 0, maximo());
            return true;
        }

        /** Mueve la lista lo justo para que se vea la fila {@code i}. */
        public void verFila(int i) {
            if (i < 0) return;
            desplazado = Mth.clamp(desplazado, Math.max(0, (i + 1) * alto - h), i * alto);
            desplazado = Mth.clamp(desplazado, 0, maximo());
        }
    }
}
