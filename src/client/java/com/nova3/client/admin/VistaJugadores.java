package com.nova3.client.admin;

import com.nova3.admin.Panel;
import com.nova3.admin.Rango;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * La sección Jugadores, como la pantalla de paquetes de recursos: a la izquierda, la lista de quién está conectado
 * (con su cara y la etiqueta de su rango); a la derecha, la lista de rangos, con el suyo elegido. Pulsar otro rango se
 * lo da.
 */
public class VistaJugadores extends VistaPanel {

    private static final int FILA_JUGADOR = 24, FILA_RANGO = 20, ROTULO = 14, ENTRE = 10;

    private PanelUi.Lista jugadores, rangos;
    private UUID elegido;
    private int version = -1;

    /** Elige a ese jugador (como si se hiciera clic en su fila). */
    public void elegir(UUID jugador) {
        elegido = jugador;
        rehacer();
    }

    private PanelCliente.Conectado elElegido() {
        for (PanelCliente.Conectado c : PanelCliente.JUGADORES)
            if (c.id().equals(elegido)) return c;
        return null;
    }

    private int anchoColumna() {
        return (w - ENTRE) / 2;
    }

    @Override
    protected void iniciar() {
        version = PanelCliente.version;
        int ancho = anchoColumna(), alto = h - ROTULO;
        PanelUi.Lista antes = jugadores, antesR = rangos;
        jugadores = anadir(new PanelUi.Lista(x, y + ROTULO, ancho, alto, FILA_JUGADOR));
        List<PanelUi.Fila> filas = new ArrayList<>();
        for (PanelCliente.Conectado c : PanelCliente.JUGADORES) {
            Rango r = PanelCliente.rango(c.rango());
            filas.add(new PanelUi.Fila(c.id(), Component.literal(c.nombre()), (g, fx, fy, fw, fh, mx, my, encima) -> {
                PanelUi.cara(g, c.id(), fx + 2, fy + 2, 16);
                String etiqueta = PanelUi.cortar(PanelUi.textoEtiqueta(r), Math.min(70, fw / 2));
                int anchoEtiqueta = PanelUi.letra().width(etiqueta);
                PanelUi.texto(g, c.nombre(), fx + 23, fy + 6, fw - 33 - anchoEtiqueta, PanelUi.BLANCO);
                PanelUi.derecha(g, etiqueta, fx + fw - 4, fy + 6, PanelUi.colorEtiqueta(r));
            }, (mx, my, fx, fy, fw) -> {
                elegido = c.id();
                rehacer();
            }));
        }
        jugadores.poner(filas, elegido);
        jugadores.seguir(antes);

        PanelCliente.Conectado c = elElegido();
        rangos = null;
        if (c == null) return;
        rangos = anadir(new PanelUi.Lista(x + ancho + ENTRE, y + ROTULO, w - ancho - ENTRE, alto, FILA_RANGO));
        List<PanelUi.Fila> filasR = new ArrayList<>();
        // la primera fila es «Sin rango»
        filasR.add(filaRango(c, null));
        for (Rango r : PanelCliente.RANGOS) filasR.add(filaRango(c, r));
        Rango suyo = PanelCliente.rango(c.rango());
        rangos.poner(filasR, suyo == null ? "" : suyo.id());
        rangos.seguir(antesR);
    }

    private PanelUi.Fila filaRango(PanelCliente.Conectado c, Rango r) {
        String nombre = r == null ? I18n.get("panel.nova3.sin_rango") : r.nombre(), id = r == null ? "" : r.id();
        return new PanelUi.Fila(id, Component.literal(nombre), (g, fx, fy, fw, fh, mx, my, encima) -> {
            if (r == null) {
                PanelUi.texto(g, nombre, fx + 4, fy + 4, fw - 8, PanelUi.GRIS);
                return;
            }
            g.fill(fx + 3, fy + 4, fx + 11, fy + 12, 0xFF000000);
            g.fill(fx + 4, fy + 5, fx + 10, fy + 11, PanelUi.colorOpaco(r.color()));
            // la etiqueta, si queda sitio a la derecha del nombre
            String n = PanelUi.cortar(nombre, fw - 22);
            g.drawString(PanelUi.letra(), n, fx + 16, fy + 4, PanelUi.BLANCO);
            int queda = fw - 22 - PanelUi.letra().width(n) - 8;
            if (!r.etiqueta().isEmpty() && queda >= 24)
                PanelUi.derecha(g, PanelUi.cortar(r.etiqueta(), queda), fx + fw - 4, fy + 4, PanelUi.color(r.color()));
        }, (mx, my, fx, fy, fw) -> {
            if (id.equals(c.rango())) return;
            PanelCliente.accion(Panel.JUGADORES, "rango", b -> {
                b.writeUUID(c.id());
                b.writeUtf(id);
            });
        });
    }

    @Override
    public void tic() {
        // han llegado jugadores o rangos nuevos del servidor
        if (version != PanelCliente.version) rehacer();
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my) {
        int ancho = anchoColumna(), dx = x + ancho + ENTRE, dw = w - ancho - ENTRE;
        PanelUi.centrado(g, I18n.get("panel.nova3.jugadores.conectados", PanelCliente.JUGADORES.size()), x + ancho / 2, y + 2, ancho, PanelUi.BLANCO);
        PanelCliente.Conectado c = elElegido();
        if (c == null) {
            PanelUi.centrado(g, I18n.get("panel.nova3.jugadores.elige"), dx + dw / 2, y + h / 2 - 4, dw, PanelUi.GRIS);
            return;
        }
        PanelUi.centrado(g, I18n.get("panel.nova3.jugadores.rango_de", c.nombre()), dx + dw / 2, y + 2, dw, PanelUi.BLANCO);
        if (PanelCliente.RANGOS.isEmpty())
            PanelUi.centrado(g, I18n.get("panel.nova3.jugadores.sin_rangos"), dx + dw / 2, y + ROTULO + FILA_RANGO + 10, dw, PanelUi.APAGADO);
    }
}
