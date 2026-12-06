package com.nova3.client.movil.chats;

import com.nova3.client.movil.Vista;
import com.nova3.client.movil.ui.Lista;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.chats.Resumen;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** La app Chats: la lista de mis chats, con el último mensaje de cada uno, su hora y los que tengo sin leer. */
public class VistaChats extends Vista {

    private static final int FILA = 30;

    private final Lista lista = new Lista();
    private List<Resumen> orden = List.of();

    @Override
    public Component titulo() {
        return Component.translatable("movil.nova3.app.chats");
    }

    @Override
    public int glifoCabecera() {
        return Ui.G_MAS;
    }

    @Override
    public void clicCabecera() {
        movil.abrir(new VistaAgenda(VistaAgenda.Modo.NUEVO_CHAT, -1));
    }

    /** Lo que se ve debajo del nombre: quién dijo lo último y el principio de lo que dijo. */
    private static String ultimo(Resumen r) {
        if (r.ultimoAutor() == null) return r.grupo() ? I18n.get("movil.nova3.chats.grupo_nuevo") : "";
        if (r.ultimoAutor().equals(ChatsCliente.yo())) return I18n.get("movil.nova3.chats.tu") + ": " + r.ultimoTexto();
        return r.grupo() ? r.ultimoNombre() + ": " + r.ultimoTexto() : r.ultimoTexto();
    }

    /** El glifo de la cámara (en la hoja de iconos). */
    private static final int G_CAMARA = 6;

    /** Si lo último del chat es una foto sin texto. */
    private static boolean esFoto(Resumen r) {
        return r.ultimoAutor() != null && (r.ultimoTipo().equals(com.nova3.movil.fotos.Fotos.TIPO) || esVideo(r)) && r.ultimoTexto().isEmpty();
    }

    /** Si lo último es un vídeo (el servidor lo dice como {@code "video"}). */
    private static boolean esVideo(Resumen r) {
        return r.ultimoTipo().equals(com.nova3.movil.fotos.Videos.TIPO);
    }

    private void fila(GuiGraphics g, Resumen r, int y, boolean encima) {
        if (encima) Ui.rect(g, 0, y, W, FILA, 0xFF171E26);
        boolean gris = !r.activo();
        Gente.avatar(g, r.nombre(), r.grupo(), 15, y + FILA / 2, 10, gris);
        String hora = Gente.horaCorta(r.orden());
        Ui.mini(g, hora, W - 6 - Ui.anchoMini(hora), y + 6, r.sinLeer() > 0 ? Ui.ACENTO : Ui.TEXTO2);
        Ui.texto(g, Ui.cortar(r.nombre(), W - 30 - 8 - Ui.anchoMini(hora) - 4), 30, y + 5, gris ? Gente.GRIS : Ui.TEXTO);
        String debajo = gris ? I18n.get("movil.nova3.chats.sin_movil_corto") : ultimo(r);
        int anchoDebajo = W - 30 - (r.sinLeer() > 0 ? 24 : 8);
        if (!gris && esFoto(r)) {
            // lo último es una foto (o un vídeo): su glifo y «Foto» (o «Vídeo»)
            boolean video = esVideo(r);
            String antes = debajo.substring(0, debajo.length() - r.ultimoTexto().length());
            int x = 30 + Ui.ancho(antes);
            Ui.texto(g, antes, 30, y + 17, Ui.TEXTO2);
            Ui.glifo(g, video ? com.nova3.client.movil.fotos.VideosCliente.G_PLAY : G_CAMARA, x, y + 16, Ui.TEXTO2);
            Ui.texto(g, Ui.cortar(I18n.get(video ? "movil.nova3.fotos.video" : "movil.nova3.fotos.foto"), Math.max(0, anchoDebajo - (x - 30) - 12)), x + 12, y + 17, Ui.TEXTO2);
        } else Ui.texto(g, Ui.cortar(debajo, anchoDebajo), 30, y + 17, gris ? Gente.GRIS : Ui.TEXTO2);
        if (r.sinLeer() > 0) Ui.insignia(g, r.sinLeer(), W - 13, y + 21);
        Ui.rect(g, 30, y + FILA - 1, W - 30, 1, Ui.LINEA);
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my, float parcial) {
        List<Resumen> l = new ArrayList<>(ChatsCliente.CHATS.values());
        l.sort(Comparator.<Resumen>comparingLong(Resumen::orden).reversed().thenComparingInt(Resumen::id));
        orden = l;
        int alto = H - ABAJO - ARRIBA;
        if (orden.isEmpty()) {
            Ui.glifo(g, Ui.G_CHAT, W / 2 - 4, ARRIBA + 50, Ui.TEXTO2);
            Gente.parrafo(g, Component.translatable("movil.nova3.chats.vacio"), W / 2, ARRIBA + 66, W - 24, Ui.TEXTO2);
            return;
        }
        lista.colocar(0, ARRIBA, W, alto, orden.size() * FILA);
        boolean dentro = lista.dentro(mx, my);
        lista.dibujar(g, movil, () -> {
            for (int i = 0; i < orden.size(); i++) {
                int y = lista.origenY() + i * FILA;
                if (y + FILA < ARRIBA || y > ARRIBA + alto) continue;
                fila(g, orden.get(i), y, dentro && my >= y && my < y + FILA);
            }
        });
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        if (!lista.dentro(mx, my)) return false;
        int i = (int) Math.floor((my - lista.origenY()) / FILA);
        if (i < 0 || i >= orden.size()) return false;
        Ui.clic();
        movil.abrir(new VistaChat(orden.get(i).id()));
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
