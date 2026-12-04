package com.nova3.client.banco;

import com.nova3.client.movil.MovilCliente;
import com.nova3.client.movil.Vista;
import com.nova3.client.movil.chats.ChatsCliente;
import com.nova3.client.movil.chats.Gente;
import com.nova3.client.movil.ui.Lista;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.chats.Contacto;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

import java.util.List;

/** Bizum, primer paso: a quién. Sale la agenda (quien lleva móvil), esté conectado o no. */
public class VistaBizum extends Vista {

    private final Lista lista = new Lista();
    private List<Contacto> gente = List.of();
    private int tics;

    @Override
    public Component titulo() {
        return Component.translatable("banco.nova3.bizum.a_quien");
    }

    private static void pedirAgenda() {
        MovilCliente.accion(BancoCliente.app(), "agenda", b -> {});
    }

    @Override
    public void alAbrir() {
        pedirAgenda();
    }

    @Override
    public void tic() {
        if (++tics % 40 == 0) pedirAgenda();
    }

    static String estado(Contacto c) {
        return I18n.get(c.conectado() ? "movil.nova3.agenda.conectado" : "movil.nova3.agenda.desconectado");
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my, float parcial) {
        gente = ChatsCliente.agenda;
        int alto = H - ABAJO - ARRIBA;
        if (gente.isEmpty()) {
            if (!ChatsCliente.agendaRecibida) return;
            Ui.glifo(g, Ui.G_PERSONA, W / 2 - 4, ARRIBA + 60, Ui.TEXTO2);
            Gente.parrafo(g, Component.translatable("movil.nova3.agenda.vacia"), W / 2, ARRIBA + 76, W - 24, Ui.TEXTO2);
            return;
        }
        lista.colocar(0, ARRIBA, W, alto, gente.size() * Gente.FILA + 2);
        boolean dentro = lista.dentro(mx, my);
        lista.dibujar(g, movil, () -> {
            int y = lista.origenY();
            for (Contacto c : gente) {
                if (y + Gente.FILA >= ARRIBA && y <= ARRIBA + alto)
                    Gente.fila(g, c.nombre(), false, estado(c), c.conectado() ? Ui.ACENTO : Ui.TEXTO2, y, W - 34, dentro && my >= y && my < y + Gente.FILA);
                y += Gente.FILA;
            }
        });
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        if (!lista.dentro(mx, my)) return false;
        int i = (int) Math.floor((my - lista.origenY()) / Gente.FILA);
        if (i < 0 || i >= gente.size()) return false;
        Ui.clic();
        movil.reemplazar(new VistaBizumImporte(gente.get(i)));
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
