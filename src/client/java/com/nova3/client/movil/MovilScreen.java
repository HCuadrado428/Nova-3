package com.nova3.client.movil;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.nova3.Nova3;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.apps.Reloj;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * La pantalla del móvil: el aparato (carcasa del color del objeto y marco), la barra de estado, la cabecera de la app
 * y la barra para volver al inicio. Dentro va una pila de {@link Vista}: la de abajo es siempre el inicio y encima se
 * van abriendo las de las apps.
 *
 * <p>Se dibuja a escala entera de píxel de pantalla (la de la interfaz, o menos si no cabe) para que el pixel art
 * salga nítido en cualquier resolución.
 */
public class MovilScreen extends Screen {

    /** Tamaño del aparato y, dentro de él, dónde está y cuánto mide la pantalla. */
    public static final int W = 148, H = 256, SX = 8, SY = 14, SW = 132, SH = 228;

    private static final ResourceLocation CARCASA = Nova3.id("textures/gui/movil/carcasa.png"),
            MARCO = Nova3.id("textures/gui/movil/marco.png");

    private final int color;
    private final Deque<Vista> pila = new ArrayDeque<>();

    /** Píxeles de pantalla por píxel del móvil, y la esquina del aparato en píxeles de pantalla. */
    private int pix = 1, xPix, yPix;
    /** Lo mismo en unidades de la interfaz del juego. */
    private float esc = 1, tx, ty;
    /** Si el ratón está ahora como mira (sin puntero: mueve la cabeza), y dónde estaba en el último movimiento. */
    private boolean miraPuesta;
    private double ultimoX = Double.NaN, ultimoY = Double.NaN;

    public MovilScreen(int color) {
        super(Component.translatable("item.nova3.movil"));
        this.color = color;
        // sin móvil por castigo, solo el aviso: las apps no le funcionarían (el servidor no le atiende nada)
        poner(MovilCliente.castigado() ? new VistaCastigo() : new VistaInicio());
    }

    private void poner(Vista v) {
        v.movil = this;
        pila.push(v);
        v.alAbrir();
    }

    /** Abre una vista encima de la que hay. */
    public void abrir(Vista v) {
        poner(v);
    }

    /** Cambia la vista que se ve por otra: al volver atrás desde la nueva se llega a la de antes de esta. */
    public void reemplazar(Vista v) {
        if (pila.size() > 1) pila.pop().alCerrar();
        poner(v);
    }

    /** Vuelve a la vista anterior. En el inicio no hace nada. */
    public void atras() {
        if (pila.size() > 1) pila.pop().alCerrar();
    }

    /** Vuelve a la pantalla de inicio. */
    public void inicio() {
        while (pila.size() > 1) pila.pop().alCerrar();
    }

    /** La vista que se está viendo. */
    public Vista vista() {
        return pila.peek();
    }

    @Override
    protected void init() {
        Window v = minecraft.getWindow();
        double interfaz = v.getGuiScale();
        pix = (int) Math.max(1, Math.min(Math.floor(interfaz), Math.min((v.getHeight() - 8) / H, v.getWidth() / W)));
        xPix = (v.getWidth() - W * pix) / 2;
        yPix = (v.getHeight() - H * pix) / 2;
        esc = (float) (pix / interfaz);
        tx = (float) (xPix / interfaz);
        ty = (float) (yPix / interfaz);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        ponerMira(false);
        while (!pila.isEmpty()) pila.pop().alCerrar();
    }

    /** Pone o quita el ratón como mira: sin puntero (los movimientos no tienen tope) o con el puntero en el centro. */
    private void ponerMira(boolean si) {
        if (si == miraPuesta || minecraft == null) return;
        miraPuesta = si;
        Window w = minecraft.getWindow();
        GLFW.glfwSetCursorPos(w.getWindow(), w.getScreenWidth() / 2.0, w.getScreenHeight() / 2.0);
        GLFW.glfwSetInputMode(w.getWindow(), GLFW.GLFW_CURSOR, si ? GLFW.GLFW_CURSOR_DISABLED : GLFW.GLFW_CURSOR_NORMAL);
        ultimoX = Double.NaN;
    }

    /** Si el HUD del juego no se debe dibujar: con el móvil abierto en una vista con hueco (la cámara). */
    public static boolean sinHud() {
        return Minecraft.getInstance().screen instanceof MovilScreen m && m.vista() != null && m.vista().hueco() != null;
    }

    /**
     * Dónde está un rectángulo de la pantalla del móvil en la ventana, en píxeles de verdad (los del framebuffer,
     * contando desde arriba a la izquierda): {@code {x0, y0, x1, y1}}.
     */
    public int[] enVentana(int x, int y, int w, int h) {
        return new int[]{xPix + (SX + x) * pix, yPix + (SY + y) * pix, xPix + (SX + x + w) * pix, yPix + (SY + y + h) * pix};
    }

    @Override
    public void mouseMoved(double ratonX, double ratonY) {
        if (!miraPuesta) return;
        Vista v = pila.peek();
        if (v != null && !Double.isNaN(ultimoX)) {
            // de unidades de la interfaz a píxeles del puntero (no del framebuffer: en pantallas con escala, como las
            // Retina, son distintos), que es lo que usa el juego para girar
            Window w = minecraft.getWindow();
            double escala = w.getScreenWidth() / (double) Math.max(1, w.getGuiScaledWidth());
            v.mirar((ratonX - ultimoX) * escala, (ratonY - ultimoY) * escala);
        }
        ultimoX = ratonX;
        ultimoY = ratonY;
    }

    @Override
    public void tick() {
        if (!pila.isEmpty()) pila.peek().tic();
    }

    /** Coordenada del ratón dentro de la pantalla del móvil. */
    private double mx(double ratonX) {
        return (ratonX - tx) / esc - SX;
    }

    private double my(double ratonY) {
        return (ratonY - ty) / esc - SY;
    }

    @Override
    public void render(GuiGraphics g, int ratonX, int ratonY, float parcial) {
        Vista v = pila.peek();
        ponerMira(v != null && v.mira());
        if (v == null) return;
        if (v.fotogramaPropio(g)) return;
        int[] hueco = v.hueco();
        // con hueco se ve el mundo tal cual: sin oscurecer
        if (hueco == null) renderBackground(g);
        int mx = (int) Math.floor(mx(ratonX)), my = (int) Math.floor(my(ratonY));

        g.pose().pushPose();
        g.pose().translate(tx, ty, 0);
        g.pose().scale(esc, esc, 1);

        // el aparato, del color del objeto
        RenderSystem.enableBlend();
        g.setColor(((color >> 16) & 0xFF) / 255F, ((color >> 8) & 0xFF) / 255F, (color & 0xFF) / 255F, 1F);
        if (hueco == null) g.blit(CARCASA, 0, 0, 0, 0, W, H, 256, 256);
        else carcasaConHueco(g, SX + hueco[0], SY + hueco[1], hueco[2], hueco[3]);
        g.setColor(1, 1, 1, 1);

        // la pantalla: nada se sale de su hueco
        g.flush();
        RenderSystem.enableScissor(xPix + SX * pix, minecraft.getWindow().getHeight() - (yPix + (SY + SH) * pix), SW * pix, SH * pix);
        g.pose().pushPose();
        g.pose().translate(SX, SY, 0);
        Component titulo = v.titulo();
        if (titulo != null) Ui.rect(g, 0, 0, SW, SH, Ui.FONDO);
        v.dibujar(g, mx, my, parcial);
        if (titulo != null) {
            Ui.rect(g, 0, 0, SW, Vista.ARRIBA, Ui.CABECERA);
            Ui.rect(g, 0, Vista.ARRIBA - 1, SW, 1, Ui.LINEA);
            Ui.glifo(g, Ui.G_ATRAS, 5, Vista.ESTADO + 4, Ui.TEXTO);
            int boton = v.glifoCabecera(), boton2 = boton >= 0 ? v.glifoCabecera2() : -1;
            Ui.texto(g, Ui.cortar(titulo.getString(), SW - (boton2 >= 0 ? 56 : boton >= 0 ? 42 : 26)), 19, Vista.ESTADO + 5, Ui.TEXTO);
            if (boton >= 0) Ui.glifo(g, boton, SW - 16, Vista.ESTADO + 5, Ui.TEXTO);
            if (boton2 >= 0) Ui.glifo(g, boton2, SW - 30, Vista.ESTADO + 5, Ui.TEXTO);
        }
        barraDeEstado(g);
        // la barra para volver al inicio
        if (pila.size() > 1) Ui.redondo(g, SW / 2 - 18, SH - 6, 36, 3, 1, 0xD0FFFFFF);
        g.pose().popPose();
        g.flush();
        RenderSystem.disableScissor();

        // el marco, por encima: redondea las esquinas de la pantalla
        RenderSystem.enableBlend();
        g.blit(MARCO, 0, 0, 0, 0, W, H, 256, 256);
        g.pose().popPose();
    }

    /** La carcasa entera menos ese rectángulo (en coordenadas del aparato), que se queda sin pintar. */
    private static void carcasaConHueco(GuiGraphics g, int hx, int hy, int hw, int hh) {
        g.blit(CARCASA, 0, 0, 0, 0, W, hy, 256, 256);
        g.blit(CARCASA, 0, hy + hh, 0, hy + hh, W, H - hy - hh, 256, 256);
        g.blit(CARCASA, 0, hy, 0, hy, hx, hh, 256, 256);
        g.blit(CARCASA, hx + hw, hy, hx + hw, hy, W - hx - hw, hh, 256, 256);
    }

    /** Arriba: la hora del juego a la izquierda y la batería (siempre llena: el móvil no se gasta) a la derecha. */
    private void barraDeEstado(GuiGraphics g) {
        ClientLevel l = Minecraft.getInstance().level;
        if (l != null) Ui.mini(g, Reloj.hora(Reloj.minutoDelDia(l.getDayTime())), 6, 3, Ui.BLANCO);
        int x = SW - 17, y = 3;
        Ui.rect(g, x, y, 10, 5, Ui.BLANCO);
        Ui.rect(g, x + 10, y + 1, 1, 3, Ui.BLANCO);
        Ui.rect(g, x + 1, y + 1, 8, 3, Ui.ACENTO);
    }

    @Override
    public boolean mouseClicked(double ratonX, double ratonY, int boton) {
        Vista v = pila.peek();
        if (v == null) return false;
        // con la mira puesta no hay puntero: el clic derecho es «atrás» y los demás, de la vista
        if (miraPuesta) {
            if (boton == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
                atras();
                return true;
            }
            return v.clicMira(boton);
        }
        double mx = mx(ratonX), my = my(ratonY);
        if (!Ui.dentro(mx, my, 0, 0, SW, SH)) return false;
        // clic derecho: atrás, como en un móvil de verdad con gestos
        if (boton == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            atras();
            return true;
        }
        if (pila.size() > 1 && my >= SH - Vista.ABAJO) {
            Ui.clic();
            inicio();
            return true;
        }
        if (v.titulo() != null && my < Vista.ARRIBA) {
            if (mx < 20 && my >= Vista.ESTADO) {
                Ui.clic();
                atras();
            } else if (mx >= SW - 22 && my >= Vista.ESTADO && v.glifoCabecera() >= 0) {
                Ui.clic();
                v.clicCabecera();
            } else if (mx >= SW - 36 && my >= Vista.ESTADO && v.glifoCabecera() >= 0 && v.glifoCabecera2() >= 0) {
                Ui.clic();
                v.clicCabecera2();
            }
            return true;
        }
        return v.clic(mx, my, boton);
    }

    @Override
    public boolean mouseScrolled(double ratonX, double ratonY, double cuanto) {
        Vista v = pila.peek();
        return v != null && v.rueda(mx(ratonX), my(ratonY), cuanto);
    }

    @Override
    public boolean keyPressed(int codigo, int escaneo, int modificadores) {
        Vista v = pila.peek();
        if (v != null && v.tecla(codigo, escaneo, modificadores)) return true;
        if (codigo == GLFW.GLFW_KEY_ESCAPE && pila.size() > 1) {
            atras();
            return true;
        }
        // la tecla del móvil también lo guarda (salvo que se esté escribiendo)
        if ((v == null || !v.escribiendo()) && MovilCliente.TECLA != null && MovilCliente.TECLA.matches(codigo, escaneo)) {
            onClose();
            return true;
        }
        return super.keyPressed(codigo, escaneo, modificadores);
    }

    @Override
    public boolean charTyped(char letra, int modificadores) {
        Vista v = pila.peek();
        return v != null && v.letra(letra, modificadores);
    }

    @Override
    public boolean mouseDragged(double ratonX, double ratonY, int boton, double dx, double dy) {
        Vista v = pila.peek();
        return v != null && v.arrastre(mx(ratonX), my(ratonY), boton, dx / esc, dy / esc);
    }

    @Override
    public boolean mouseReleased(double ratonX, double ratonY, int boton) {
        Vista v = pila.peek();
        return v != null && v.soltar(mx(ratonX), my(ratonY), boton);
    }

    /**
     * Dibuja algo recortado a una zona de la pantalla del móvil (para listas que se desplazan): lo que se salga de
     * ese rectángulo no se ve. Las coordenadas son las de la vista.
     */
    public void recortar(GuiGraphics g, int x, int y, int w, int h, Runnable dibujo) {
        int x1 = Math.max(0, x), y1 = Math.max(0, y), x2 = Math.min(SW, x + w), y2 = Math.min(SH, y + h);
        if (x2 <= x1 || y2 <= y1) return;
        int alto = minecraft.getWindow().getHeight();
        g.flush();
        RenderSystem.enableScissor(xPix + (SX + x1) * pix, alto - (yPix + (SY + y2) * pix), (x2 - x1) * pix, (y2 - y1) * pix);
        dibujo.run();
        g.flush();
        // de vuelta al recorte de la pantalla entera
        RenderSystem.enableScissor(xPix + SX * pix, alto - (yPix + (SY + SH) * pix), SW * pix, SH * pix);
    }
}
