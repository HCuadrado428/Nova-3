package com.nova3.client.movil.llamadas;

import com.nova3.client.movil.Vista;
import com.nova3.client.movil.chats.Gente;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.llamadas.Cara;
import com.nova3.movil.llamadas.EstadoLlamada;
import com.nova3.movil.llamadas.Llamada;
import com.nova3.movil.llamadas.Llamadas;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * La pantalla de una llamada: entrante (coger o rechazar), llamando, en curso (micro, cámara, colgar) y, si alguien
 * tiene la cámara puesta, la videollamada: los demás a pantalla completa (en mosaico si son varios) y mi imagen pequeña
 * arriba a la derecha. Con mi cámara de atrás, mi imagen es un hueco por el que se ve el mundo de verdad (lo mismo que
 * se manda), y el HUD y la mano no se dibujan.
 *
 * <p><b>Hueco conocido:</b> con una pantalla abierta el juego dibuja el HUD aunque esté quitado ({@code hideGui}) y solo
 * se salta sus propias partes; lo que otros mods dibujan con {@code HudRenderCallback} (Fabric lo llama al final, sin
 * mirar {@code hideGui}) sí puede salir en el vídeo de la cámara de atrás.
 */
public class VistaLlamada extends Vista {

    /** Dónde va mi imagen pequeña (y el hueco, con la cámara de atrás). */
    static final int HX = W - 44, HY = 16, HW = 38, HH = 50;
    private static final int R_GRANDE = 12, R_PEQUE = 9;
    private static final int TICS_FIN = 45;
    /** Lo que se espera el primer fotograma de la cámara de atrás de alguien antes de decir que no llega imagen. */
    private static final long SIN_IMAGEN_MS = 6000L;

    /** Sin botones ni rótulos: solo el vídeo. */
    private boolean completa;
    private int ticsFin = -1;
    /** Si he puesto yo {@code hideGui} (para la cámara de atrás) y cómo estaba. */
    private boolean guiQuitada, guiAntes;
    /** Cuántos fotogramas seguidos se han dibujado ya con el HUD quitado (con la cámara de atrás). */
    private int sinHud;

    // ------------------------------------------------------------------ cuándo se ve qué

    private static EstadoLlamada e() {
        return LlamadasCliente.estado;
    }

    /** Si se ve la videollamada: estoy dentro, ya está en curso y alguien tiene la cámara puesta. */
    public static boolean conVideo() {
        EstadoLlamada e = e();
        if (e == null || !LlamadasCliente.dentro() || !LlamadasCliente.enCurso()) return false;
        for (EstadoLlamada.Persona p : e.gente())
            if (p.estado() == Llamada.DENTRO && p.camara() != Llamada.CAM_NO) return true;
        return false;
    }

    private static boolean trasera() {
        return LlamadasCliente.dentro() && LlamadasCliente.enCurso() && LlamadasCliente.miCamara() == Llamada.CAM_TRASERA;
    }

    /** Los demás que están dentro. */
    private static List<EstadoLlamada.Persona> otros() {
        List<EstadoLlamada.Persona> l = new ArrayList<>();
        EstadoLlamada e = e();
        if (e == null) return l;
        UUID yo = LlamadasCliente.yo();
        for (EstadoLlamada.Persona p : e.gente())
            if (!p.id().equals(yo) && p.estado() == Llamada.DENTRO) l.add(p);
        return l;
    }

    private static boolean habla(UUID quien) {
        Cara c = LlamadasCliente.CARAS.get(quien);
        return c != null && c.habla();
    }

    @Override
    public int[] hueco() {
        return trasera() && conVideo() ? new int[]{HX, HY, HW, HH} : null;
    }

    /**
     * Cada fotograma, al empezar a dibujar el móvil (el mundo y el HUD de este fotograma ya están dibujados). Con la cámara
     * de atrás: primero se quita el HUD y solo se copia el mundo cuando ya se ha dibujado al menos un fotograma entero sin
     * él (si se acaba de quitar ahora, este fotograma aún lo lleva, con la barra y el chat).
     */
    @Override
    public boolean fotogramaPropio(GuiGraphics g) {
        if (!trasera()) {
            sinHud = 0;
            return false;
        }
        quitarGui();
        boolean limpio = sinHud >= 1;
        sinHud = Math.min(sinHud + 1, 1000);
        if (limpio && LlamadasCliente.estado != null) VideoLlamadaCliente.fotograma(LlamadasCliente.estado.presupuesto());
        return false;
    }

    /** Quita el HUD (y la mano) para la cámara de atrás; si estaba puesto, la cuenta de fotogramas sin él vuelve a cero. */
    private void quitarGui() {
        Minecraft mc = Minecraft.getInstance();
        if (!guiQuitada) {
            guiAntes = mc.options.hideGui;
            guiQuitada = true;
            sinHud = 0;
        }
        if (!mc.options.hideGui) {
            mc.options.hideGui = true;
            sinHud = 0;
        }
    }

    @Override
    public void tic() {
        EstadoLlamada e = e();
        if (e == null && !LlamadasCliente.esperando()) {
            // se acabó: se dice por qué un momento y se vuelve
            if (ticsFin < 0) ticsFin = LlamadasCliente.finMotivo >= 0 ? TICS_FIN : 1;
            if (--ticsFin <= 0) {
                ticsFin = -1;
                movil.atras();
                return;
            }
        }
        // con la cámara de atrás, ni HUD ni mano (en lo que se manda tampoco)
        if (trasera()) quitarGui();
        else {
            restaurarGui();
            if (VideoLlamadaCliente.mandando()) VideoLlamadaCliente.parar();
        }
        if (!conVideo()) completa = false;
    }

    private void restaurarGui() {
        if (!guiQuitada) return;
        guiQuitada = false;
        Minecraft.getInstance().options.hideGui = guiAntes;
    }

    @Override
    public void alCerrar() {
        restaurarGui();
        VideoLlamadaCliente.parar();
    }

    // ------------------------------------------------------------------ dibujar

    @Override
    public void dibujar(GuiGraphics g, int mx, int my, float parcial) {
        if (conVideo()) dibujarVideo(g, mx, my);
        else dibujarVoz(g, mx, my);
    }

    private static int yBotones() {
        return H - ABAJO - 30;
    }

    private void dibujarVoz(GuiGraphics g, int mx, int my) {
        EstadoLlamada e = e();
        g.fillGradient(0, 0, W, H, 0xFF1D2B38, 0xFF0F1419);
        String nombre = e != null ? e.nombre() : LlamadasCliente.esperando() ? LlamadasCliente.pedidaNombre : LlamadasCliente.finNombre;
        boolean grupo = e != null && e.chat() >= 0;
        // si habla alguien de los demás, un anillo alrededor
        boolean alguienHabla = false;
        for (EstadoLlamada.Persona p : otros()) alguienHabla |= habla(p.id());
        if (alguienHabla) Ui.circulo(g, W / 2, 62, 25, Ui.ACENTO);
        avatarGrande(g, nombre.isEmpty() ? "?" : nombre, grupo, W / 2, 62, 22);
        Ui.centrado(g, Ui.cortar(nombre, W - 12), W / 2, 94, Ui.TEXTO);
        String estado;
        int color = Ui.TEXTO2;
        if (e == null && !LlamadasCliente.esperando()) {
            estado = AvisoLlamada.textoFin(LlamadasCliente.finMotivo);
            color = Ui.ROJO;
        } else if (e == null || (LlamadasCliente.dentro() && !LlamadasCliente.enCurso()))
            estado = I18n.get("movil.nova3.llamadas.llamando");
        else if (LlamadasCliente.entrante())
            estado = I18n.get(e.video() ? "movil.nova3.llamadas.entrante_video" : "movil.nova3.llamadas.entrante");
        else {
            estado = Llamadas.duracion(LlamadasCliente.duracion());
            color = Ui.ACENTO;
        }
        Ui.centrado(g, Ui.cortar(estado, W - 12), W / 2, 106, color);
        if (e == null) {
            if (LlamadasCliente.esperando()) botonesLlamando(g);
            return;
        }
        avisoVoz(g, e, 120);
        if (grupo) gente(g, e, 140);
        if (LlamadasCliente.entrante()) {
            Ui.boton(g, W / 2 - 32, yBotones(), R_GRANDE, Ui.ROJO, LlamadasCliente.G_COLGAR, Ui.BLANCO);
            Ui.boton(g, W / 2 + 32, yBotones(), R_GRANDE, Ui.ACENTO, e.video() ? LlamadasCliente.G_VIDEO : LlamadasCliente.G_TELEFONO, Ui.BLANCO);
            String ayuda = I18n.get("movil.nova3.llamadas.tecla_coger_corto", AvisoLlamada.tecla());
            Ui.centrado(g, Ui.cortar(ayuda, W - 8), W / 2, yBotones() + 17, Ui.TEXTO2);
            return;
        }
        EstadoLlamada.Persona yo = LlamadasCliente.mio();
        boolean silenciado = yo != null && yo.silenciado();
        Ui.boton(g, W / 2 - 36, yBotones(), R_GRANDE, silenciado ? Ui.BLANCO : 0xFF2C3844, silenciado ? LlamadasCliente.G_MICRO_NO : LlamadasCliente.G_MICRO,
                silenciado ? 0xFF0F1419 : Ui.BLANCO);
        boolean puedeVideo = LlamadasCliente.enCurso();
        Ui.boton(g, W / 2, yBotones(), R_GRANDE, 0xFF2C3844, LlamadasCliente.G_VIDEO, puedeVideo ? Ui.BLANCO : Ui.TEXTO2);
        Ui.boton(g, W / 2 + 36, yBotones(), R_GRANDE, Ui.ROJO, LlamadasCliente.G_COLGAR, Ui.BLANCO);
        Ui.centrado(g, Ui.cortar(I18n.get("movil.nova3.llamadas.tecla_colgar", AvisoLlamada.tecla()), W - 8), W / 2, yBotones() + 17, Ui.TEXTO2);
    }

    /** El circulito de la persona (o del grupo), en grande y con su inicial también en grande. */
    private static void avatarGrande(GuiGraphics g, String nombre, boolean grupo, int cx, int cy, int radio) {
        if (grupo) {
            Gente.avatar(g, nombre, true, cx, cy, radio, false);
            return;
        }
        Ui.circulo(g, cx, cy, radio, Gente.color(nombre));
        String inicial = nombre.substring(0, nombre.offsetByCodePoints(0, 1)).toUpperCase();
        Ui.grande(g, inicial, cx + 1, cy - 11, 3, Ui.BLANCO);
    }

    private static void botonesLlamando(GuiGraphics g) {
        Ui.boton(g, W / 2, yBotones(), R_GRANDE, Ui.ROJO, LlamadasCliente.G_COLGAR, Ui.BLANCO);
    }

    /** Si no se va a oír: el servidor no tiene chat de voz, o alguien de la llamada no lo tiene puesto. */
    private static void avisoVoz(GuiGraphics g, EstadoLlamada e, int y) {
        Component aviso = null;
        if (!e.vozServidor()) aviso = Component.translatable("movil.nova3.llamadas.sin_voz_servidor");
        else for (EstadoLlamada.Persona p : e.gente())
            if (p.estado() == Llamada.DENTRO && !p.voz()) {
                aviso = Component.translatable(p.id().equals(LlamadasCliente.yo()) ? "movil.nova3.llamadas.sin_voz_yo" : "movil.nova3.llamadas.sin_voz", p.nombre());
                break;
            }
        if (aviso != null) Gente.parrafo(g, aviso, W / 2, y, W - 16, Ui.AMARILLO);
    }

    /** En una de grupo, la gente: quién está dentro, a quién le suena y quién habla. */
    private static void gente(GuiGraphics g, EstadoLlamada e, int y) {
        UUID yo = LlamadasCliente.yo();
        for (EstadoLlamada.Persona p : e.gente()) {
            if (p.id().equals(yo)) continue;
            if (y > yBotones() - 22) break;
            boolean dentro = p.estado() == Llamada.DENTRO;
            Ui.circulo(g, 14, y + 4, 2, dentro ? (habla(p.id()) ? Ui.ACENTO : 0xFF7FD9A8) : Ui.AMARILLO);
            Ui.texto(g, Ui.cortar(p.nombre(), W - 50), 20, y, dentro ? Ui.TEXTO : Ui.TEXTO2);
            if (p.silenciado()) Ui.glifo(g, LlamadasCliente.G_MICRO_NO, W - 16, y - 1, Ui.TEXTO2);
            else if (!dentro) Ui.mini(g, "...", W - 18, y + 2, Ui.TEXTO2);
            y += 11;
        }
    }

    /** Los trozos de la pantalla que no son el hueco (o la pantalla entera, si no hay hueco). */
    private int[][] trozos() {
        if (hueco() == null) return new int[][]{{0, 0, W, H}};
        return new int[][]{{0, 0, W, HY}, {0, HY, HX, HH}, {HX + HW, HY, W - HX - HW, HH}, {0, HY + HH, W, H - HY - HH}};
    }

    private void dibujarVideo(GuiGraphics g, int mx, int my) {
        EstadoLlamada e = e();
        List<EstadoLlamada.Persona> otros = otros();
        int n = Math.max(1, otros.size()), cols = n <= 2 ? 1 : 2, filas = (n + cols - 1) / cols;
        int tw = W / cols, th = H / filas;
        int[][] trozos = trozos();
        for (int i = 0; i < otros.size(); i++) {
            EstadoLlamada.Persona p = otros.get(i);
            int tx = (i % cols) * tw, ty = (i / cols) * th;
            int w = (i % cols == cols - 1) ? W - tx : tw, h = (i / cols == filas - 1) ? H - ty : th;
            for (int[] t : trozos) {
                int x0 = Math.max(tx, t[0]), y0 = Math.max(ty, t[1]), x1 = Math.min(tx + w, t[0] + t[2]), y1 = Math.min(ty + h, t[1] + t[3]);
                if (x1 <= x0 || y1 <= y0) continue;
                movil.recortar(g, x0, y0, x1 - x0, y1 - y0, () -> persona(g, p, tx, ty, w, h));
            }
            // quien habla, con el borde verde; en grupo, su nombre abajo
            if (habla(p.id())) borde(g, tx, ty, w, h, Ui.ACENTO);
            if (n > 1 && !completa) {
                Ui.redondo(g, tx + 3, ty + h - 12, Math.min(w - 6, Ui.anchoMini(Ui.cortarMini(p.nombre(), w - 14)) + 6), 9, 3, 0xA0000000);
                Ui.mini(g, Ui.cortarMini(p.nombre(), w - 14), tx + 6, ty + h - 10, Ui.BLANCO);
            }
        }
        if (otros.isEmpty()) {
            g.fillGradient(0, 0, W, H, 0xFF1D2B38, 0xFF0F1419);
            Ui.centrado(g, I18n.get("movil.nova3.llamadas.solo"), W / 2, H / 2, Ui.TEXTO2);
        }
        // mi imagen pequeña
        int mia = LlamadasCliente.miCamara();
        if (mia == Llamada.CAM_DELANTERA)
            movil.recortar(g, HX, HY, HW, HH, () -> CaraCliente.dibujar(g, LlamadasCliente.yo(), "", null, HX, HY, HW, HH));
        else if (mia == Llamada.CAM_NO) {
            Ui.rect(g, HX, HY, HW, HH, 0xFF1C242C);
            Ui.glifo(g, LlamadasCliente.G_VIDEO, HX + HW / 2 - 4, HY + HH / 2 - 4, Ui.TEXTO2);
        }
        borde(g, HX - 1, HY - 1, HW + 2, HH + 2, 0xC0FFFFFF);
        if (completa) return;
        // arriba, con quién y cuánto lleva; abajo, los botones
        g.fillGradient(0, 0, W, 34, 0xB0000000, 0x00000000);
        Ui.texto(g, Ui.cortar(e.nombre(), HX - 10), 6, 13, Ui.BLANCO);
        Ui.mini(g, Llamadas.duracion(LlamadasCliente.duracion()), 6, 24, 0xFFD0D8DE);
        g.fillGradient(0, H - ABAJO - 34, W, H, 0x00000000, 0xB0000000);
        EstadoLlamada.Persona yo = LlamadasCliente.mio();
        boolean silenciado = yo != null && yo.silenciado();
        int y = H - ABAJO - 14;
        Ui.boton(g, xBoton(0), y, R_PEQUE, silenciado ? Ui.BLANCO : 0xC02C3844, silenciado ? LlamadasCliente.G_MICRO_NO : LlamadasCliente.G_MICRO,
                silenciado ? 0xFF0F1419 : Ui.BLANCO);
        Ui.boton(g, xBoton(1), y, R_PEQUE, mia == Llamada.CAM_NO ? Ui.BLANCO : 0xC02C3844, LlamadasCliente.G_VIDEO,
                mia == Llamada.CAM_NO ? 0xFF0F1419 : Ui.BLANCO);
        Ui.boton(g, xBoton(2), y, R_PEQUE, Ui.ROJO, LlamadasCliente.G_COLGAR, Ui.BLANCO);
        Ui.boton(g, xBoton(3), y, R_PEQUE, 0xC02C3844, LlamadasCliente.G_CAMBIAR, mia == Llamada.CAM_NO ? Ui.TEXTO2 : Ui.BLANCO);
        Ui.boton(g, xBoton(4), y, R_PEQUE, 0xC02C3844, LlamadasCliente.G_AMPLIAR, Ui.BLANCO);
    }

    private static int xBoton(int i) {
        return W / 2 + (i - 2) * 25;
    }

    /** Lo que se ve de una persona en su recuadro: su vídeo, su modelo (cámara de delante) o su inicial. */
    private void persona(GuiGraphics g, EstadoLlamada.Persona p, int x, int y, int w, int h) {
        if (p.camara() != Llamada.CAM_TRASERA) VideoLlamadaCliente.olvidarEspera(p.id());
        switch (p.camara()) {
            case Llamada.CAM_TRASERA -> {
                if (!VideoLlamadaCliente.dibujar(g, p.id(), x, y, w, h)) {
                    g.fillGradient(x, y, x + w, y + h, 0xFF1D2B38, 0xFF0F1419);
                    if (VideoLlamadaCliente.esperandoMs(p.id()) < SIN_IMAGEN_MS)
                        Ui.centrado(g, I18n.get("movil.nova3.llamadas.conectando"), x + w / 2, y + h / 2 - 4, Ui.TEXTO2);
                    else {
                        // no llega imagen (la conexión no da): su inicial, como sin cámara, y que se sepa por qué
                        int r = Math.max(8, Math.min(22, Math.min(w, h) / 5));
                        Gente.avatar(g, p.nombre(), false, x + w / 2, y + h / 2 - 6, r, false);
                        Ui.centrado(g, Ui.cortar(I18n.get("movil.nova3.llamadas.sin_imagen"), w - 8), x + w / 2, y + h / 2 + r, Ui.TEXTO2);
                    }
                }
            }
            case Llamada.CAM_DELANTERA -> CaraCliente.dibujar(g, p.id(), p.nombre(), LlamadasCliente.CARAS.get(p.id()), x, y, w, h);
            default -> {
                g.fillGradient(x, y, x + w, y + h, 0xFF1D2B38, 0xFF0F1419);
                int r = Math.max(8, Math.min(22, Math.min(w, h) / 5));
                Gente.avatar(g, p.nombre(), false, x + w / 2, y + h / 2 - 6, r, false);
                Ui.centrado(g, Ui.cortar(p.nombre(), w - 8), x + w / 2, y + h / 2 + r, Ui.TEXTO);
            }
        }
    }

    private static void borde(GuiGraphics g, int x, int y, int w, int h, int c) {
        Ui.rect(g, x, y, w, 1, c);
        Ui.rect(g, x, y + h - 1, w, 1, c);
        Ui.rect(g, x, y, 1, h, c);
        Ui.rect(g, x + w - 1, y, 1, h, c);
    }

    // ------------------------------------------------------------------ tocar

    @Override
    public boolean clic(double mx, double my, int boton) {
        EstadoLlamada e = e();
        if (e == null) {
            if (LlamadasCliente.esperando() && Ui.enCirculo(mx, my, W / 2, yBotones(), R_GRANDE)) {
                Ui.clic();
                LlamadasCliente.colgar();
                LlamadasCliente.pedidaEn = 0;
                return true;
            }
            return false;
        }
        if (conVideo()) {
            if (completa) {
                completa = false;
                return true;
            }
            int y = H - ABAJO - 14;
            for (int i = 0; i < 5; i++) {
                if (!Ui.enCirculo(mx, my, xBoton(i), y, R_PEQUE)) continue;
                Ui.clic();
                int mia = LlamadasCliente.miCamara();
                switch (i) {
                    case 0 -> LlamadasCliente.micro(!silenciado());
                    case 1 -> LlamadasCliente.camara(mia == Llamada.CAM_NO ? Llamada.CAM_DELANTERA : Llamada.CAM_NO);
                    case 2 -> LlamadasCliente.colgar();
                    case 3 -> {
                        if (mia != Llamada.CAM_NO)
                            LlamadasCliente.camara(mia == Llamada.CAM_TRASERA ? Llamada.CAM_DELANTERA : Llamada.CAM_TRASERA);
                    }
                    default -> completa = true;
                }
                return true;
            }
            return false;
        }
        if (LlamadasCliente.entrante()) {
            if (Ui.enCirculo(mx, my, W / 2 - 32, yBotones(), R_GRANDE)) {
                Ui.clic();
                LlamadasCliente.colgar();
                return true;
            }
            if (Ui.enCirculo(mx, my, W / 2 + 32, yBotones(), R_GRANDE)) {
                Ui.clic();
                LlamadasCliente.coger();
                return true;
            }
            return false;
        }
        if (Ui.enCirculo(mx, my, W / 2 - 36, yBotones(), R_GRANDE)) {
            Ui.clic();
            LlamadasCliente.micro(!silenciado());
            return true;
        }
        if (Ui.enCirculo(mx, my, W / 2, yBotones(), R_GRANDE) && LlamadasCliente.enCurso()) {
            Ui.clic();
            LlamadasCliente.camara(Llamada.CAM_DELANTERA);
            return true;
        }
        if (Ui.enCirculo(mx, my, W / 2 + 36, yBotones(), R_GRANDE)) {
            Ui.clic();
            LlamadasCliente.colgar();
            return true;
        }
        return false;
    }

    private static boolean silenciado() {
        EstadoLlamada.Persona yo = LlamadasCliente.mio();
        return yo != null && yo.silenciado();
    }

    @Override
    public boolean tecla(int codigo, int escaneo, int modificadores) {
        if (LlamadasCliente.TECLA != null && LlamadasCliente.TECLA.matches(codigo, escaneo)) return LlamadasCliente.pulsarTecla();
        return false;
    }

    /** Pone o quita la pantalla completa (para la prueba en el juego). */
    public void completa(boolean si) {
        completa = si;
    }
}
