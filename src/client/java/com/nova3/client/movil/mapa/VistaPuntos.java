package com.nova3.client.movil.mapa;

import com.nova3.client.movil.Vista;
import com.nova3.client.movil.chats.Gente;
import com.nova3.client.movil.ui.Lista;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.mapa.Mapa;
import com.nova3.movil.mapa.Punto;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/** Mis puntos guardados, en una lista. Al tocar uno, el mapa se centra en él. */
public class VistaPuntos extends Vista {

    private static final int FILA = 24;
    private final VistaMapa mapa;
    private final Lista lista = new Lista();
    private List<Punto> puntos = List.of();

    public VistaPuntos(VistaMapa mapa) {
        this.mapa = mapa;
    }

    @Override
    public Component titulo() {
        return Component.translatable("movil.nova3.mapa.mis_puntos");
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my, float parcial) {
        puntos = new ArrayList<>(MapaCliente.PUNTOS.values());
        int alto = H - ABAJO - ARRIBA;
        if (puntos.isEmpty() && MapaCliente.puntosRecibidos) {
            Ui.glifo(g, MapaCliente.G_PIN, W / 2 - 4, ARRIBA + 60, Ui.TEXTO2);
            Gente.parrafo(g, Component.translatable("movil.nova3.mapa.sin_puntos"), W / 2, ARRIBA + 76, W - 24, Ui.TEXTO2);
        }
        lista.colocar(0, ARRIBA, W, alto, puntos.size() * FILA + 2);
        boolean dentro = lista.dentro(mx, my);
        lista.dibujar(g, movil, () -> {
            int y = lista.origenY();
            for (Punto p : puntos) {
                if (y + FILA >= ARRIBA && y <= ARRIBA + alto) {
                    if (dentro && my >= y && my < y + FILA) Ui.rect(g, 0, y, W, FILA, 0xFF171E26);
                    Ui.circulo(g, 15, y + FILA / 2, 6, Ui.BLANCO);
                    Ui.circulo(g, 15, y + FILA / 2, 5, 0xFF000000 | Mapa.COLORES[Math.floorMod(p.color(), Mapa.COLORES.length)]);
                    Ui.texto(g, Ui.cortar(p.nombre(), W - 34), 28, y + 4, Ui.TEXTO);
                    boolean aqui = p.dim().equals(net.minecraft.client.Minecraft.getInstance().level == null ? ""
                            : net.minecraft.client.Minecraft.getInstance().level.dimension().location().toString());
                    String detalle = aqui ? "X " + p.x() + " Y " + p.y() + " Z " + p.z() : MapaCliente.nombreDimension(p.dim());
                    Ui.mini(g, Ui.cortarMini(detalle, W - 34), 28, y + 15, Ui.TEXTO2);
                    Ui.rect(g, 28, y + FILA - 1, W - 28, 1, Ui.LINEA);
                }
                y += FILA;
            }
        });
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        if (!lista.dentro(mx, my)) return false;
        int i = (int) Math.floor((my - lista.origenY()) / FILA);
        if (i < 0 || i >= puntos.size()) return false;
        Ui.clic();
        mapa.enfocar(puntos.get(i));
        movil.atras();
        return true;
    }

    @Override
    public boolean rueda(double mx, double my, double cuanto) {
        return lista.rueda(mx, my, cuanto);
    }

    @Override
    public boolean arrastre(double mx, double my, int boton, double dx, double dy) {
        return lista.arrastre(mx, my, dy);
    }
}
