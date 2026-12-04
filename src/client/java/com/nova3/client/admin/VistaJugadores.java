package com.nova3.client.admin;

import com.nova3.admin.Panel;
import com.nova3.admin.Rango;
import com.nova3.client.movil.ui.Ui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;

import java.util.List;
import java.util.UUID;

/** La sección Jugadores: quién está conectado y con qué rango, y darle o quitarle el rango a cada uno. */
public class VistaJugadores extends VistaPanel {

    private static final int FILA = 18, IZQ = 146, HUECO = 10;

    private final PanelUi.Filas jugadores = new PanelUi.Filas(), rangos = new PanelUi.Filas();
    private UUID elegido;

    /** Elige a ese jugador (como si se hiciera clic en su fila). */
    public void elegir(UUID jugador) {
        elegido = jugador;
    }

    private PanelCliente.Conectado elElegido() {
        for (PanelCliente.Conectado c : PanelCliente.JUGADORES)
            if (c.id().equals(elegido)) return c;
        return null;
    }

    /** La etiqueta de un rango tal como se ve junto al nombre, o su nombre en gris si no tiene etiqueta. */
    static String textoChip(Rango r) {
        return r == null ? I18n.get("panel.nova3.sin_rango") : r.etiqueta().isEmpty() ? r.nombre() : r.etiqueta();
    }

    /** La pinta pegada a la derecha, recortada a ese ancho. */
    static void chip(GuiGraphics g, Rango r, int derecha, int y, int ancho) {
        String texto = Ui.cortar(textoChip(r), ancho);
        Ui.texto(g, texto, derecha - Ui.ancho(texto), y, r == null ? PanelUi.APAGADO : r.etiqueta().isEmpty() ? Ui.TEXTO2 : PanelUi.color(r.color()));
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my) {
        List<PanelCliente.Conectado> lista = PanelCliente.JUGADORES;
        PanelUi.rotulo(g, I18n.get("panel.nova3.jugadores.conectados", lista.size()), x, y);
        jugadores.colocar(x, y + 13, IZQ, h - 13, FILA, lista.size());
        int encima = jugadores.filaEn(mx, my);
        jugadores.dibujar(g, () -> {
            for (int i = 0; i < lista.size(); i++) {
                PanelCliente.Conectado c = lista.get(i);
                int fy = jugadores.yDe(i);
                boolean actual = c.id().equals(elegido);
                if (actual || i == encima) Ui.redondo(g, x, fy, IZQ - 4, FILA - 2, 3, actual ? PanelUi.ELEGIDO : PanelUi.ENCIMA);
                Rango r = PanelCliente.rango(c.rango());
                // la etiqueta ocupa lo que necesite (hasta un tope) y el nombre, el resto
                int anchoChip = Math.min(66, Ui.ancho(textoChip(r)));
                Ui.texto(g, Ui.cortar(c.nombre(), IZQ - 24 - anchoChip), x + 6, fy + 4, Ui.TEXTO);
                chip(g, r, x + IZQ - 9, fy + 4, anchoChip);
            }
        });

        int dx = x + IZQ + HUECO, dw = w - IZQ - HUECO;
        Ui.rect(g, x + IZQ + HUECO / 2 - 1, y, 1, h, Ui.LINEA);
        PanelCliente.Conectado c = elElegido();
        if (c == null) {
            Ui.texto(g, Ui.cortar(I18n.get("panel.nova3.jugadores.elige"), dw), dx, y + 13 + 4, Ui.TEXTO2);
            return;
        }
        PanelUi.rotulo(g, Ui.cortar(I18n.get("panel.nova3.jugadores.rango_de", c.nombre()), dw), dx, y);
        List<Rango> rs = PanelCliente.RANGOS;
        // la primera fila es «Sin rango»
        rangos.colocar(dx, y + 13, dw, h - 13, FILA, rs.size() + 1);
        int encimaR = rangos.filaEn(mx, my);
        rangos.dibujar(g, () -> {
            for (int i = 0; i <= rs.size(); i++) {
                Rango r = i == 0 ? null : rs.get(i - 1);
                int fy = rangos.yDe(i);
                boolean suyo = r == null ? c.rango().isEmpty() || PanelCliente.rango(c.rango()) == null : r.id().equals(c.rango());
                if (suyo || i == encimaR) Ui.redondo(g, dx, fy, dw - 4, FILA - 2, 3, suyo ? PanelUi.ELEGIDO : PanelUi.ENCIMA);
                // el botón de elegir: relleno si es el suyo
                Ui.circulo(g, dx + 10, fy + 8, 4, suyo ? Ui.ACENTO : 0xFF3A444F);
                if (!suyo) Ui.circulo(g, dx + 10, fy + 8, 3, i == encimaR ? PanelUi.ENCIMA : Ui.FONDO);
                String nombre = r == null ? I18n.get("panel.nova3.sin_rango") : r.nombre();
                nombre = Ui.cortar(nombre, dw - 34);
                Ui.texto(g, nombre, dx + 20, fy + 4, r == null ? Ui.TEXTO2 : Ui.TEXTO);
                // la etiqueta, si queda sitio a la derecha del nombre
                int queda = dw - 34 - Ui.ancho(nombre) - 8;
                if (r != null && !r.etiqueta().isEmpty() && queda >= 24) chip(g, r, dx + dw - 10, fy + 4, queda);
            }
        });
        if (rs.isEmpty())
            Ui.texto(g, Ui.cortar(I18n.get("panel.nova3.jugadores.sin_rangos"), dw), dx, y + 13 + FILA + 6, PanelUi.APAGADO);
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        int i = jugadores.filaEn(mx, my);
        if (i >= 0 && i < PanelCliente.JUGADORES.size()) {
            Ui.clic();
            elegido = PanelCliente.JUGADORES.get(i).id();
            return true;
        }
        PanelCliente.Conectado c = elElegido();
        int k = c == null ? -1 : rangos.filaEn(mx, my);
        if (k >= 0 && k <= PanelCliente.RANGOS.size()) {
            String rango = k == 0 ? "" : PanelCliente.RANGOS.get(k - 1).id();
            Ui.clic();
            PanelCliente.accion(Panel.JUGADORES, "rango", b -> {
                b.writeUUID(c.id());
                b.writeUtf(rango);
            });
            return true;
        }
        return false;
    }

    @Override
    public boolean rueda(double mx, double my, double cuanto) {
        return jugadores.rueda(mx, my, cuanto) || rangos.rueda(mx, my, cuanto);
    }
}
