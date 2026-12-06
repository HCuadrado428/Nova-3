package com.nova3.client.movil.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import com.nova3.Nova3;
import com.nova3.registro.Sonidos;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * Las piezas con las que se dibujan todas las pantallas del móvil: rectángulos, textos, iconos y botones, todo a
 * píxel entero para que el pixel art salga nítido. Las coordenadas son las de la pantalla del móvil (132×228).
 */
public final class Ui {

    private Ui() {}

    public static final ResourceLocation ICONOS = Nova3.id("textures/gui/movil/iconos.png");
    private static final int ICONOS_TAM = 256;

    // paleta (tema oscuro)
    public static final int FONDO = 0xFF0F1419, CABECERA = 0xFF1A2129, LINEA = 0xFF252D36, TARJETA = 0xFF1C242C,
            TEXTO = 0xFFEAEFF3, TEXTO2 = 0xFF8B96A1, ACENTO = 0xFF35D07F, AZUL = 0xFF4EA4F6, ROJO = 0xFFEF4B4B,
            AMARILLO = 0xFFF5C84C, BLANCO = 0xFFFFFFFF;

    // iconos de apps (24×24): del 0 al 9 en la fila de arriba de la hoja; del 10 en adelante, en la fila y=64
    public static final int APP_CHATS = 0, APP_LLAMAR = 1, APP_AGENDA = 2, APP_CAMARA = 3, APP_FOTOS = 4, APP_RELOJ = 5,
            APP_LINTERNA = 6, APP_AJUSTES = 7, APP_MINEGRAM = 8, APP_MAPA = 9, APP_BANCO = 10, APP_CAMARAS = 11,
            APP_AYUDA = 12;

    // glifos blancos de 9×9 (fila y=32 de la hoja, uno cada 10 px, 25 por fila)
    public static final int G_ATRAS = 0, G_MAS = 2, G_OK = 9, G_ALARMA = 18, G_DERECHA = 19, G_MENOS = 20, G_LINTERNA = 22,
            G_CAMPANA = 39, G_FLASH = 45, G_ENVIAR = 31, G_PAPELERA = 7, G_SALIR = 11, G_CHAT = 15, G_GRUPO = 16, G_PERSONA = 36;

    public static Font fuente() {
        return Minecraft.getInstance().font;
    }

    public static void rect(GuiGraphics g, int x, int y, int w, int h, int c) {
        g.fill(x, y, x + w, y + h, c);
    }

    /** Rectángulo con esquinas redondeadas "a píxeles" (radio r). */
    public static void redondo(GuiGraphics g, int x, int y, int w, int h, int r, int c) {
        r = Math.min(r, Math.min(w, h) / 2);
        if (r <= 0) {
            rect(g, x, y, w, h, c);
            return;
        }
        for (int i = 0; i < r; i++) {
            double dy = r - i - 0.5;
            int in = (int) Math.round(r - Math.sqrt(Math.max(0, r * r - dy * dy)));
            g.fill(x + in, y + i, x + w - in, y + i + 1, c);
            g.fill(x + in, y + h - i - 1, x + w - in, y + h - i, c);
        }
        g.fill(x, y + r, x + w, y + h - r, c);
    }

    public static void circulo(GuiGraphics g, int cx, int cy, int radio, int c) {
        redondo(g, cx - radio, cy - radio, radio * 2, radio * 2, radio, c);
    }

    public static void texto(GuiGraphics g, String s, int x, int y, int c) {
        g.drawString(fuente(), s, x, y, c, false);
    }

    public static void texto(GuiGraphics g, Component s, int x, int y, int c) {
        g.drawString(fuente(), s, x, y, c, false);
    }

    public static void centrado(GuiGraphics g, String s, int cx, int y, int c) {
        g.drawString(fuente(), s, cx - fuente().width(s) / 2, y, c, false);
    }

    public static void centrado(GuiGraphics g, Component s, int cx, int y, int c) {
        g.drawString(fuente(), s, cx - fuente().width(s) / 2, y, c, false);
    }

    public static int ancho(String s) {
        return fuente().width(s);
    }

    /** Recorta con "…" para que quepa en ese ancho. */
    public static String cortar(String s, int w) {
        Font f = fuente();
        if (f.width(s) <= w) return s;
        String e = "…";
        return f.plainSubstrByWidth(s, Math.max(0, w - f.width(e))) + e;
    }

    /** Texto con escala entera (2 = el doble), centrado en cx. */
    public static void grande(GuiGraphics g, String s, int cx, int y, int escala, int c) {
        g.pose().pushPose();
        g.pose().translate(cx - fuente().width(s) * escala / 2F, y, 0);
        g.pose().scale(escala, escala, 1);
        g.drawString(fuente(), s, 0, 0, c, false);
        g.pose().popPose();
    }

    /** El icono de una app (24×24). */
    public static void icono(GuiGraphics g, int app, int x, int y) {
        RenderSystem.enableBlend();
        if (app < 10) g.blit(ICONOS, x, y, app * 24, 0, 24, 24, ICONOS_TAM, ICONOS_TAM);
        else g.blit(ICONOS, x, y, (app - 10) * 24, 64, 24, 24, ICONOS_TAM, ICONOS_TAM);
    }

    /** Un glifo de 9×9 teñido de ese color. */
    public static void glifo(GuiGraphics g, int i, int x, int y, int color) {
        RenderSystem.enableBlend();
        g.setColor(((color >> 16) & 0xFF) / 255F, ((color >> 8) & 0xFF) / 255F, (color & 0xFF) / 255F, ((color >>> 24) & 0xFF) / 255F);
        g.blit(ICONOS, x, y, (i % 25) * 10, 32 + (i / 25) * 10, 9, 9, ICONOS_TAM, ICONOS_TAM);
        g.setColor(1, 1, 1, 1);
    }

    /** Botón redondo con un glifo en el centro. */
    public static void boton(GuiGraphics g, int cx, int cy, int radio, int fondo, int glifo, int colorGlifo) {
        circulo(g, cx, cy, radio, fondo);
        glifo(g, glifo, cx - 4, cy - 4, colorGlifo);
    }

    /** Un interruptor de los de deslizar, encendido o apagado. Mide 22×12. */
    public static void interruptor(GuiGraphics g, int x, int y, boolean encendido) {
        redondo(g, x, y, 22, 12, 6, encendido ? ACENTO : 0xFF3A444F);
        circulo(g, encendido ? x + 16 : x + 6, y + 6, 4, BLANCO);
    }

    /** El circulito rojo con un número (avisos sin ver). De 100 en adelante pone "99+". */
    public static void insignia(GuiGraphics g, int n, int cx, int cy) {
        String s = n > 99 ? "99+" : String.valueOf(n);
        int w = Math.max(9, anchoMini(s) + 6);
        redondo(g, cx - w / 2, cy - 4, w, 9, 4, ROJO);
        mini(g, s, cx - anchoMini(s) / 2, cy - 2, BLANCO);
    }

    public static boolean dentro(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && my >= y && mx < x + w && my < y + h;
    }

    public static boolean enCirculo(double mx, double my, int cx, int cy, int radio) {
        double dx = mx - cx, dy = my - cy;
        return dx * dx + dy * dy <= (radio + 1) * (radio + 1);
    }

    /** El "clic" de tocar la pantalla. */
    public static void clic() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(Sonidos.MOVIL_CLIC, 1.0F));
    }

    // ------------------------------------------------------------------ letra mini de 3×5 (horas y rótulos cortos)
    private static final String MINI = "0123456789:/%-." + "ABCDEFGHIJKLMNOPQRSTUVWXYZ#+!?·,'()Ñx";
    private static final String[] MINI_G = {
            "111101101101111", "010110010010111", "111001111100111", "111001111001111", "101101111001001",
            "111100111001111", "111100111101111", "111001010010010", "111101111101111", "111101111001111",
            "000010000010000", "001001010100100", "101001010100101", "000000111000000", "000000000000010",
            "010101111101101", "110101110101110", "011100100100011", "110101101101110", "111100110100111", "111100110100100", "011100101101011", "101101111101101", "111010010010111", "001001001101010", "101101110101101", "100100100100111", "101111111101101", "110101101101101", "010101101101010", "110101110100100", "010101101110011", "110101110101101", "011100010001110", "111010010010010", "101101101101111", "101101101101010", "101101111111101", "101101010101101", "101101010010010", "111001010100111", "101111101111101", "000010111010000", "010010010000010", "110001010000010", "000000010000000", "000000000010100", "010010000000000", "001010010010001", "100010010010100", "111000110101101", "000101010101000"};

    /** Las letras van en mayúsculas y sin tildes (la ñ sí). */
    private static char mini(char c) {
        if (c == 'x' || c == 'Ñ') return c;
        if (c == 'ñ') return 'Ñ';
        String n = java.text.Normalizer.normalize(String.valueOf(c), java.text.Normalizer.Form.NFD);
        return Character.toUpperCase(n.isEmpty() ? c : n.charAt(0));
    }

    public static int anchoMini(String s) {
        return Math.max(0, s.length() * 4 - 1);
    }

    /** Corta un texto en letra mini para que quepa en ese ancho (con ".." al final). */
    public static String cortarMini(String s, int ancho) {
        if (anchoMini(s) <= ancho) return s;
        int n = Math.max(0, (ancho + 1) / 4 - 2);
        return s.substring(0, Math.min(n, s.length())) + "..";
    }

    public static void mini(GuiGraphics g, String s, int x, int y, int c) {
        for (int i = 0; i < s.length(); i++) {
            int k = MINI.indexOf(mini(s.charAt(i)));
            if (k < 0) continue;
            String m = MINI_G[k];
            for (int py = 0; py < 5; py++)
                for (int px = 0; px < 3; px++)
                    if (m.charAt(py * 3 + px) == '1') g.fill(x + i * 4 + px, y + py, x + i * 4 + px + 1, y + py + 1, c);
        }
    }

    public static void miniCentrado(GuiGraphics g, String s, int cx, int y, int c) {
        mini(g, s, cx - anchoMini(s) / 2, y, c);
    }
}
