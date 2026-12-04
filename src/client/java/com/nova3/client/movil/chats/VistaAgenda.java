package com.nova3.client.movil.chats;

import com.nova3.client.movil.MovilCliente;
import com.nova3.client.movil.Vista;
import com.nova3.client.movil.ui.Lista;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.chats.Chats;
import com.nova3.movil.chats.Contacto;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * La agenda: la gente que lleva móvil, primero los conectados. Es también la pantalla para elegir a alguien: para
 * abrirle un chat (desde Chats, con una fila más para crear un grupo) o para añadirlo a un grupo.
 */
public class VistaAgenda extends Vista {

    public enum Modo {
        /** La app Agenda: tocar a alguien abre su chat. */
        AGENDA,
        /** Desde la lista de chats: lo mismo, con «Nuevo grupo» arriba. */
        NUEVO_CHAT,
        /** Elegir a quién se añade a un grupo. */
        ANADIR
    }

    private final Modo modo;
    /** El grupo al que se añade gente (solo en {@link Modo#ANADIR}). */
    private final int chat;
    private final Lista lista = new Lista();
    private List<Contacto> gente = List.of();
    private boolean esperando;
    private int tics;

    public VistaAgenda(Modo modo, int chat) {
        this.modo = modo;
        this.chat = chat;
    }

    @Override
    public Component titulo() {
        return Component.translatable(switch (modo) {
            case AGENDA -> "movil.nova3.app.agenda";
            case NUEVO_CHAT -> "movil.nova3.chats.nuevo";
            case ANADIR -> "movil.nova3.chats.anadir";
        });
    }

    @Override
    public void alAbrir() {
        ChatsCliente.porAbrir = -1;
        ChatsCliente.pedirAgenda();
    }

    @Override
    public void tic() {
        if (++tics % 40 == 0) ChatsCliente.pedirAgenda();
        if (esperando && ChatsCliente.porAbrir >= 0) {
            int id = ChatsCliente.porAbrir;
            ChatsCliente.porAbrir = -1;
            esperando = false;
            if (modo == Modo.NUEVO_CHAT) movil.reemplazar(new VistaChat(id));
            else movil.abrir(new VistaChat(id));
        }
    }

    /** Cuántas filas hay antes de la gente. */
    private int filasDeArriba() {
        return modo == Modo.NUEVO_CHAT ? 1 : 0;
    }

    static String estado(Contacto c) {
        return I18n.get(!c.conMovil() ? "movil.nova3.agenda.sin_movil" : c.conectado() ? "movil.nova3.agenda.conectado" : "movil.nova3.agenda.desconectado");
    }

    static int colorEstado(Contacto c) {
        return c.conMovil() && c.conectado() ? Ui.ACENTO : Ui.TEXTO2;
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my, float parcial) {
        List<Contacto> l = new ArrayList<>(ChatsCliente.agenda);
        // a quien ya está en el grupo no se le puede añadir otra vez
        if (modo == Modo.ANADIR && ChatsCliente.miembrosDe == chat)
            l.removeIf(c -> ChatsCliente.miembros.stream().anyMatch(m -> m.id().equals(c.id())));
        gente = l;
        int arriba = filasDeArriba(), alto = H - ABAJO - ARRIBA;
        if (gente.isEmpty() && ChatsCliente.agendaRecibida) {
            Ui.glifo(g, Ui.G_PERSONA, W / 2 - 4, ARRIBA + 60, Ui.TEXTO2);
            Gente.parrafo(g, Component.translatable("movil.nova3.agenda.vacia"), W / 2, ARRIBA + 76, W - 24, Ui.TEXTO2);
        }
        lista.colocar(0, ARRIBA, W, alto, (arriba + gente.size()) * Gente.FILA + 2);
        boolean dentro = lista.dentro(mx, my);
        lista.dibujar(g, movil, () -> {
            int y = lista.origenY();
            if (arriba > 0) {
                boolean encima = dentro && my >= y && my < y + Gente.FILA;
                if (encima) Ui.rect(g, 0, y, W, Gente.FILA, 0xFF171E26);
                Ui.boton(g, 15, y + Gente.FILA / 2, 8, Ui.ACENTO, Ui.G_GRUPO, Ui.BLANCO);
                Ui.texto(g, I18n.get("movil.nova3.chats.nuevo_grupo"), 28, y + 8, Ui.TEXTO);
                Ui.rect(g, 0, y + Gente.FILA - 1, W, 1, Ui.LINEA);
                y += Gente.FILA;
            }
            for (Contacto c : gente) {
                if (y + Gente.FILA >= ARRIBA && y <= ARRIBA + alto)
                    Gente.fila(g, c.nombre(), false, estado(c), colorEstado(c), y, W - 34, dentro && my >= y && my < y + Gente.FILA);
                y += Gente.FILA;
            }
        });
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        if (!lista.dentro(mx, my)) return false;
        int i = (int) Math.floor((my - lista.origenY()) / Gente.FILA);
        if (i < 0) return false;
        if (i < filasDeArriba()) {
            Ui.clic();
            movil.reemplazar(new VistaNuevoGrupo());
            return true;
        }
        i -= filasDeArriba();
        if (i >= gente.size()) return false;
        Contacto c = gente.get(i);
        Ui.clic();
        if (modo == Modo.ANADIR) {
            ChatsCliente.pedir("anadir", chat, c.id());
            ChatsCliente.pedir("miembros", chat);
            movil.atras();
        } else if (ChatsCliente.chatsActivos()) {
            ChatsCliente.porAbrir = -1;
            esperando = true;
            MovilCliente.accion(Chats.APP.id(), "abrir", b -> b.writeUUID(c.id()));
        }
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
