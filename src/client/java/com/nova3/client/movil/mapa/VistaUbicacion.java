package com.nova3.client.movil.mapa;

import com.nova3.client.movil.Vista;
import com.nova3.client.movil.chats.Gente;
import com.nova3.client.movil.ui.Lista;
import com.nova3.client.movil.ui.Ui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * La ubicación compartida: quién me la comparte (al tocarlo, el mapa se centra en él), con quién la comparto yo y
 * cuánto le queda (con un botón para pararla), y abajo el botón para compartirla con alguien más.
 */
public class VistaUbicacion extends Vista {

    private static final int FILA = 24, TITULO = 16;
    private final VistaMapa mapa;
    private final Lista lista = new Lista();
    private List<MapaCliente.Recibida> recibidas = List.of();
    private List<MapaCliente.Mia> mias = List.of();
    /** Dónde empieza cada sección dentro de la lista (desde su origen). */
    private int ySegunda;

    public VistaUbicacion(VistaMapa mapa) {
        this.mapa = mapa;
    }

    @Override
    public Component titulo() {
        return Component.translatable("movil.nova3.mapa.ubicacion");
    }

    @Override
    public void alAbrir() {
        MapaCliente.pedir();
    }

    private static int yBoton() {
        return H - ABAJO - 26;
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my, float parcial) {
        recibidas = new ArrayList<>(MapaCliente.RECIBIDAS.values());
        mias = new ArrayList<>(MapaCliente.mias);
        int alto = yBoton() - 6 - ARRIBA;
        int filas1 = Math.max(1, recibidas.size()), filas2 = Math.max(1, mias.size());
        ySegunda = TITULO + filas1 * FILA;
        lista.colocar(0, ARRIBA, W, alto, ySegunda + TITULO + filas2 * FILA + 4);
        boolean dentro = lista.dentro(mx, my);
        lista.dibujar(g, movil, () -> {
            int y = lista.origenY();
            Ui.mini(g, I18n.get("movil.nova3.mapa.te_comparten"), 8, y + 6, Ui.TEXTO2);
            y += TITULO;
            if (recibidas.isEmpty()) Ui.texto(g, Ui.cortar(I18n.get("movil.nova3.mapa.nadie"), W - 16), 8, y + 8, Ui.TEXTO2);
            for (MapaCliente.Recibida r : recibidas) {
                boolean encima = dentro && my >= y && my < y + FILA;
                Gente.fila(g, r.nombre(), false, VistaMapa.estado(r), r.directo() ? Ui.ACENTO : Ui.TEXTO2, y, W - 34, encima);
                y += FILA;
            }
            if (recibidas.isEmpty()) y += FILA;
            Ui.mini(g, I18n.get("movil.nova3.mapa.compartes_con"), 8, y + 6, Ui.TEXTO2);
            y += TITULO;
            if (mias.isEmpty()) Ui.texto(g, Ui.cortar(I18n.get("movil.nova3.mapa.con_nadie"), W - 16), 8, y + 8, Ui.TEXTO2);
            for (MapaCliente.Mia m : mias) {
                String queda = I18n.get("movil.nova3.mapa.quedan", MapaCliente.minutosHasta(m.hasta()));
                Gente.fila(g, m.nombre(), false, queda, Ui.AZUL, y, W - 70, false);
                boolean encima = dentro && Ui.dentro(mx, my, W - 40, y + 5, 34, 14);
                Ui.redondo(g, W - 40, y + 5, 34, 14, 6, encima ? 0xFF5A2A2A : 0xFF3A2328);
                Ui.centrado(g, Ui.cortar(I18n.get("movil.nova3.mapa.parar"), 30), W - 23, y + 8, Ui.ROJO);
                y += FILA;
            }
        });

        if (MapaCliente.sePuedeCompartir) {
            boolean encima = Ui.dentro(mx, my, 10, yBoton(), W - 20, 18);
            Ui.redondo(g, 10, yBoton(), W - 20, 18, 7, encima ? 0xFF46DD8E : Ui.ACENTO);
            Ui.centrado(g, Ui.cortar(I18n.get("movil.nova3.mapa.compartir"), W - 28), W / 2, yBoton() + 5, Ui.BLANCO);
        } else
            Gente.parrafo(g, Component.translatable("movil.nova3.mapa.compartir_apagado"), W / 2, yBoton() - 2, W - 20, Ui.TEXTO2);
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        if (MapaCliente.sePuedeCompartir && Ui.dentro(mx, my, 10, yBoton(), W - 20, 18)) {
            Ui.clic();
            movil.abrir(new VistaCompartir(null, null));
            return true;
        }
        if (!lista.dentro(mx, my)) return false;
        double y = my - lista.origenY();
        int i = (int) Math.floor((y - TITULO) / FILA);
        if (y >= TITULO && y < ySegunda && i >= 0 && i < recibidas.size()) {
            Ui.clic();
            mapa.enfocar(recibidas.get(i));
            movil.atras();
            return true;
        }
        int j = (int) Math.floor((y - ySegunda - TITULO) / FILA);
        if (y >= ySegunda + TITULO && j >= 0 && j < mias.size()) {
            double fy = lista.origenY() + ySegunda + TITULO + j * FILA;
            if (Ui.dentro(mx, my, W - 40, fy + 5, 34, 14)) {
                Ui.clic();
                MapaCliente.parar(mias.get(j).a());
            } else {
                Ui.clic();
                movil.abrir(new VistaCompartir(mias.get(j).a(), mias.get(j).nombre()));
            }
            return true;
        }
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
