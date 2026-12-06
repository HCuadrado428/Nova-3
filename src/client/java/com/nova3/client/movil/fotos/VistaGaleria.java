package com.nova3.client.movil.fotos;

import com.nova3.client.movil.MovilCliente;
import com.nova3.client.movil.Vista;
import com.nova3.client.movil.chats.Gente;
import com.nova3.client.movil.ui.Lista;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.fotos.FotoInfo;
import com.nova3.movil.fotos.Fotos;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * La app Fotos: mis fotos y vídeos (con su icono y su duración) en cuadrícula, de la más nueva a la más vieja. Las páginas se piden al bajar y las
 * miniaturas, según se van viendo. Tocar una la abre en grande. El botón de arriba abre la cámara.
 */
public class VistaGaleria extends Vista {

    private static final int COLUMNAS = 3, HUECO = 2, CELDA = (W - HUECO * (COLUMNAS + 1)) / COLUMNAS, ROTULO = 12;
    private static final int LISTA_Y = ARRIBA + ROTULO;

    private final Lista lista = new Lista();
    private List<FotoInfo> orden = List.of();

    @Override
    public Component titulo() {
        return Component.translatable("movil.nova3.app.fotos");
    }

    @Override
    public int glifoCabecera() {
        return MovilCliente.APPS_ACTIVAS.contains(Fotos.CAMARA.id()) ? G_CAMARA : -1;
    }

    @Override
    public void clicCabecera() {
        movil.abrir(new VistaCamara());
    }

    @Override
    public void alAbrir() {
        FotosCliente.pedirGaleria();
    }

    @Override
    public void tic() {
        if (FotosCliente.hayMas && lista.alFinal() && !lista.alPrincipio()) FotosCliente.pedirMas();
    }

    private static int filas(int n) {
        return (n + COLUMNAS - 1) / COLUMNAS;
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my, float parcial) {
        boolean conVideos = FotosCliente.videos > 0;
        String cuenta = conVideos ? I18n.get("movil.nova3.fotos.cuenta_videos", FotosCliente.cuantas, FotosCliente.tope, FotosCliente.videos, FotosCliente.topeVideos)
                : I18n.get("movil.nova3.fotos.cuenta", FotosCliente.cuantas, FotosCliente.tope);
        boolean lleno = FotosCliente.cuantas >= FotosCliente.tope || (conVideos && FotosCliente.videos >= FotosCliente.topeVideos);
        Ui.mini(g, Ui.cortarMini(cuenta, W - 12), 6, ARRIBA + 4, lleno ? Ui.ROJO : Ui.TEXTO2);
        orden = new ArrayList<>(FotosCliente.GALERIA.values());
        int alto = H - ABAJO - LISTA_Y;
        if (orden.isEmpty()) {
            if (FotosCliente.galeriaRecibida) {
                Ui.glifo(g, G_CAMARA, W / 2 - 4, LISTA_Y + 40, Ui.TEXTO2);
                Gente.parrafo(g, Component.translatable("movil.nova3.fotos.vacia"), W / 2, LISTA_Y + 56, W - 24, Ui.TEXTO2);
            }
            return;
        }
        int total = filas(orden.size()) * (CELDA + HUECO) + (FotosCliente.hayMas ? 12 : 0);
        lista.colocar(0, LISTA_Y, W, alto, total);
        boolean dentro = lista.dentro(mx, my);
        lista.dibujar(g, movil, () -> {
            for (int i = 0; i < orden.size(); i++) {
                int x = HUECO + (i % COLUMNAS) * (CELDA + HUECO), y = lista.origenY() + (i / COLUMNAS) * (CELDA + HUECO);
                if (y + CELDA < LISTA_Y || y > LISTA_Y + alto) continue;
                FotoInfo f = orden.get(i);
                FotosCliente.Imagen im = FotosCliente.imagen(f.id(), FotosCliente.Forma.CUADRADO);
                if (im != null) im.llenar(g, x, y, CELDA, CELDA);
                else {
                    Ui.rect(g, x, y, CELDA, CELDA, Ui.TARJETA);
                    Ui.glifo(g, FotosCliente.noHay(f.id()) ? Ui.G_PAPELERA : G_FOTO, x + CELDA / 2 - 4, y + CELDA / 2 - 4, Ui.LINEA);
                }
                if (f.video()) VideosCliente.insignia(g, x, y, CELDA, CELDA, f.duracion());
                if (dentro && Ui.dentro(mx, my, x, y, CELDA, CELDA)) Ui.rect(g, x, y, CELDA, CELDA, 0x30FFFFFF);
            }
            if (FotosCliente.hayMas) Ui.miniCentrado(g, "...", W / 2, lista.origenY() + filas(orden.size()) * (CELDA + HUECO) + 3, Ui.TEXTO2);
        });
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        if (!lista.dentro(mx, my)) return false;
        int col = (int) Math.floor((mx - HUECO) / (CELDA + HUECO)), fila = (int) Math.floor((my - lista.origenY()) / (CELDA + HUECO));
        if (col < 0 || col >= COLUMNAS || fila < 0) return false;
        int i = fila * COLUMNAS + col;
        if (i >= orden.size()) return false;
        Ui.clic();
        FotoInfo f = orden.get(i);
        movil.abrir(new VistaFoto(f.id(), f.ancho(), f.alto(), f.cuando(), true, "", f.duracion()));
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

    /** Glifos de la hoja: la cámara y la foto. */
    static final int G_CAMARA = 6, G_FOTO = 17;
}
