package com.nova3.client.movil.mapa;

import com.nova3.client.movil.Vista;
import com.nova3.client.movil.ui.CampoTexto;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.mapa.Mapa;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** Guardar un punto: su nombre, su color y dónde está (el sitio donde estás o el que se ha tocado en el mapa). */
public class VistaPunto extends Vista {

    private final int x, y, z;
    private final String dim;
    private final CampoTexto nombre = new CampoTexto(Mapa.MAX_NOMBRE, I18n.get("movil.nova3.mapa.nombre"));
    private int color;
    private boolean enviado;

    public VistaPunto(int x, int y, int z, String dim) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.dim = dim;
        nombre.foco = true;
    }

    @Override
    public Component titulo() {
        return Component.translatable("movil.nova3.mapa.nuevo_punto");
    }

    @Override
    public void tic() {
        nombre.tic();
    }

    private boolean lleno() {
        return MapaCliente.puntosRecibidos && MapaCliente.PUNTOS.size() >= MapaCliente.maxPuntos;
    }

    private boolean sePuede() {
        return !nombre.texto().isBlank() && !lleno() && !enviado;
    }

    private static int xColor(int i) {
        return 12 + (i % 4) * 30 + 6;
    }

    private static int yColor(int i) {
        return ARRIBA + 64 + (i / 4) * 24;
    }

    private static int yBoton() {
        return H - ABAJO - 26;
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my, float parcial) {
        Ui.mini(g, I18n.get("movil.nova3.mapa.nombre"), 8, ARRIBA + 8, Ui.TEXTO2);
        nombre.dibujar(g, 6, ARRIBA + 16, W - 12, 16);
        Ui.mini(g, I18n.get("movil.nova3.mapa.color"), 8, ARRIBA + 44, Ui.TEXTO2);
        for (int i = 0; i < Mapa.COLORES.length; i++) {
            int cx = xColor(i) + 3, cy = yColor(i);
            if (i == color) Ui.circulo(g, cx, cy, 10, Ui.BLANCO);
            Ui.circulo(g, cx, cy, 8, 0xFF000000 | Mapa.COLORES[i]);
        }
        int yy = ARRIBA + 116;
        Ui.mini(g, I18n.get("movil.nova3.mapa.donde"), 8, yy, Ui.TEXTO2);
        Ui.texto(g, "X " + x + "  Y " + y + "  Z " + z, 8, yy + 9, Ui.TEXTO);
        Ui.mini(g, MapaCliente.nombreDimension(dim), 8, yy + 21, Ui.TEXTO2);
        if (lleno())
            Ui.centrado(g, Ui.cortar(I18n.get("movil.nova3.mapa.lleno", MapaCliente.maxPuntos), W - 12), W / 2, yBoton() - 14, Ui.ROJO);
        boolean encima = Ui.dentro(mx, my, 10, yBoton(), W - 20, 18);
        Ui.redondo(g, 10, yBoton(), W - 20, 18, 7, !sePuede() ? Ui.LINEA : encima ? 0xFF46DD8E : Ui.ACENTO);
        Ui.centrado(g, I18n.get("movil.nova3.mapa.guardar"), W / 2, yBoton() + 5, sePuede() ? Ui.BLANCO : Ui.TEXTO2);
    }

    /** Lo manda al servidor y vuelve al mapa. */
    public void guardar() {
        if (!sePuede()) return;
        enviado = true;
        MapaCliente.guardar(nombre.texto().trim(), color, x, y, z, dim);
        movil.atras();
    }

    /** Para las pruebas y el teclado: elige uno de los colores. */
    public void color(int i) {
        if (i >= 0 && i < Mapa.COLORES.length) color = i;
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        if (Ui.dentro(mx, my, 6, ARRIBA + 14, W - 12, 20)) {
            nombre.foco = true;
            return true;
        }
        for (int i = 0; i < Mapa.COLORES.length; i++) {
            if (!Ui.enCirculo(mx, my, xColor(i) + 3, yColor(i), 9)) continue;
            Ui.clic();
            color = i;
            return true;
        }
        if (Ui.dentro(mx, my, 10, yBoton(), W - 20, 18)) {
            Ui.clic();
            guardar();
            return true;
        }
        nombre.foco = false;
        return false;
    }

    @Override
    public boolean tecla(int codigo, int escaneo, int modificadores) {
        if (!nombre.foco) return false;
        if (codigo == GLFW.GLFW_KEY_ENTER || codigo == GLFW.GLFW_KEY_KP_ENTER) {
            guardar();
            return true;
        }
        return nombre.tecla(codigo);
    }

    @Override
    public boolean letra(char letra, int modificadores) {
        return nombre.letra(letra);
    }

    @Override
    public boolean escribiendo() {
        return nombre.foco;
    }
}
