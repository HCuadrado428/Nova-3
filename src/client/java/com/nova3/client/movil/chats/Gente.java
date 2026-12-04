package com.nova3.client.movil.chats;

import com.nova3.client.movil.Vista;
import com.nova3.client.movil.ui.Ui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

/** Lo que comparten las pantallas de la agenda y los chats: el circulito de cada persona, las filas y las horas. */
public final class Gente {

    private Gente() {}

    public static final int GRIS = 0xFF59636D, FILA = 24;
    private static final int[] COLORES = {0xFF3B82C4, 0xFFC4573B, 0xFF8A56C2, 0xFF2F9E77, 0xFFC28B2C, 0xFFB8478F, 0xFF4C6FD1, 0xFF5E9E2F};

    /** Un color fijo para cada nombre. */
    public static int color(String nombre) {
        return COLORES[Math.floorMod(nombre.hashCode(), COLORES.length)];
    }

    /** El circulito de una persona (con su inicial) o de un grupo. */
    public static void avatar(GuiGraphics g, String nombre, boolean grupo, int cx, int cy, int radio, boolean gris) {
        Ui.circulo(g, cx, cy, radio, gris ? 0xFF323B45 : color(nombre));
        int tinta = gris ? Ui.TEXTO2 : Ui.BLANCO;
        if (grupo) {
            Ui.glifo(g, Ui.G_GRUPO, cx - 4, cy - 4, tinta);
            return;
        }
        String inicial = nombre.isEmpty() ? "?" : nombre.substring(0, nombre.offsetByCodePoints(0, 1)).toUpperCase();
        Ui.texto(g, inicial, cx - (Ui.ancho(inicial) - 1) / 2, cy - 4, tinta);
    }

    /** Una fila con una persona: circulito, nombre y debajo su estado en pequeño. */
    public static void fila(GuiGraphics g, String nombre, boolean grupo, String estado, int colorEstado, int y, int anchoNombre, boolean encima) {
        if (encima) Ui.rect(g, 0, y, Vista.W, FILA, 0xFF171E26);
        avatar(g, nombre, grupo, 15, y + FILA / 2, 8, false);
        if (estado.isEmpty()) {
            Ui.texto(g, Ui.cortar(nombre, anchoNombre), 28, y + 8, Ui.TEXTO);
            return;
        }
        Ui.texto(g, Ui.cortar(nombre, anchoNombre), 28, y + 4, Ui.TEXTO);
        Ui.circulo(g, 30, y + 17, 2, colorEstado);
        Ui.mini(g, estado, 35, y + 15, colorEstado);
    }

    /** Un texto centrado que se parte en varias líneas si no cabe. */
    public static void parrafo(GuiGraphics g, Component texto, int cx, int y, int ancho, int color) {
        for (FormattedCharSequence linea : Ui.fuente().split(texto, ancho)) {
            g.drawString(Ui.fuente(), linea, cx - Ui.fuente().width(linea) / 2, y, color, false);
            y += 10;
        }
    }

    private static LocalDateTime local(long cuando) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(cuando), ZoneId.systemDefault());
    }

    /** La hora de un mensaje para la lista de chats: la hora si es de hoy, y si no el día. */
    public static String horaCorta(long cuando) {
        LocalDateTime t = local(cuando);
        return t.toLocalDate().equals(LocalDate.now()) ? String.format("%02d:%02d", t.getHour(), t.getMinute())
                : String.format("%02d/%02d", t.getDayOfMonth(), t.getMonthValue());
    }

    /** La hora de un mensaje dentro del chat: con el día delante si no es de hoy. */
    public static String hora(long cuando) {
        LocalDateTime t = local(cuando);
        String hora = String.format("%02d:%02d", t.getHour(), t.getMinute());
        return t.toLocalDate().equals(LocalDate.now()) ? hora : String.format("%02d/%02d ", t.getDayOfMonth(), t.getMonthValue()) + hora;
    }
}
