package com.nova3.client.movil.chats;

import com.nova3.client.movil.Vista;
import com.nova3.client.movil.ui.Lista;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.chats.Contacto;
import com.nova3.movil.chats.Resumen;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.UUID;

/** La ficha de un grupo: quién está, salirse y, para quien lo creó, añadir y quitar gente. */
public class VistaGrupo extends Vista {

    private static final int LISTA_Y = ARRIBA + 18, BOTON_Y = H - ABAJO - 20;

    private final int chat;
    private final Lista lista = new Lista();
    private List<Contacto> gente = List.of();
    private int tics;

    public VistaGrupo(int chat) {
        this.chat = chat;
    }

    private Resumen resumen() {
        return ChatsCliente.CHATS.get(chat);
    }

    @Override
    public Component titulo() {
        Resumen r = resumen();
        return Component.literal(r == null ? "" : r.nombre());
    }

    @Override
    public void alAbrir() {
        ChatsCliente.pedir("miembros", chat);
    }

    @Override
    public void tic() {
        if (resumen() == null) {
            movil.atras();
            return;
        }
        if (++tics % 40 == 0) ChatsCliente.pedir("miembros", chat);
    }

    private boolean soyCreador() {
        return ChatsCliente.miembrosDe == chat && ChatsCliente.yo().equals(ChatsCliente.creador);
    }

    /** Si cabe más gente: entonces quien lo creó ve arriba la fila para añadir. */
    private int filasDeArriba() {
        return soyCreador() && gente.size() < ChatsCliente.maxGente ? 1 : 0;
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my, float parcial) {
        Resumen r = resumen();
        if (r == null) return;
        gente = ChatsCliente.miembrosDe == chat ? ChatsCliente.miembros : List.of();
        Ui.texto(g, I18n.get("movil.nova3.chats.personas", r.miembros(), ChatsCliente.maxGente), 8, ARRIBA + 6, Ui.TEXTO2);
        Ui.rect(g, 0, LISTA_Y - 1, W, 1, Ui.LINEA);

        boolean creador = soyCreador();
        UUID yo = ChatsCliente.yo();
        int arriba = filasDeArriba(), alto = BOTON_Y - 4 - LISTA_Y;
        lista.colocar(0, LISTA_Y, W, alto, (arriba + gente.size()) * Gente.FILA);
        boolean dentro = lista.dentro(mx, my);
        lista.dibujar(g, movil, () -> {
            int y = lista.origenY();
            if (arriba > 0) {
                if (dentro && my >= y && my < y + Gente.FILA) Ui.rect(g, 0, y, W, Gente.FILA, 0xFF171E26);
                Ui.boton(g, 15, y + Gente.FILA / 2, 8, Ui.ACENTO, Ui.G_MAS, Ui.BLANCO);
                Ui.texto(g, I18n.get("movil.nova3.chats.anadir"), 28, y + 8, Ui.TEXTO);
                Ui.rect(g, 0, y + Gente.FILA - 1, W, 1, Ui.LINEA);
                y += Gente.FILA;
            }
            for (Contacto c : gente) {
                if (y + Gente.FILA >= LISTA_Y && y <= LISTA_Y + alto) {
                    boolean suyo = c.id().equals(ChatsCliente.creador);
                    String estado = suyo ? I18n.get("movil.nova3.chats.creador") : VistaAgenda.estado(c);
                    Gente.fila(g, c.nombre(), false, estado, suyo ? Ui.AMARILLO : VistaAgenda.colorEstado(c), y, W - (creador ? 52 : 34), false);
                    if (creador && !c.id().equals(yo)) Ui.boton(g, W - 16, y + Gente.FILA / 2, 7, 0xFF4A2326, Ui.G_MENOS, Ui.ROJO);
                }
                y += Gente.FILA;
            }
        });

        boolean encima = Ui.dentro(mx, my, 10, BOTON_Y, W - 20, 16);
        Ui.redondo(g, 10, BOTON_Y, W - 20, 16, 6, encima ? 0xFF5A262A : 0xFF4A2326);
        Ui.centrado(g, I18n.get("movil.nova3.chats.salir"), W / 2, BOTON_Y + 4, 0xFFFF8A8A);
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        if (Ui.dentro(mx, my, 10, BOTON_Y, W - 20, 16)) {
            Ui.clic();
            // al salir, el servidor quita el chat de la lista y las pantallas del grupo se cierran solas
            ChatsCliente.pedir("salir", chat);
            return true;
        }
        if (!lista.dentro(mx, my)) return false;
        int i = (int) Math.floor((my - lista.origenY()) / Gente.FILA);
        if (i < 0) return false;
        if (i < filasDeArriba()) {
            Ui.clic();
            movil.abrir(new VistaAgenda(VistaAgenda.Modo.ANADIR, chat));
            return true;
        }
        i -= filasDeArriba();
        if (i >= gente.size() || !soyCreador()) return false;
        Contacto c = gente.get(i);
        if (c.id().equals(ChatsCliente.yo()) || !Ui.enCirculo(mx, my, W - 16, lista.origenY() + (i + filasDeArriba()) * Gente.FILA + Gente.FILA / 2, 8)) return false;
        Ui.clic();
        ChatsCliente.pedir("quitar", chat, c.id());
        ChatsCliente.pedir("miembros", chat);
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
