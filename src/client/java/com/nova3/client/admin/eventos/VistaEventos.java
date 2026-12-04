package com.nova3.client.admin.eventos;

import com.nova3.client.admin.PanelUi;
import com.nova3.client.admin.VistaPanel;
import com.nova3.client.movil.ui.Ui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * La sección Eventos: a la izquierda, los eventos que hay (con un punto verde si están en marcha); a la derecha, la
 * vista del elegido, con sus botones. No sabe nada de ningún evento en concreto: los saca de {@link EventosCliente}.
 */
public class VistaEventos extends VistaPanel {

    private static final int FILA = 18, IZQ = 108, HUECO = 10;

    private final PanelUi.Filas lista = new PanelUi.Filas();
    private final Map<String, VistaPanel> vistas = new HashMap<>();
    private String elegido;

    /** Elige ese evento (como si se hiciera clic en su fila). @return su vista, o null si no existe */
    public VistaPanel elegir(String id) {
        for (EventoCliente e : EventosCliente.todos())
            if (e.id().equals(id)) {
                elegido = id;
                return vista();
            }
        return null;
    }

    /** La vista del evento elegido (si no hay ninguno, el primero), colocada en su hueco; o null si no hay eventos. */
    private VistaPanel vista() {
        List<EventoCliente> todos = EventosCliente.todos();
        EventoCliente suyo = null;
        for (EventoCliente e : todos)
            if (e.id().equals(elegido)) suyo = e;
        if (suyo == null) {
            if (todos.isEmpty()) return null;
            suyo = todos.get(0);
            elegido = suyo.id();
        }
        EventoCliente e = suyo;
        VistaPanel v = vistas.computeIfAbsent(elegido, id -> e.abrir().get());
        v.colocar(x + IZQ + HUECO, y, w - IZQ - HUECO, h);
        return v;
    }

    @Override
    public void tic() {
        VistaPanel v = vista();
        if (v != null) v.tic();
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my) {
        List<EventoCliente> todos = EventosCliente.todos();
        VistaPanel v = vista();
        PanelUi.rotulo(g, I18n.get("panel.nova3.eventos.cuales"), x, y);
        lista.colocar(x, y + 13, IZQ, h - 13, FILA, todos.size());
        int encima = lista.filaEn(mx, my);
        lista.dibujar(g, () -> {
            for (int i = 0; i < todos.size(); i++) {
                EventoCliente e = todos.get(i);
                int fy = lista.yDe(i);
                boolean actual = e.id().equals(elegido), activo = EventosCliente.activo(e.id()), enMarcha = activo && e.enMarcha().getAsBoolean();
                if (actual || i == encima) Ui.redondo(g, x, fy, IZQ - 4, FILA - 2, 3, actual ? PanelUi.ELEGIDO : PanelUi.ENCIMA);
                Ui.circulo(g, x + 10, fy + 8, 3, enMarcha ? Ui.ACENTO : 0xFF3A444F);
                Ui.texto(g, Ui.cortar(I18n.get("evento.nova3." + e.id()), IZQ - 28), x + 19, fy + 4, !activo ? PanelUi.APAGADO : actual ? Ui.TEXTO : Ui.TEXTO2);
            }
        });
        Ui.rect(g, x + IZQ + HUECO / 2 - 1, y, 1, h, Ui.LINEA);
        if (v == null) return;
        if (!EventosCliente.activo(elegido)) {
            int dx = x + IZQ + HUECO, dw = w - IZQ - HUECO;
            Ui.texto(g, Ui.cortar(I18n.get("evento.nova3." + elegido), dw), dx, y, Ui.TEXTO);
            Ui.texto(g, Ui.cortar(I18n.get("panel.nova3.eventos.apagado"), dw), dx, y + 15, PanelUi.APAGADO);
            Ui.texto(g, Ui.cortar(I18n.get("panel.nova3.eventos.apagado2"), dw), dx, y + 26, PanelUi.APAGADO);
            return;
        }
        v.dibujar(g, mx, my);
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        List<EventoCliente> todos = EventosCliente.todos();
        int i = lista.filaEn(mx, my);
        if (i >= 0 && i < todos.size()) {
            Ui.clic();
            elegido = todos.get(i).id();
            return true;
        }
        VistaPanel v = vista();
        return v != null && EventosCliente.activo(elegido) && v.clic(mx, my, boton);
    }

    @Override
    public boolean rueda(double mx, double my, double cuanto) {
        if (lista.rueda(mx, my, cuanto)) return true;
        VistaPanel v = vista();
        return v != null && v.rueda(mx, my, cuanto);
    }

    @Override
    public boolean tecla(int codigo) {
        VistaPanel v = vista();
        return v != null && v.tecla(codigo);
    }

    @Override
    public boolean letra(char letra) {
        VistaPanel v = vista();
        return v != null && v.letra(letra);
    }

    @Override
    public boolean escribiendo() {
        VistaPanel v = vista();
        return v != null && v.escribiendo();
    }
}
