package com.nova3.client.movil.fotos;

/**
 * Los filtros de la cámara. Se aplican a la foto ya hecha (sobre sus píxeles, fuera del hilo del juego), nunca al
 * visor, que es el mundo tal cual.
 */
public enum Filtro {
    NORMAL(0xFFEAEFF3), BYN(0xFF9A9A9A), SEPIA(0xFFB08A5E), VIVO(0xFFEF4B8B), CALIDO(0xFFF5A24C), FRIO(0xFF4EA4F6), ANTIGUO(0xFFC9B48A);

    /** Un color que lo representa (la bolita de la elección). */
    public final int muestra;

    Filtro(int muestra) {
        this.muestra = muestra;
    }

    public String clave() {
        return "movil.nova3.camara.filtro." + name().toLowerCase();
    }

    public Filtro mover(int cuanto) {
        Filtro[] todos = values();
        return todos[Math.floorMod(ordinal() + cuanto, todos.length)];
    }

    private static int c(double v) {
        return (int) Math.max(0, Math.min(255, Math.round(v)));
    }

    /** Aplica el filtro a esos píxeles (0xRRGGBB, fila a fila), sobre ellos mismos. */
    public void aplicar(int[] px, int w, int h) {
        if (this == NORMAL) return;
        double cx = (w - 1) / 2.0, cy = (h - 1) / 2.0, radio = Math.sqrt(cx * cx + cy * cy);
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                int i = y * w + x, p = px[i];
                double r = (p >> 16) & 0xFF, g = (p >> 8) & 0xFF, b = p & 0xFF;
                double l = 0.299 * r + 0.587 * g + 0.114 * b;
                double nr, ng, nb;
                switch (this) {
                    case BYN -> {
                        double v = (l - 128) * 1.12 + 128;
                        nr = ng = nb = v;
                    }
                    case SEPIA -> {
                        nr = 0.393 * r + 0.769 * g + 0.189 * b;
                        ng = 0.349 * r + 0.686 * g + 0.168 * b;
                        nb = 0.272 * r + 0.534 * g + 0.131 * b;
                    }
                    case VIVO -> {
                        double s = 1.4;
                        nr = ((l + (r - l) * s) - 128) * 1.08 + 128;
                        ng = ((l + (g - l) * s) - 128) * 1.08 + 128;
                        nb = ((l + (b - l) * s) - 128) * 1.08 + 128;
                    }
                    case CALIDO -> {
                        nr = r * 1.08 + 10;
                        ng = g * 1.02 + 4;
                        nb = b * 0.86;
                    }
                    case FRIO -> {
                        nr = r * 0.88;
                        ng = g * 1.0 + 3;
                        nb = b * 1.08 + 14;
                    }
                    default -> {
                        // antiguo: medio desteñido, amarillento, con los negros lavados y las esquinas oscuras
                        double sr = 0.393 * r + 0.769 * g + 0.189 * b, sg = 0.349 * r + 0.686 * g + 0.168 * b, sb = 0.272 * r + 0.534 * g + 0.131 * b;
                        nr = (r * 0.35 + sr * 0.65) * 0.82 + 30;
                        ng = (g * 0.35 + sg * 0.65) * 0.82 + 24;
                        nb = (b * 0.35 + sb * 0.65) * 0.78 + 14;
                        double dx = x - cx, dy = y - cy, d = Math.sqrt(dx * dx + dy * dy) / radio;
                        double sombra = 1 - 0.45 * Math.max(0, d - 0.45) / 0.55;
                        nr *= sombra;
                        ng *= sombra;
                        nb *= sombra;
                    }
                }
                px[i] = (c(nr) << 16) | (c(ng) << 8) | c(nb);
            }
    }
}
