package com.nova3.client.movil.ayuda;

import com.nova3.client.movil.Vista;
import com.nova3.client.movil.chats.Gente;
import com.nova3.client.movil.fotos.FotosCliente;
import com.nova3.client.movil.fotos.VideosCliente;
import com.nova3.client.movil.ui.Lista;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.fotos.FotoInfo;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Elegir una foto o un vídeo de mi galería para adjuntarlo a un reporte (solo los míos: la galería es la mía). Los
 * vídeos llevan su ▶ y lo que duran, como en la galería.
 */
public class VistaElegirFoto extends Vista {

    private static final int COLUMNAS = 3, HUECO = 2, CELDA = (W - HUECO * (COLUMNAS + 1)) / COLUMNAS;
    private static final int G_FOTO = 17;

    private final Consumer<String> elegir;
    private final Lista lista = new Lista();
    private List<FotoInfo> orden = List.of();

    public VistaElegirFoto(Consumer<String> elegir) {
        this.elegir = elegir;
    }

    @Override
    public Component titulo() {
        return Component.translatable("movil.nova3.ayuda.elegir_foto");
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
        orden = new ArrayList<>(FotosCliente.GALERIA.values());
        int alto = H - ABAJO - ARRIBA;
        if (orden.isEmpty()) {
            if (FotosCliente.galeriaRecibida) {
                Ui.glifo(g, G_FOTO, W / 2 - 4, ARRIBA + 40, Ui.TEXTO2);
                Gente.parrafo(g, Component.translatable("movil.nova3.fotos.vacia"), W / 2, ARRIBA + 56, W - 24, Ui.TEXTO2);
            }
            return;
        }
        lista.colocar(0, ARRIBA + HUECO, W, alto - HUECO, filas(orden.size()) * (CELDA + HUECO));
        boolean dentro = lista.dentro(mx, my);
        lista.dibujar(g, movil, () -> {
            for (int i = 0; i < orden.size(); i++) {
                int x = HUECO + (i % COLUMNAS) * (CELDA + HUECO), y = lista.origenY() + (i / COLUMNAS) * (CELDA + HUECO);
                if (y + CELDA < ARRIBA || y > ARRIBA + alto) continue;
                FotoInfo f = orden.get(i);
                FotosCliente.Imagen im = FotosCliente.imagen(f.id(), FotosCliente.Forma.CUADRADO);
                if (im != null) im.llenar(g, x, y, CELDA, CELDA);
                else Ui.rect(g, x, y, CELDA, CELDA, Ui.TARJETA);
                if (f.video()) VideosCliente.insignia(g, x, y, CELDA, CELDA, f.duracion());

                if (dentro && Ui.dentro(mx, my, x, y, CELDA, CELDA)) Ui.rect(g, x, y, CELDA, CELDA, 0x30FFFFFF);
            }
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
        elegir.accept(orden.get(i).id());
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
