package com.nova3.client.movil.minegram;

import com.nova3.client.banco.BancoUi;
import com.nova3.client.movil.MovilCliente;
import com.nova3.client.movil.Vista;
import com.nova3.client.movil.chats.Gente;
import com.nova3.client.movil.fotos.FotosCliente;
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
 * Publicar: primero se elige una de mis fotos (la cuadrícula de la galería) y luego se escribe el pie y se publica.
 * Al publicarse, de vuelta al inicio con la publicación arriba del todo.
 */
public class VistaPublicar extends Vista {

    private static final int COLUMNAS = 3, HUECO = 2, CELDA = (W - HUECO * (COLUMNAS + 1)) / COLUMNAS, ROTULO = 12,
            LISTA_Y = ARRIBA + ROTULO, FOTO_H = 92, CAJA_Y = ARRIBA + FOTO_H + 8, CAJA_H = 50, BOTON_Y = CAJA_Y + CAJA_H + 7, BOTON_H = 18;

    private final Lista lista = new Lista();
    private List<FotoInfo> orden = List.of();
    /** La foto elegida, o null mientras se elige. */
    private FotoInfo elegida;
    private CajaTexto caja;
    private int esperando = -1;
    private String error = "";

    @Override
    public Component titulo() {
        return Component.translatable(elegida == null ? "movil.nova3.minegram.elegir" : "movil.nova3.minegram.nueva");
    }

    @Override
    public void alAbrir() {
        if (galeria()) FotosCliente.pedirGaleria();
    }

    private static boolean galeria() {
        return MovilCliente.APPS_ACTIVAS.contains(Fotos.APP.id());
    }

    @Override
    public void tic() {
        if (caja != null) caja.tic();
        if (elegida == null && FotosCliente.hayMas && lista.alFinal() && !lista.alPrincipio()) FotosCliente.pedirMas();
        if (esperando >= 0 && MinegramCliente.publicadas != esperando) {
            esperando = -1;
            if (MinegramCliente.publicadaMotivo.isEmpty()) {
                if (movil.vista() == this) movil.atras();
                if (movil.vista() instanceof VistaMinegram v) v.recienPublicada();
            } else error = I18n.get("movil.nova3.minegram.error." + MinegramCliente.publicadaMotivo);
        }
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my, float parcial) {
        if (elegida == null) elegir(g, mx, my);
        else escribir(g, mx, my);
    }

    private void elegir(GuiGraphics g, int mx, int my) {
        if (!galeria()) {
            Gente.parrafo(g, Component.translatable("movil.nova3.minegram.sin_galeria"), W / 2, ARRIBA + 60, W - 24, Ui.TEXTO2);
            return;
        }
        Ui.mini(g, I18n.get("movil.nova3.minegram.elige"), 6, ARRIBA + 4, Ui.TEXTO2);
        orden = new ArrayList<>(FotosCliente.GALERIA.values());
        int alto = H - ABAJO - LISTA_Y;
        if (orden.isEmpty()) {
            if (FotosCliente.galeriaRecibida) {
                Ui.glifo(g, MinegramUi.G_CAMARA, W / 2 - 4, LISTA_Y + 40, Ui.TEXTO2);
                Gente.parrafo(g, Component.translatable("movil.nova3.fotos.vacia"), W / 2, LISTA_Y + 56, W - 24, Ui.TEXTO2);
            }
            return;
        }
        int filas = (orden.size() + COLUMNAS - 1) / COLUMNAS;
        lista.colocar(0, LISTA_Y, W, alto, filas * (CELDA + HUECO) + (FotosCliente.hayMas ? 12 : 0));
        boolean dentro = lista.dentro(mx, my);
        lista.dibujar(g, movil, () -> {
            for (int i = 0; i < orden.size(); i++) {
                int x = HUECO + (i % COLUMNAS) * (CELDA + HUECO), y = lista.origenY() + (i / COLUMNAS) * (CELDA + HUECO);
                if (y + CELDA < LISTA_Y || y > LISTA_Y + alto) continue;
                FotosCliente.Imagen im = FotosCliente.imagen(orden.get(i).id(), FotosCliente.Forma.CUADRADO);
                if (im != null) im.llenar(g, x, y, CELDA, CELDA);
                else Ui.rect(g, x, y, CELDA, CELDA, Ui.TARJETA);
                if (orden.get(i).video()) com.nova3.client.movil.fotos.VideosCliente.insignia(g, x, y, CELDA, CELDA, orden.get(i).duracion());
                if (dentro && Ui.dentro(mx, my, x, y, CELDA, CELDA)) Ui.rect(g, x, y, CELDA, CELDA, 0x30FFFFFF);
            }
        });
    }

    private void escribir(GuiGraphics g, int mx, int my) {
        Ui.rect(g, 0, ARRIBA, W, FOTO_H, 0xFF000000);
        FotosCliente.Imagen im = FotosCliente.imagen(elegida.id(), FotosCliente.Forma.PUBLICACION);
        int[] d = im != null ? im.caber(g, 0, ARRIBA, W, FOTO_H) : null;
        if (d != null && elegida.video()) com.nova3.client.movil.fotos.VideosCliente.insignia(g, d[0], d[1], d[2], d[3], elegida.duracion());
        caja.dibujar(g, 6, CAJA_Y, W - 12, CAJA_H);
        boolean listo = esperando < 0;
        boolean encima = listo && Ui.dentro(mx, my, 6, BOTON_Y, W - 12, BOTON_H);
        int fondo = listo ? MinegramUi.ROSA : 0xFF5A3344;
        BancoUi.boton(g, 6, BOTON_Y, W - 12, BOTON_H, listo ? I18n.get("movil.nova3.minegram.publicar") : "...",
                encima ? BancoUi.aclarar(fondo) : fondo, Ui.BLANCO);
        if (!error.isEmpty()) Gente.parrafo(g, Component.literal(error), W / 2, BOTON_Y + BOTON_H + 6, W - 16, Ui.ROJO);
    }

    /** Elige una foto (también lo usa la prueba). */
    public void elegir(FotoInfo f) {
        elegida = f;
        caja = new CajaTexto(MinegramCliente.maxPie, I18n.get("movil.nova3.minegram.pie_pista"));
        caja.campo.foco = true;
    }

    /** Publica la foto elegida con lo escrito. */
    public void publicar() {
        if (elegida == null || esperando >= 0) return;
        error = "";
        esperando = MinegramCliente.publicadas;
        MinegramCliente.publicar(elegida.id(), caja.texto().strip());
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        if (elegida == null) {
            if (!lista.dentro(mx, my)) return false;
            int col = (int) Math.floor((mx - HUECO) / (CELDA + HUECO)), fila = (int) Math.floor((my - lista.origenY()) / (CELDA + HUECO));
            int i = fila * COLUMNAS + col;
            if (col < 0 || col >= COLUMNAS || fila < 0 || i >= orden.size()) return false;
            Ui.clic();
            elegir(orden.get(i));
            return true;
        }
        if (Ui.dentro(mx, my, 6, BOTON_Y, W - 12, BOTON_H)) {
            Ui.clic();
            publicar();
            return true;
        }
        caja.campo.foco = Ui.dentro(mx, my, 6, CAJA_Y, W - 12, CAJA_H);
        return true;
    }

    @Override
    public boolean rueda(double mx, double my, double cuanto) {
        return elegida == null && lista.rueda(mx, my, cuanto);
    }

    @Override
    public boolean arrastre(double mx, double my, int boton, double dx, double dy) {
        return elegida == null && lista.arrastre(mx, my, dy);
    }

    @Override
    public boolean tecla(int codigo, int escaneo, int modificadores) {
        if (caja == null || !caja.campo.foco) return false;
        if (codigo == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || codigo == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) {
            publicar();
            return true;
        }
        return caja.campo.tecla(codigo);
    }

    @Override
    public boolean letra(char letra, int modificadores) {
        return caja != null && caja.campo.letra(letra);
    }

    @Override
    public boolean escribiendo() {
        return caja != null && caja.campo.foco;
    }
}
