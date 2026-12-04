package com.nova3.client.movil.minegram;

import com.nova3.client.movil.chats.Gente;
import com.nova3.client.movil.ui.Ui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;

/** Las piezas de dibujo propias de Minegram: la marca con su degradado, los corazones, los números y las horas. */
public final class MinegramUi {

    private MinegramUi() {}

    /** Los colores de la marca (los del icono) y el del me gusta. */
    public static final int ROSA = 0xFFE1306C, NARANJA = 0xFFF77737, MORADO = 0xFF9B4BD0, CORAZON = 0xFFFF3D5A, AZUL = 0xFF2E8FEA,
            NUEVO = 0xFF15202A;
    /** Glifos de la hoja: corazón lleno y vacío, bocadillo, lupa, casa, persona con más, cámara y foto. */
    public static final int G_CORAZON = 24, G_CORAZON_VACIO = 25, G_COMENTAR = 26, G_LUPA = 49, G_CASA = 37, G_SEGUIR = 34,
            G_CAMARA = 6, G_FOTO = 17;

    /** El corazón grande, píxel a píxel (el mismo dibujo que el glifo). */
    private static final String[] CORAZON_PX = {
            ".##...##.",
            "####.####",
            "#########",
            "#########",
            ".#######.",
            "..#####..",
            "...###...",
            "....#...."};

    private static int mezclar(int a, int b, float t) {
        t = Math.max(0, Math.min(1, t));
        int r = (int) (((a >> 16) & 0xFF) * (1 - t) + ((b >> 16) & 0xFF) * t);
        int v = (int) (((a >> 8) & 0xFF) * (1 - t) + ((b >> 8) & 0xFF) * t);
        int z = (int) ((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
        return 0xFF000000 | (r << 16) | (v << 8) | z;
    }

    /** El degradado de la marca: de naranja a rosa a morado (t de 0 a 1). */
    public static int degradado(float t) {
        return t < 0.5F ? mezclar(NARANJA, ROSA, t * 2) : mezclar(ROSA, MORADO, (t - 0.5F) * 2);
    }

    /** Un texto con el degradado de la marca, letra a letra. @return lo que ocupa */
    public static int marca(GuiGraphics g, String s, int x, int y) {
        int total = Math.max(1, Ui.ancho(s)), dx = 0;
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            String letra = new String(Character.toChars(cp));
            Ui.texto(g, letra, x + dx, y, degradado((dx + Ui.ancho(letra) / 2F) / total));
            dx += Ui.ancho(letra);
            i += Character.charCount(cp);
        }
        return dx;
    }

    /** Una raya con el degradado de la marca. */
    public static void raya(GuiGraphics g, int x, int y, int w, int h) {
        for (int i = 0; i < w; i++) Ui.rect(g, x + i, y, 1, h, degradado(i / (float) Math.max(1, w - 1)));
    }

    /** El corazón grande centrado en (cx, cy), con cada píxel de {@code px}, de ese color (con su transparencia). */
    public static void corazon(GuiGraphics g, float cx, float cy, float px, int color) {
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        g.pose().scale(px, px, 1);
        g.pose().translate(-4.5F, -4F, 0);
        for (int y = 0; y < CORAZON_PX.length; y++)
            for (int x = 0; x < CORAZON_PX[y].length(); x++)
                if (CORAZON_PX[y].charAt(x) == '#') g.fill(x, y, x + 1, y + 1, color);
        g.pose().popPose();
    }

    /**
     * El corazón que sale al dar me gusta con doble clic: crece de golpe, rebota y se desvanece. {@code t} en segundos
     * desde el doble clic. @return si sigue a la vista
     */
    public static boolean corazonAnimado(GuiGraphics g, float cx, float cy, float t) {
        if (t < 0 || t > 0.9F) return false;
        float escala = t < 0.12F ? 0.4F + t / 0.12F * 0.95F : t < 0.24F ? 1.35F - (t - 0.12F) / 0.12F * 0.35F : 1F;
        float alfa = t < 0.55F ? 1F : 1F - (t - 0.55F) / 0.35F;
        int a = Math.max(0, Math.min(255, Math.round(alfa * 235)));
        g.pose().pushPose();
        g.pose().translate(0, 0, 50);
        corazon(g, cx + 1.5F, cy + 2, 5.5F * escala, (Math.round(a * 0.35F) << 24));
        corazon(g, cx, cy, 5.5F * escala, (a << 24) | 0xFFFFFF);
        g.pose().popPose();
        return true;
    }

    /** El glifo del corazón (lleno y rojo si me gusta), con un saltito durante {@code t} segundos tras darlo. */
    public static void corazonPequeno(GuiGraphics g, int x, int y, boolean lleno, float t) {
        float s = t >= 0 && t < 0.3F ? 1F + 0.45F * (float) Math.sin(Math.PI * t / 0.3F) : 1F;
        g.pose().pushPose();
        g.pose().translate(x + 4.5F, y + 4.5F, 0);
        g.pose().scale(s, s, 1);
        g.pose().translate(-4.5F, -4.5F, 0);
        Ui.glifo(g, lleno ? G_CORAZON : G_CORAZON_VACIO, 0, 0, lleno ? CORAZON : Ui.TEXTO);
        g.pose().popPose();
    }

    /** El avatar de una persona, a cualquier tamaño (con la inicial más grande en los grandes). */
    public static void avatar(GuiGraphics g, String nombre, int cx, int cy, int radio) {
        if (radio < 12) {
            Gente.avatar(g, nombre, false, cx, cy, radio, false);
            return;
        }
        Ui.circulo(g, cx, cy, radio + 1, Ui.FONDO);
        Ui.circulo(g, cx, cy, radio, Gente.color(nombre));
        String inicial = nombre.isEmpty() ? "?" : nombre.substring(0, nombre.offsetByCodePoints(0, 1)).toUpperCase();
        Ui.grande(g, inicial, cx + 1, cy - 7, 2, Ui.BLANCO);
    }

    /** Un número corto: 950, 1.234, 12 mil. */
    public static String numero(int n) {
        if (n >= 10_000) return I18n.get("movil.nova3.minegram.mil", n / 1000);
        if (n < 1000) return String.valueOf(n);
        return n / 1000 + "." + String.format("%03d", n % 1000);
    }

    /** Cuánto hace: ahora, 5 min, 3 h, 2 d, o la fecha. */
    public static String hace(long cuando) {
        long s = Math.max(0, (System.currentTimeMillis() - cuando) / 1000);
        if (s < 60) return I18n.get("movil.nova3.minegram.ahora");
        if (s < 3600) return I18n.get("movil.nova3.minegram.min", s / 60);
        if (s < 86400) return I18n.get("movil.nova3.minegram.h", s / 3600);
        if (s < 7 * 86400) return I18n.get("movil.nova3.minegram.d", s / 86400);
        return Gente.horaCorta(cuando);
    }
}
