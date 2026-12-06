package com.nova3.client.admin.eventos;

import com.nova3.client.admin.PanelUi;
import com.nova3.client.admin.VistaPanel;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * La sección Eventos: a la izquierda, la lista de eventos (con un cuadrito verde si están en marcha); a la derecha, la
 * vista del elegido, que pone sus botones en la fila de abajo. No sabe nada de ningún evento en concreto: los saca de
 * {@link EventosCliente}.
 */
public class VistaEventos extends VistaPanel {

    private static final int FILA = 20, ROTULO = 14, ENTRE = 10;

    private final Map<String, VistaPanel> vistas = new HashMap<>();
    private PanelUi.Lista lista;
    private String elegido;
    /** Cómo estaba al montar: si cambia (otro evento, lo apagan o encienden en el servidor), se monta otra vez. */
    private String montado;
    private boolean montadoActivo;

    /** Elige ese evento (como si se hiciera clic en su fila). @return su vista, o null si no existe */
    public VistaPanel elegir(String id) {
        for (EventoCliente e : EventosCliente.todos())
            if (e.id().equals(id)) {
                elegido = id;
                rehacer();
                return vista();
            }
        return null;
    }

    /** La vista del evento elegido (si no hay ninguno, el primero); o null si no hay eventos. */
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
        return vistas.computeIfAbsent(elegido, id -> e.abrir().get());
    }

    private int izq() {
        return Math.min(120, (w - ENTRE) / 3);
    }

    @Override
    public boolean usaPie() {
        return true;
    }

    @Override
    protected void iniciar() {
        List<EventoCliente> todos = EventosCliente.todos();
        VistaPanel v = vista();
        PanelUi.Lista antes = lista;
        lista = anadir(new PanelUi.Lista(x, y + ROTULO, izq(), h - ROTULO, FILA));
        List<PanelUi.Fila> filas = new ArrayList<>();
        for (EventoCliente e : todos)
            filas.add(new PanelUi.Fila(e.id(), Component.translatable("evento.nova3." + e.id()), (g, fx, fy, fw, fh, mx, my, encima) -> {
                boolean activo = EventosCliente.activo(e.id()), enMarcha = activo && e.enMarcha().getAsBoolean();
                g.fill(fx + 3, fy + 4, fx + 11, fy + 12, 0xFF000000);
                g.fill(fx + 4, fy + 5, fx + 10, fy + 11, enMarcha ? 0xFF55FF55 : 0xFF555555);
                PanelUi.texto(g, I18n.get("evento.nova3." + e.id()), fx + 16, fy + 4, fw - 20,
                        !activo ? PanelUi.APAGADO : enMarcha ? PanelUi.VERDE : PanelUi.BLANCO);
            }, (mx, my, fx, fy, fw) -> {
                if (!e.id().equals(elegido)) {
                    elegido = e.id();
                    rehacer();
                }
            }));
        lista.poner(filas, elegido);
        lista.seguir(antes);
        montado = elegido;
        montadoActivo = elegido != null && EventosCliente.activo(elegido);
        if (v != null && montadoActivo) montarDentro(v, x + izq() + ENTRE, y, w - izq() - ENTRE, h);
    }

    @Override
    public void tic() {
        VistaPanel v = vista();
        if (elegido != null && (!elegido.equals(montado) || EventosCliente.activo(elegido) != montadoActivo)) rehacer();
        if (v != null && v.montada()) v.tic();
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my) {
        int izq = izq(), dx = x + izq + ENTRE, dw = w - izq - ENTRE;
        PanelUi.centrado(g, I18n.get("panel.nova3.eventos.cuales"), x + izq / 2, y + 2, izq, PanelUi.BLANCO);
        VistaPanel v = vista();
        if (v == null) return;
        if (!montadoActivo) {
            PanelUi.centrado(g, I18n.get("evento.nova3." + elegido), dx + dw / 2, y + h / 2 - 16, dw, PanelUi.BLANCO);
            PanelUi.centrado(g, I18n.get("panel.nova3.eventos.apagado"), dx + dw / 2, y + h / 2, dw, PanelUi.GRIS);
            PanelUi.centrado(g, I18n.get("panel.nova3.eventos.apagado2"), dx + dw / 2, y + h / 2 + 11, dw, PanelUi.GRIS);
            return;
        }
        v.dibujar(g, mx, my);
    }

    @Override
    public void dibujarEncima(GuiGraphics g, int mx, int my) {
        VistaPanel v = vista();
        if (v != null && montadoActivo) v.dibujarEncima(g, mx, my);
    }

    @Override
    public boolean tecla(int codigo) {
        VistaPanel v = vista();
        return v != null && montadoActivo && v.tecla(codigo);
    }
}
