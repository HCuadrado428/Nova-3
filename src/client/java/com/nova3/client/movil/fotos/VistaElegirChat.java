package com.nova3.client.movil.fotos;

import com.nova3.client.movil.Vista;
import com.nova3.client.movil.chats.ChatsCliente;
import com.nova3.client.movil.chats.Gente;
import com.nova3.client.movil.chats.VistaChat;
import com.nova3.client.movil.ui.Lista;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.chats.Resumen;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Elegir a qué chat se manda una foto: mis chats, los más recientes arriba. Los que están en gris (el otro no lleva
 * móvil) se ven pero no se pueden elegir. Al mandarla se abre ese chat, con la foto ya dentro.
 */
public class VistaElegirChat extends Vista {

    private static final int FILA = 28;

    private final String foto;
    private final Lista lista = new Lista();
    private List<Resumen> orden = List.of();
    /** El chat al que se ha mandado y se espera respuesta (-1 si ninguno), y cuántas respuestas había antes. */
    private int esperando = -1, respuestasAntes, espera;
    private boolean fallo;

    public VistaElegirChat(String foto) {
        this.foto = foto;
    }

    @Override
    public Component titulo() {
        return Component.translatable("movil.nova3.fotos.mandar_a");
    }

    @Override
    public void tic() {
        if (esperando < 0) return;
        if (FotosCliente.mandadas != respuestasAntes && FotosCliente.mandadaChat == esperando && FotosCliente.mandadaId.equals(foto)) {
            int chat = esperando;
            esperando = -1;
            if (FotosCliente.mandadaBien) movil.reemplazar(new VistaChat(chat));
            else fallo = true;
        } else if (--espera <= 0) {
            esperando = -1;
            fallo = true;
        }
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my, float parcial) {
        List<Resumen> l = new ArrayList<>(ChatsCliente.CHATS.values());
        l.sort(Comparator.<Resumen>comparingLong(Resumen::orden).reversed().thenComparingInt(Resumen::id));
        orden = l;
        int arriba = ARRIBA + (fallo ? 14 : 0), alto = H - ABAJO - arriba;
        if (fallo) {
            Ui.rect(g, 0, ARRIBA, W, 14, 0xFF3A1E22);
            Ui.centrado(g, Ui.cortar(I18n.get("movil.nova3.fotos.no_mandada"), W - 8), W / 2, ARRIBA + 3, 0xFFFF9A9A);
        }
        if (orden.isEmpty()) {
            Gente.parrafo(g, Component.translatable("movil.nova3.chats.vacio"), W / 2, arriba + 50, W - 24, Ui.TEXTO2);
            return;
        }
        lista.colocar(0, arriba, W, alto, orden.size() * FILA);
        boolean dentro = lista.dentro(mx, my);
        lista.dibujar(g, movil, () -> {
            for (int i = 0; i < orden.size(); i++) {
                int y = lista.origenY() + i * FILA;
                if (y + FILA < arriba || y > arriba + alto) continue;
                Resumen r = orden.get(i);
                boolean gris = !r.activo();
                if (!gris && dentro && my >= y && my < y + FILA) Ui.rect(g, 0, y, W, FILA, 0xFF171E26);
                Gente.avatar(g, r.nombre(), r.grupo(), 15, y + FILA / 2, 10, gris);
                String debajo = gris ? I18n.get("movil.nova3.chats.sin_movil_corto")
                        : r.grupo() ? I18n.get("movil.nova3.fotos.personas", r.miembros()) : "";
                int ty = debajo.isEmpty() ? y + 10 : y + 5;
                Ui.texto(g, Ui.cortar(r.nombre(), W - 38 - (esperando == r.id() ? 12 : 0)), 30, ty, gris ? Gente.GRIS : Ui.TEXTO);
                if (!debajo.isEmpty()) Ui.texto(g, Ui.cortar(debajo, W - 38), 30, y + 16, gris ? Gente.GRIS : Ui.TEXTO2);
                if (esperando == r.id()) Ui.miniCentrado(g, "...", W - 12, y + FILA / 2 - 2, Ui.ACENTO);
                Ui.rect(g, 30, y + FILA - 1, W - 30, 1, Ui.LINEA);
            }
        });
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        if (!lista.dentro(mx, my) || esperando >= 0) return false;
        int i = (int) Math.floor((my - lista.origenY()) / FILA);
        if (i < 0 || i >= orden.size() || !orden.get(i).activo()) return false;
        Ui.clic();
        mandar(orden.get(i).id());
        return true;
    }

    /** Manda la foto a ese chat (lo mismo que tocarlo). */
    public void mandar(int chat) {
        fallo = false;
        esperando = chat;
        respuestasAntes = FotosCliente.mandadas;
        espera = 100;
        FotosCliente.mandar(foto, chat);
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
