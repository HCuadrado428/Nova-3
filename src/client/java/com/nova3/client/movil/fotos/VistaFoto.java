package com.nova3.client.movil.fotos;

import com.nova3.client.banco.BancoUi;
import com.nova3.client.movil.MovilCliente;
import com.nova3.client.movil.Vista;
import com.nova3.client.movil.chats.Gente;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.chats.Chats;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

/**
 * Una foto (o un vídeo) a pantalla completa dentro del móvil, sobre negro. Un vídeo se reproduce a su velocidad real
 * ({@link Reproductor}), con play/pausa (o un clic en la imagen) y una barra de tiempo que se puede tocar para saltar. Si es mía (desde la galería) se puede borrar (con
 * confirmación) y mandar a un chat; si es de un chat, solo se ve. Mientras llega la foto entera se ve la miniatura.
 */
public class VistaFoto extends Vista {

    private static final int BOTON_H = 18;

    public final String id;
    private final int ancho, alto;
    private final long cuando;
    private final boolean mia;
    /** Si es un vídeo, lo que dura (ms); 0 si es una foto. */
    public final int duracion;
    /** Quién la mandó (en un chat), o vacío. */
    private final String autor;
    private boolean confirmando;

    public VistaFoto(String id, int ancho, int alto, long cuando, boolean mia, String autor) {
        this(id, ancho, alto, cuando, mia, autor, 0);
    }

    public VistaFoto(String id, int ancho, int alto, long cuando, boolean mia, String autor, int duracion) {
        this.duracion = Math.max(0, duracion);
        this.id = id;
        this.ancho = Math.max(1, ancho);
        this.alto = Math.max(1, alto);
        this.cuando = cuando;
        this.mia = mia;
        this.autor = autor;
    }

    @Override
    public Component titulo() {
        String hora = Gente.hora(cuando);
        return Component.literal(autor.isEmpty() ? hora : autor + " · " + hora);
    }

    @Override
    public int glifoCabecera() {
        return mia ? Ui.G_PAPELERA : -1;
    }

    @Override
    public void clicCabecera() {
        confirmando = true;
    }

    private boolean puedoMandar() {
        return mia && MovilCliente.APPS_ACTIVAS.contains(Chats.APP.id()) && !FotosCliente.noHay(id);
    }

    /** Lo que mide la fila de los controles de un vídeo (debajo de la imagen). */
    private static final int CONTROLES = 16;

    private boolean video() {
        return duracion > 0;
    }

    private int abajoFoto() {
        return H - ABAJO - (puedoMandar() ? BOTON_H + 8 : 2) - (video() ? CONTROLES : 0);
    }

    /** El reproductor de este vídeo (se pide en cada fotograma en que se dibuja). */
    public Reproductor reproductor() {
        return VideosCliente.reproductor("vista:" + id, id, false);
    }

    private static final int BARRA_X = 22, BARRA_DER = 50;

    private int yControles() {
        return abajoFoto() + 2;
    }

    private int botonY() {
        return H - ABAJO - BOTON_H - 4;
    }

    @Override
    public void tic() {
        // la he borrado (o ya no existe): de vuelta a la galería
        if (mia && FotosCliente.noHay(id)) movil.atras();
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my, float parcial) {
        int y0 = ARRIBA, y1 = abajoFoto();
        Ui.rect(g, 0, y0, W, H - y0, 0xFF000000);
        FotosCliente.Imagen im = video() ? null : FotosCliente.imagen(id, FotosCliente.Forma.GRANDE);
        if (im == null && !video()) im = FotosCliente.imagen(id, FotosCliente.Forma.MINI);
        int[] dibujado = null;
        if (video() && !FotosCliente.noHay(id)) {
            Reproductor rep = reproductor();
            dibujado = rep.dibujar(g, 0, y0, W, y1 - y0, false);
            controles(g, rep, mx, my);
            // el servidor no lo puede mandar ahora (o no se puede leer): se dice, sobre la miniatura
            if (rep.roto()) {
                Component aviso = Component.translatable("movil.nova3.fotos.video_no");
                int lineas = Ui.fuente().split(aviso, W - 32).size(), alto = lineas * 10 + 8, arriba = (y0 + y1) / 2 - alto / 2;
                Ui.redondo(g, 12, arriba, W - 24, alto, 6, 0xC0000000);
                Gente.parrafo(g, aviso, W / 2, arriba + 5, W - 32, Ui.BLANCO);
            }
        }
        if (dibujado != null) {
            // ya está
        } else if (im != null) im.caber(g, 0, y0, W, y1 - y0);
        else if (FotosCliente.noHay(id))
            Gente.parrafo(g, Component.translatable("movil.nova3.fotos.no_hay"), W / 2, (y0 + y1) / 2 - 8, W - 24, Ui.TEXTO2);
        else {
            // aún no ha llegado: un hueco con su forma
            float escala = Math.min((float) W / ancho, (float) (y1 - y0) / alto);
            int w = Math.round(ancho * escala), h = Math.round(alto * escala);
            Ui.rect(g, (W - w) / 2, y0 + (y1 - y0 - h) / 2, w, h, 0xFF141A20);
            Ui.miniCentrado(g, "...", W / 2, (y0 + y1) / 2 - 2, Ui.TEXTO2);
        }
        if (puedoMandar()) {
            boolean encima = !confirmando && Ui.dentro(mx, my, 6, botonY(), W - 12, BOTON_H);
            Ui.redondo(g, 6, botonY(), W - 12, BOTON_H, 6, encima ? BancoUi.aclarar(Ui.ACENTO) : Ui.ACENTO);
            String t = I18n.get("movil.nova3.fotos.mandar");
            int ancho = Ui.ancho(t) + 13;
            Ui.glifo(g, Ui.G_ENVIAR, W / 2 - ancho / 2, botonY() + 5, BancoUi.OSCURO);
            Ui.texto(g, t, W / 2 - ancho / 2 + 13, botonY() + 5, BancoUi.OSCURO);
        }
        if (confirmando) confirmacion(g, mx, my);
    }

    /** Debajo del vídeo: play o pausa, la barra de tiempo y por dónde va. */
    private void controles(GuiGraphics g, Reproductor rep, int mx, int my) {
        int y = yControles(), dur = rep.duracion() > 0 ? rep.duracion() : duracion;
        boolean enBoton = !confirmando && Ui.dentro(mx, my, 4, y, 14, 12);
        Ui.glifo(g, rep.reproduciendo() ? VideosCliente.G_PAUSA : VideosCliente.G_PLAY, 6, y + 2, enBoton ? Ui.ACENTO : Ui.BLANCO);
        int x0 = BARRA_X, x1 = W - BARRA_DER, by = y + 6;
        Ui.rect(g, x0, by, x1 - x0, 2, 0xFF3A444F);
        float f = dur <= 0 ? 0 : Math.min(1F, rep.posicion() / (float) dur);
        int lleno = Math.round((x1 - x0) * f);
        Ui.rect(g, x0, by, lleno, 2, Ui.ACENTO);
        Ui.circulo(g, x0 + lleno, by + 1, 2, Ui.BLANCO);
        String t = VideosCliente.tiempo(rep.posicion()) + "/" + VideosCliente.tiempo(dur);
        Ui.mini(g, t, W - 4 - Ui.anchoMini(t), y + 5, Ui.TEXTO2);
    }

    private static final int CARTA_Y = 70, CARTA_H = 76, B_Y = CARTA_Y + CARTA_H - 22, B_W = 52, B_NO = 11, B_SI = W - 11 - B_W;

    private void confirmacion(GuiGraphics g, int mx, int my) {
        Ui.rect(g, 0, 0, W, H, 0xB0000000);
        Ui.redondo(g, 5, CARTA_Y, W - 10, CARTA_H, 7, Ui.TARJETA);
        Ui.centrado(g, I18n.get(video() ? "movil.nova3.fotos.borrar_pregunta.video" : "movil.nova3.fotos.borrar_pregunta"), W / 2, CARTA_Y + 9, Ui.TEXTO);
        Ui.miniCentrado(g, Ui.cortarMini(I18n.get("movil.nova3.fotos.borrar_aviso"), W - 20), W / 2, CARTA_Y + 24, Ui.TEXTO2);
        Ui.miniCentrado(g, Ui.cortarMini(I18n.get("movil.nova3.fotos.borrar_aviso2"), W - 20), W / 2, CARTA_Y + 33, Ui.TEXTO2);
        boolean enNo = Ui.dentro(mx, my, B_NO, B_Y, B_W, 16), enSi = Ui.dentro(mx, my, B_SI, B_Y, B_W, 16);
        BancoUi.boton(g, B_NO, B_Y, B_W, 16, I18n.get("movil.nova3.fotos.cancelar"), enNo ? 0xFF34404C : Ui.LINEA, Ui.TEXTO);
        BancoUi.boton(g, B_SI, B_Y, B_W, 16, I18n.get("movil.nova3.fotos.borrar"), enSi ? BancoUi.aclarar(Ui.ROJO) : Ui.ROJO, Ui.BLANCO);
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        if (confirmando) {
            if (Ui.dentro(mx, my, B_NO, B_Y, B_W, 16)) {
                Ui.clic();
                confirmando = false;
            } else if (Ui.dentro(mx, my, B_SI, B_Y, B_W, 16)) {
                Ui.clic();
                confirmando = false;
                FotosCliente.borrar(id);
            }
            return true;
        }
        if (video() && !FotosCliente.noHay(id)) {
            Reproductor rep = reproductor();
            int y = yControles();
            if (Ui.dentro(mx, my, 0, y - 1, BARRA_X - 2, 14) || Ui.dentro(mx, my, 0, ARRIBA, W, abajoFoto() - ARRIBA)) {
                Ui.clic();
                rep.alternar();
                return true;
            }
            if (Ui.dentro(mx, my, BARRA_X - 3, y - 1, W - BARRA_DER - BARRA_X + 6, 14)) {
                rep.ir((mx - BARRA_X) / (double) (W - BARRA_DER - BARRA_X));
                return true;
            }
        }
        if (puedoMandar() && Ui.dentro(mx, my, 6, botonY(), W - 12, BOTON_H)) {
            Ui.clic();
            movil.abrir(new VistaElegirChat(id));
            return true;
        }
        return false;
    }

    /** Si está preguntando si se borra (para la prueba). */
    public boolean confirmando() {
        return confirmando;
    }
}
