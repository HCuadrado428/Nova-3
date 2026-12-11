package com.nova3.client.banco;

import com.nova3.banco.Movimiento;
import com.nova3.client.movil.ui.Ui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

/** Lo que comparten la app Banco y la pantalla del cajero: la esmeralda, los importes y los botones. */
public final class BancoUi {

    private BancoUi() {}

    /** Glifos de la hoja del móvil que usa el banco: flecha que sale, flecha que entra, borrar y las dos flechas. */
    public static final int G_SALE = 12, G_ENTRA = 13, G_BORRAR = 21, G_CAMBIO = 33;

    public static final int OSCURO = 0xFF0A0E12, APAGADO = 0xFF59636D, TECLA = 0xFF222B34, TECLA_ENCIMA = 0xFF34404C;

    /** Tamaño de la esmeralda a escala 1. */
    public static final int GEMA_W = 7, GEMA_H = 8;
    /** La esmeralda, píxel a píxel: borde, luz, brillo, verde y sombra. */
    private static final String[] GEMA = {
            "..XXX..",
            ".XLLMX.",
            "XLBLMMX",
            "XLLMMSX",
            "XLMMMSX",
            "XMMMSSX",
            ".XMSSX.",
            "..XXX.."};

    private static int colorGema(char c) {
        return switch (c) {
            case 'X' -> 0xFF0A5C33;
            case 'L' -> 0xFF7DF2A6;
            case 'B' -> 0xFFE4FFEE;
            case 'M' -> 0xFF22D46B;
            case 'S' -> 0xFF109A4A;
            default -> 0;
        };
    }

    /** Dibuja la esmeralda (el símbolo del dinero) con cada píxel de ese tamaño. */
    public static void gema(GuiGraphics g, int x, int y, int escala) {
        for (int fy = 0; fy < GEMA_H; fy++)
            for (int fx = 0; fx < GEMA_W; fx++) {
                int c = colorGema(GEMA[fy].charAt(fx));
                if (c != 0) g.fill(x + fx * escala, y + fy * escala, x + (fx + 1) * escala, y + (fy + 1) * escala, c);
            }
    }

    /** Un importe con los miles separados: 12.500 (el separador depende del idioma). */
    public static String importe(long n) {
        String separador = I18n.get("banco.nova3.miles");
        if (separador.length() != 1) separador = ".";
        String cifras = Long.toString(Math.abs(n));
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < cifras.length(); i++) {
            if (i > 0 && (cifras.length() - i) % 3 == 0) s.append(separador);
            s.append(cifras.charAt(i));
        }
        return (n < 0 ? "-" : "") + s;
    }

    /** Cuánto ocupa a lo ancho un importe con su esmeralda a esa escala. */
    public static int anchoImporte(String texto, int escala) {
        return (GEMA_W + 3) * escala + Ui.ancho(texto) * escala - escala;
    }

    /** La mayor escala (de {@code maxima} a 1) a la que ese importe cabe en ese ancho. */
    public static int escalaQueCabe(String texto, int ancho, int maxima) {
        for (int e = maxima; e > 1; e--)
            if (anchoImporte(texto, e) <= ancho) return e;
        return 1;
    }

    /** Un importe con la esmeralda delante, empezando en x. */
    public static void importe(GuiGraphics g, String texto, int x, int y, int escala, int color) {
        gema(g, x, y, escala);
        g.pose().pushPose();
        g.pose().translate(x + (GEMA_W + 3) * escala, y + (escala > 1 ? escala / 2 : 0), 0);
        g.pose().scale(escala, escala, 1);
        g.drawString(Ui.fuente(), texto, 0, 0, color, false);
        g.pose().popPose();
    }

    public static void importeCentrado(GuiGraphics g, String texto, int cx, int y, int escala, int color) {
        importe(g, texto, cx - anchoImporte(texto, escala) / 2, y, escala, color);
    }

    public static void importeADerecha(GuiGraphics g, String texto, int xDerecha, int y, int escala, int color) {
        importe(g, texto, xDerecha - anchoImporte(texto, escala), y, escala, color);
    }

    /** Un botón de texto con las esquinas redondeadas. */
    public static void boton(GuiGraphics g, int x, int y, int w, int h, String texto, int fondo, int tinta) {
        Ui.redondo(g, x, y, w, h, Math.min(5, h / 2), fondo);
        Ui.centrado(g, Ui.cortar(texto, w - 6), x + w / 2, y + (h - 8) / 2, tinta);
    }

    /** Un color un poco más claro, para cuando el ratón está encima. */
    public static int aclarar(int c) {
        int r = Math.min(255, ((c >> 16) & 0xFF) + 22), v = Math.min(255, ((c >> 8) & 0xFF) + 22), a = Math.min(255, (c & 0xFF) + 22);
        return (c & 0xFF000000) | (r << 16) | (v << 8) | a;
    }

    /** El título de un movimiento: con quién fue, o qué fue. */
    public static String titulo(Movimiento m) {
        return switch (m.tipo()) {
            case Movimiento.ENVIADO, Movimiento.RECIBIDO -> m.nombre().isEmpty() ? "?" : m.nombre();
            case Movimiento.INGRESO -> I18n.get("banco.nova3.mov.ingreso");
            case Movimiento.RETIRADA -> I18n.get("banco.nova3.mov.retirada");
            case Movimiento.AJUSTE -> I18n.get("banco.nova3.mov.ajuste");
            case Movimiento.COMPRA -> I18n.get("banco.nova3.mov.compra");
            default -> I18n.get("banco.nova3.mov.otro");
        };
    }

    /** Cuándo fue un movimiento: la hora si es de hoy, y si no el día y la hora. */
    public static String cuando(long cuando) {
        LocalDateTime t = LocalDateTime.ofInstant(Instant.ofEpochMilli(cuando), ZoneId.systemDefault());
        String hora = String.format("%02d:%02d", t.getHour(), t.getMinute());
        return t.toLocalDate().equals(LocalDate.now()) ? hora : String.format("%02d/%02d ", t.getDayOfMonth(), t.getMonthValue()) + hora;
    }
}
