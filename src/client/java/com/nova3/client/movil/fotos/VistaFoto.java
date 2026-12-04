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
 * Una foto a pantalla completa dentro del móvil, sobre negro. Si es mía (desde la galería) se puede borrar (con
 * confirmación) y mandar a un chat; si es de un chat, solo se ve. Mientras llega la foto entera se ve la miniatura.
 */
public class VistaFoto extends Vista {

    private static final int BOTON_H = 18;

    public final String id;
    private final int ancho, alto;
    private final long cuando;
    private final boolean mia;
    /** Quién la mandó (en un chat), o vacío. */
    private final String autor;
    private boolean confirmando;

    public VistaFoto(String id, int ancho, int alto, long cuando, boolean mia, String autor) {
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

    private int abajoFoto() {
        return H - ABAJO - (puedoMandar() ? BOTON_H + 8 : 2);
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
        FotosCliente.Imagen im = FotosCliente.imagen(id, FotosCliente.Forma.GRANDE);
        if (im == null) im = FotosCliente.imagen(id, FotosCliente.Forma.MINI);
        if (im != null) im.caber(g, 0, y0, W, y1 - y0);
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

    private static final int CARTA_Y = 70, CARTA_H = 76, B_Y = CARTA_Y + CARTA_H - 22, B_W = 52, B_NO = 11, B_SI = W - 11 - B_W;

    private void confirmacion(GuiGraphics g, int mx, int my) {
        Ui.rect(g, 0, 0, W, H, 0xB0000000);
        Ui.redondo(g, 5, CARTA_Y, W - 10, CARTA_H, 7, Ui.TARJETA);
        Ui.centrado(g, I18n.get("movil.nova3.fotos.borrar_pregunta"), W / 2, CARTA_Y + 9, Ui.TEXTO);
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
