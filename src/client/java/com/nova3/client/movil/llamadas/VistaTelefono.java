package com.nova3.client.movil.llamadas;

import com.nova3.client.movil.Vista;
import com.nova3.client.movil.chats.ChatsCliente;
import com.nova3.client.movil.chats.Gente;
import com.nova3.client.movil.ui.Lista;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.chats.Contacto;
import com.nova3.movil.llamadas.Llamadas;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * La app Teléfono: dos pestañas, «Recientes» (el historial: perdidas en rojo, hechas y recibidas, con lo que duraron;
 * tocar una devuelve la llamada) y «Contactos» (la agenda, con un botón de llamar y otro de videollamada a cada uno).
 */
public class VistaTelefono extends Vista {

    private static final int PESTANAS = 16;
    private boolean contactos;
    private final Lista lista = new Lista();
    private int tics;

    @Override
    public Component titulo() {
        return Component.translatable("movil.nova3.app.llamadas");
    }

    @Override
    public void alAbrir() {
        ChatsCliente.pedirAgenda();
        if (LlamadasCliente.sinVer() > 0) LlamadasCliente.accion("visto");
    }

    @Override
    public void tic() {
        if (contactos && ++tics % 40 == 0) ChatsCliente.pedirAgenda();
        // si me entra una llamada o ya estoy en una, la pantalla de la llamada
        if (LlamadasCliente.estado != null) movil.reemplazar(new VistaLlamada());
    }

    /** Ver una pestaña u otra (para la prueba en el juego). */
    public void verContactos(boolean si) {
        contactos = si;
        lista.irAlPrincipio();
    }

    private int arriba() {
        return ARRIBA + PESTANAS;
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my, float parcial) {
        // las pestañas
        Ui.rect(g, 0, ARRIBA, W, PESTANAS, Ui.CABECERA);
        String[] nombres = {I18n.get("movil.nova3.llamadas.recientes"), I18n.get("movil.nova3.llamadas.contactos")};
        for (int i = 0; i < 2; i++) {
            boolean activa = (i == 1) == contactos;
            int cx = W / 4 + i * W / 2;
            Ui.centrado(g, nombres[i], cx, ARRIBA + 4, activa ? Ui.TEXTO : Ui.TEXTO2);
            if (activa) Ui.rect(g, cx - 20, ARRIBA + PESTANAS - 2, 40, 2, Ui.ACENTO);
        }
        Ui.rect(g, 0, arriba() - 1 + 1, W, 1, Ui.LINEA);
        if (contactos) dibujarContactos(g, mx, my);
        else dibujarRecientes(g, mx, my);
    }

    private List<Contacto> gente() {
        return new ArrayList<>(ChatsCliente.agenda);
    }

    private void dibujarContactos(GuiGraphics g, int mx, int my) {
        List<Contacto> l = gente();
        int alto = H - ABAJO - arriba();
        if (l.isEmpty() && ChatsCliente.agendaRecibida)
            Gente.parrafo(g, Component.translatable("movil.nova3.agenda.vacia"), W / 2, arriba() + 50, W - 24, Ui.TEXTO2);
        lista.colocar(0, arriba(), W, alto, l.size() * Gente.FILA + 2);
        boolean dentro = lista.dentro(mx, my);
        lista.dibujar(g, movil, () -> {
            int y = lista.origenY();
            for (Contacto c : l) {
                if (y + Gente.FILA >= arriba() && y <= arriba() + alto) {
                    boolean puede = c.conectado() && c.conMovil();
                    String estado = I18n.get(puede ? "movil.nova3.agenda.conectado" : "movil.nova3.agenda.desconectado");
                    Gente.fila(g, c.nombre(), false, estado, puede ? Ui.ACENTO : Ui.TEXTO2, y, W - 76, dentro && my >= y && my < y + Gente.FILA);
                    int fondo = puede ? 0xFF24402F : Ui.LINEA, tinta = puede ? Ui.BLANCO : Ui.TEXTO2;
                    Ui.boton(g, W - 34, y + Gente.FILA / 2, 8, fondo, LlamadasCliente.G_TELEFONO, tinta);
                    Ui.boton(g, W - 14, y + Gente.FILA / 2, 8, fondo, LlamadasCliente.G_VIDEO, tinta);
                }
                y += Gente.FILA;
            }
        });
    }

    /** Lo que dice una llamada del historial debajo del nombre: hace cuánto y lo que duró. */
    private static String detalle(CompoundTag h) {
        String cuando = Gente.horaCorta(h.getLong("c"));
        long ms = h.getLong("d");
        return ms > 0 ? cuando + " · " + Llamadas.duracion(ms) : cuando;
    }

    private void dibujarRecientes(GuiGraphics g, int mx, int my) {
        ListTag h = LlamadasCliente.historial();
        int alto = H - ABAJO - arriba();
        if (h.isEmpty()) {
            Ui.glifo(g, LlamadasCliente.G_TELEFONO, W / 2 - 4, arriba() + 46, Ui.TEXTO2);
            Gente.parrafo(g, Component.translatable("movil.nova3.llamadas.sin_historial"), W / 2, arriba() + 62, W - 24, Ui.TEXTO2);
        }
        lista.colocar(0, arriba(), W, alto, h.size() * Gente.FILA + 2);
        boolean dentro = lista.dentro(mx, my);
        lista.dibujar(g, movil, () -> {
            int y = lista.origenY();
            for (int i = 0; i < h.size(); i++) {
                CompoundTag e = h.getCompound(i);
                if (y + Gente.FILA >= arriba() && y <= arriba() + alto) {
                    int tipo = e.getByte("t");
                    boolean perdida = tipo == Llamadas.PERDIDA, grupo = e.getInt("g") >= 0;
                    if (dentro && my >= y && my < y + Gente.FILA) Ui.rect(g, 0, y, W, Gente.FILA, 0xFF171E26);
                    Gente.avatar(g, e.getString("n"), grupo, 15, y + Gente.FILA / 2, 8, false);
                    Ui.texto(g, Ui.cortar(e.getString("n"), W - 58), 28, y + 4, perdida ? Ui.ROJO : Ui.TEXTO);
                    int glifo = perdida ? LlamadasCliente.G_PERDIDA : tipo == Llamadas.HECHA ? LlamadasCliente.G_SALIENTE : LlamadasCliente.G_ENTRANTE;
                    Ui.glifo(g, glifo, 27, y + 13, perdida ? Ui.ROJO : Ui.TEXTO2);
                    Ui.mini(g, Ui.cortarMini(detalle(e), W - 70), 38, y + 15, Ui.TEXTO2);
                    Ui.boton(g, W - 14, y + Gente.FILA / 2, 8, Ui.LINEA, e.getBoolean("v") ? LlamadasCliente.G_VIDEO : LlamadasCliente.G_TELEFONO, Ui.ACENTO);
                }
                y += Gente.FILA;
            }
        });
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        if (Ui.dentro(mx, my, 0, ARRIBA, W, PESTANAS)) {
            boolean quiero = mx >= W / 2.0;
            if (quiero != contactos) {
                Ui.clic();
                verContactos(quiero);
                if (quiero) ChatsCliente.pedirAgenda();
            }
            return true;
        }
        if (!lista.dentro(mx, my)) return false;
        int i = (int) Math.floor((my - lista.origenY()) / Gente.FILA);
        if (i < 0) return false;
        if (contactos) {
            List<Contacto> l = gente();
            if (i >= l.size()) return false;
            Contacto c = l.get(i);
            boolean video = mx >= W - 24;
            if (mx < W - 44 || !c.conectado()) return true;
            Ui.clic();
            LlamadasCliente.llamar(movil, c.id(), c.nombre(), video);
            return true;
        }
        ListTag h = LlamadasCliente.historial();
        if (i >= h.size()) return false;
        CompoundTag e = h.getCompound(i);
        Ui.clic();
        devolver(e);
        return true;
    }

    /** Devuelve una llamada del historial: a la misma persona o al mismo grupo, igual que fue (con vídeo o sin él). */
    public void devolver(CompoundTag e) {
        boolean video = e.getBoolean("v");
        if (e.getInt("g") >= 0) LlamadasCliente.llamarGrupo(movil, e.getInt("g"), e.getString("n"), video);
        else if (e.hasUUID("o")) {
            UUID o = e.getUUID("o");
            LlamadasCliente.llamar(movil, o, e.getString("n"), video);
        }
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
