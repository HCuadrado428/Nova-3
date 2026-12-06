package com.nova3.client.movil.minegram;

import com.nova3.client.banco.BancoUi;
import com.nova3.client.movil.MovilScreen;
import com.nova3.client.movil.Vista;
import com.nova3.client.movil.chats.Gente;
import com.nova3.client.movil.fotos.FotosCliente;
import com.nova3.client.movil.ui.Lista;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.minegram.Info;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Un perfil: el avatar, el nombre, el botón de seguir (o de editar, si es el mío), la presentación, los números
 * (publicaciones, seguidores, seguidos) y la cuadrícula de sus publicaciones, que se va pidiendo por páginas al bajar.
 * Lo usan la pestaña «Perfil» de la app y la vista del perfil de otro.
 */
public final class PanelPerfil {

    private static final int W = Vista.W, COLUMNAS = 3, HUECO = 2, CELDA = (W - HUECO * (COLUMNAS - 1)) / COLUMNAS,
            BOTON_X = 42, BOTON_Y = 23, BOTON_H = 13, NUMEROS_H = 26;

    public final UUID quien;
    private final String nombreSabido;
    private final Lista lista = new Lista();
    private int y0, alto;
    private List<Long> celdas = List.of();
    private int gridY, bioH;

    public PanelPerfil(UUID quien, String nombreSabido) {
        this.quien = quien;
        this.nombreSabido = nombreSabido;
    }

    public void alAbrir() {
        MinegramCliente.pedirPerfil(quien);
        MinegramCliente.pedirCuadricula(quien, true);
    }

    public boolean mio() {
        return quien.equals(MinegramCliente.yo());
    }

    public String nombre() {
        Info.Perfil p = MinegramCliente.PERFILES.get(quien);
        return p != null ? p.nombre() : nombreSabido;
    }

    public void tic() {
        MinegramCliente.Paginas pag = MinegramCliente.cuadricula(quien);
        if (pag.recibida && pag.hayMas && lista.alFinal()) MinegramCliente.pedirCuadricula(quien, false);
    }

    private List<FormattedCharSequence> bio(Info.Perfil p) {
        if (p == null || p.bio().isEmpty()) return List.of();
        List<FormattedCharSequence> l = Ui.fuente().split(Component.literal(p.bio()), W - 16);
        return l.size() > 3 ? l.subList(0, 3) : l;
    }

    /** Qué botón lleva: 0 ninguno, 1 seguir, 2 siguiendo, 3 editar. */
    private int boton(Info.Perfil p) {
        if (p == null) return 0;
        if (mio()) return 3;
        if (p.loSigo()) return 2;
        return p.puedoSeguir() ? 1 : 0;
    }

    public void dibujar(GuiGraphics g, MovilScreen movil, int y0, int y1, int mx, int my) {
        this.y0 = y0;
        this.alto = y1 - y0;
        Info.Perfil p = MinegramCliente.PERFILES.get(quien);
        MinegramCliente.Paginas pag = MinegramCliente.cuadricula(quien);
        celdas = new ArrayList<>(pag.numeros.keySet());
        celdas.removeIf(n -> MinegramCliente.pub(n) == null);
        List<FormattedCharSequence> bio = bio(p);
        bioH = bio.isEmpty() ? 0 : bio.size() * 9 + 4;
        gridY = 44 + bioH + NUMEROS_H + 2;
        int filas = (celdas.size() + COLUMNAS - 1) / COLUMNAS;
        int total = gridY + Math.max(filas * (CELDA + HUECO), pag.recibida && celdas.isEmpty() ? 70 : 0) + (pag.hayMas ? 12 : 4);
        lista.colocar(0, y0, W, alto, total);
        boolean dentro = lista.dentro(mx, my);
        lista.dibujar(g, movil, () -> {
            int oy = lista.origenY();
            MinegramUi.avatar(g, nombre(), 21, oy + 21, 15);
            Ui.texto(g, Ui.cortar(nombre(), W - BOTON_X - 6), BOTON_X, oy + 9, Ui.TEXTO);
            int b = boton(p);
            if (b > 0) {
                boolean encima = dentro && Ui.dentro(mx, my, BOTON_X, oy + BOTON_Y, W - BOTON_X - 6, BOTON_H);
                int fondo = b == 1 ? MinegramUi.AZUL : 0xFF27313B;
                String t = I18n.get(b == 1 ? "movil.nova3.minegram.seguir" : b == 2 ? "movil.nova3.minegram.siguiendo_boton" : "movil.nova3.minegram.editar");
                BancoUi.boton(g, BOTON_X, oy + BOTON_Y, W - BOTON_X - 6, BOTON_H, t, encima ? BancoUi.aclarar(fondo) : fondo, Ui.BLANCO);
            }
            int by = oy + 44;
            for (FormattedCharSequence l : bio) {
                g.drawString(Ui.fuente(), l, 8, by, Ui.TEXTO, false);
                by += 9;
            }
            // los números
            int ny = oy + 44 + bioH;
            Ui.rect(g, 6, ny, W - 12, 1, Ui.LINEA);
            String[] etiquetas = {"movil.nova3.minegram.publicaciones", "movil.nova3.minegram.seguidores", "movil.nova3.minegram.seguidos"};
            int[] numeros = p == null ? new int[3] : new int[]{p.publicaciones(), p.seguidores(), p.seguidos()};
            for (int i = 0; i < 3; i++) {
                int cx = W * (2 * i + 1) / 6;
                Ui.centrado(g, p == null ? "-" : MinegramUi.numero(numeros[i]), cx, ny + 5, Ui.TEXTO);
                String e = Ui.cortarMini(I18n.get(etiquetas[i]), W / 3 - 4);
                Ui.miniCentrado(g, e, cx, ny + 16, Ui.TEXTO2);
            }
            Ui.rect(g, 6, ny + NUMEROS_H - 1, W - 12, 1, Ui.LINEA);
            // la cuadrícula
            int gy = oy + gridY;
            if (pag.recibida && celdas.isEmpty()) {
                Ui.glifo(g, MinegramUi.G_CAMARA, W / 2 - 4, gy + 14, Ui.TEXTO2);
                Gente.parrafo(g, Component.translatable(mio() ? "movil.nova3.minegram.perfil_vacio_mio" : "movil.nova3.minegram.perfil_vacio"),
                        W / 2, gy + 30, W - 24, Ui.TEXTO2);
            }
            for (int i = 0; i < celdas.size(); i++) {
                int x = (i % COLUMNAS) * (CELDA + HUECO), y = gy + (i / COLUMNAS) * (CELDA + HUECO);
                if (y + CELDA < y0 || y > y0 + alto) continue;
                Info.Publicacion pub = MinegramCliente.pub(celdas.get(i));
                FotosCliente.Imagen im = FotosCliente.imagen(pub.foto(), FotosCliente.Forma.CUADRADO);
                if (im != null) im.llenar(g, x, y, CELDA, CELDA);
                else Ui.rect(g, x, y, CELDA, CELDA, Ui.TARJETA);
                if (pub.video()) com.nova3.client.movil.fotos.VideosCliente.insignia(g, x, y, CELDA, CELDA, pub.duracion());
                if (dentro && Ui.dentro(mx, my, x, y, CELDA, CELDA)) Ui.rect(g, x, y, CELDA, CELDA, 0x30FFFFFF);
            }
            if (pag.hayMas) Ui.miniCentrado(g, "...", W / 2, gy + ((celdas.size() + COLUMNAS - 1) / COLUMNAS) * (CELDA + HUECO) + 3, Ui.TEXTO2);
        });
    }

    public boolean clic(MovilScreen movil, double mx, double my) {
        if (!lista.dentro(mx, my)) return false;
        int oy = lista.origenY();
        Info.Perfil p = MinegramCliente.PERFILES.get(quien);
        int b = boton(p);
        if (b > 0 && Ui.dentro(mx, my, BOTON_X, oy + BOTON_Y, W - BOTON_X - 6, BOTON_H)) {
            Ui.clic();
            if (b == 3) movil.abrir(new VistaBio(p.bio()));
            else MinegramCliente.seguir(quien, b == 1);
            return true;
        }
        int gy = oy + gridY;
        if (my >= gy) {
            int col = (int) Math.floor(mx / (CELDA + HUECO)), fila = (int) Math.floor((my - gy) / (CELDA + HUECO));
            int i = fila * COLUMNAS + col;
            if (col >= 0 && col < COLUMNAS && fila >= 0 && i < celdas.size()) {
                Ui.clic();
                movil.abrir(new VistaPublicacion(celdas.get(i)));
                return true;
            }
        }
        return true;
    }

    public boolean rueda(double mx, double my, double cuanto) {
        return lista.rueda(mx, my, cuanto);
    }

    public boolean arrastre(double mx, double my, double dy) {
        return lista.arrastre(mx, my, dy);
    }
}
