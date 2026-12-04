package com.nova3.client.movil.mapa;

import com.nova3.client.movil.Vista;
import com.nova3.client.movil.chats.ChatsCliente;
import com.nova3.client.movil.chats.Gente;
import com.nova3.client.movil.ui.Lista;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.chats.Contacto;
import com.nova3.movil.mapa.Ubicacion;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.UUID;

/**
 * Compartir mi ubicación con alguien: si no se sabe aún con quién, primero se elige de la agenda; después, durante
 * cuánto (15, 30 o 60 minutos). Si ya se la estoy compartiendo, dice cuánto le queda y deja pararla.
 */
public class VistaCompartir extends Vista {

    private UUID con;
    private String nombre;
    private final Lista lista = new Lista();
    private List<Contacto> gente = List.of();
    private int tics;

    /** Con esa persona, o con quien se elija de la agenda (si {@code con} es null). */
    public VistaCompartir(UUID con, String nombre) {
        this.con = con;
        this.nombre = nombre;
    }

    @Override
    public Component titulo() {
        return Component.translatable("movil.nova3.mapa.compartir_titulo");
    }

    @Override
    public void alAbrir() {
        if (con == null) ChatsCliente.pedirAgenda();
    }

    @Override
    public void tic() {
        if (con == null && ++tics % 40 == 0) ChatsCliente.pedirAgenda();
    }

    private static int yDuracion(int i) {
        return ARRIBA + 74 + i * 24;
    }

    private static int yParar() {
        return yDuracion(Ubicacion.DURACIONES.length) + 14;
    }

    private static String duracion(int minutos) {
        return minutos >= 60 && minutos % 60 == 0 ? I18n.get("movil.nova3.mapa.horas", minutos / 60) : I18n.get("movil.nova3.mapa.minutos", minutos);
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my, float parcial) {
        if (con == null) {
            // primero, con quién
            gente = ChatsCliente.agenda;
            int alto = H - ABAJO - ARRIBA - 14;
            Ui.mini(g, I18n.get("movil.nova3.mapa.con_quien"), 8, ARRIBA + 5, Ui.TEXTO2);
            if (gente.isEmpty() && ChatsCliente.agendaRecibida)
                Gente.parrafo(g, Component.translatable("movil.nova3.agenda.vacia"), W / 2, ARRIBA + 70, W - 24, Ui.TEXTO2);
            lista.colocar(0, ARRIBA + 14, W, alto, gente.size() * Gente.FILA + 2);
            boolean dentro = lista.dentro(mx, my);
            lista.dibujar(g, movil, () -> {
                int y = lista.origenY();
                for (Contacto c : gente) {
                    MapaCliente.Mia m = MapaCliente.mia(c.id());
                    String estado = m != null ? I18n.get("movil.nova3.mapa.quedan", MapaCliente.minutosHasta(m.hasta()))
                            : I18n.get(c.conectado() ? "movil.nova3.agenda.conectado" : "movil.nova3.agenda.desconectado");
                    Gente.fila(g, c.nombre(), false, estado, m != null ? Ui.AZUL : c.conectado() ? Ui.ACENTO : Ui.TEXTO2, y, W - 34,
                            dentro && my >= y && my < y + Gente.FILA);
                    y += Gente.FILA;
                }
            });
            return;
        }

        Gente.avatar(g, nombre, false, W / 2, ARRIBA + 20, 12, false);
        Ui.centrado(g, Ui.cortar(nombre, W - 12), W / 2, ARRIBA + 37, Ui.TEXTO);
        MapaCliente.Mia m = MapaCliente.mia(con);
        String texto = m != null ? I18n.get("movil.nova3.mapa.ya_compartes", MapaCliente.minutosHasta(m.hasta())) : I18n.get("movil.nova3.mapa.vera");
        Gente.parrafo(g, Component.literal(texto), W / 2, ARRIBA + 50, W - 16, Ui.TEXTO2);
        for (int i = 0; i < Ubicacion.DURACIONES.length; i++) {
            boolean encima = Ui.dentro(mx, my, 16, yDuracion(i), W - 32, 18);
            Ui.redondo(g, 16, yDuracion(i), W - 32, 18, 7, encima ? 0xFF46DD8E : Ui.ACENTO);
            Ui.centrado(g, duracion(Ubicacion.DURACIONES[i]), W / 2, yDuracion(i) + 5, Ui.BLANCO);
        }
        if (m != null) {
            boolean encima = Ui.dentro(mx, my, 16, yParar(), W - 32, 18);
            Ui.redondo(g, 16, yParar(), W - 32, 18, 7, encima ? 0xFF5A2A2A : 0xFF3A2328);
            Ui.centrado(g, Ui.cortar(I18n.get("movil.nova3.mapa.dejar"), W - 40), W / 2, yParar() + 5, Ui.ROJO);
        }
    }

    /** Elige con quién (desde la agenda). */
    public void elegir(Contacto c) {
        con = c.id();
        nombre = c.nombre();
    }

    /** Comparte durante esos minutos y vuelve atrás. */
    public void compartir(int minutos) {
        if (con == null) return;
        MapaCliente.compartir(con, minutos);
        movil.atras();
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        if (con == null) {
            if (!lista.dentro(mx, my)) return false;
            int i = (int) Math.floor((my - lista.origenY()) / Gente.FILA);
            if (i < 0 || i >= gente.size()) return false;
            Ui.clic();
            elegir(gente.get(i));
            return true;
        }
        for (int i = 0; i < Ubicacion.DURACIONES.length; i++) {
            if (!Ui.dentro(mx, my, 16, yDuracion(i), W - 32, 18)) continue;
            Ui.clic();
            compartir(Ubicacion.DURACIONES[i]);
            return true;
        }
        if (MapaCliente.mia(con) != null && Ui.dentro(mx, my, 16, yParar(), W - 32, 18)) {
            Ui.clic();
            MapaCliente.parar(con);
            movil.atras();
            return true;
        }
        return false;
    }

    @Override
    public boolean rueda(double mx, double my, double cuanto) {
        return con == null && lista.rueda(mx, my, cuanto);
    }

    @Override
    public boolean arrastre(double mx, double my, int boton, double dx, double dy) {
        return con == null && lista.arrastre(mx, my, dy);
    }
}
