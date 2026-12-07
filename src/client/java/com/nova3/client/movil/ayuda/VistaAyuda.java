package com.nova3.client.movil.ayuda;

import com.nova3.admin.reportes.Reporte;
import com.nova3.client.movil.Vista;
import com.nova3.client.movil.chats.Gente;
import com.nova3.client.movil.ui.Lista;
import com.nova3.client.movil.ui.Ui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/**
 * La app Ayuda: mis reportes, del más nuevo al más viejo, cada uno en su tarjeta con su estado, lo que escribí y, si
 * ya está cerrado, la respuesta de quien lo atendió («el staff» si no se sabe). El «+» de arriba abre uno nuevo.
 */
public class VistaAyuda extends Vista {

    /** Lo más que se enseña de lo que escribí (la respuesta va entera). */
    private static final int RENGLONES_TEXTO = 4, MARGEN = 6, DENTRO = 6;
    private static final int TARJETA_W = W - 2 * MARGEN, TEXTO_W = TARJETA_W - 2 * DENTRO;

    private final Lista lista = new Lista();
    private int tics;
    /** Dónde está el botón grande de «Nuevo reporte» cuando no hay ninguno (y, si no, null). */
    private int[] botonNuevo;

    @Override
    public Component titulo() {
        return Component.translatable("movil.nova3.app.ayuda");
    }

    @Override
    public int glifoCabecera() {
        return Ui.G_MAS;
    }

    @Override
    public void clicCabecera() {
        movil.abrir(new VistaNuevoReporte());
    }

    @Override
    public void alAbrir() {
        AyudaCliente.pedir();
        if (AyudaCliente.avisos > 0) AyudaCliente.visto();
    }

    @Override
    public void tic() {
        // si llega una respuesta mientras la miro, ya está vista
        if (++tics % 20 == 0 && AyudaCliente.avisos > 0) AyudaCliente.visto();
    }

    static String nombreEstado(int estado) {
        return I18n.get("reportes.nova3.estado." + estado);
    }

    static int colorEstado(int estado) {
        return estado == Reporte.ABIERTO ? Ui.AMARILLO : estado == Reporte.ATENDIENDO ? Ui.AZUL : Ui.ACENTO;
    }

    /** Los renglones de un texto en ese ancho (como mucho {@code max}, con «…» en el último si no cabe). */
    static List<FormattedCharSequence> renglones(String texto, int ancho, int max) {
        List<FormattedCharSequence> l = Ui.fuente().split(Component.literal(texto), ancho);
        if (l.size() <= max) return l;
        List<FormattedCharSequence> cortado = new ArrayList<>(l.subList(0, max - 1));
        // el último, con lo que quepa del resto
        StringBuilder resto = new StringBuilder();
        for (int i = max - 1; i < l.size(); i++) l.get(i).accept((k, estilo, letra) -> {
            resto.appendCodePoint(letra);
            return true;
        });
        cortado.add(Component.literal(Ui.cortar(resto.toString(), ancho)).getVisualOrderText());
        return cortado;
    }

    /** Lo que dice debajo del texto: la respuesta, o quién lo atiende. */
    private static String quien(AyudaCliente.Mio m) {
        if (m.estado() == Reporte.CERRADO)
            return m.por().isEmpty() ? I18n.get("movil.nova3.ayuda.respuesta_staff") : I18n.get("movil.nova3.ayuda.respuesta_de", m.por());
        if (m.estado() == Reporte.ATENDIENDO)
            return m.por().isEmpty() ? I18n.get("movil.nova3.ayuda.atiende_staff") : I18n.get("movil.nova3.ayuda.atiende", m.por());
        return I18n.get("movil.nova3.ayuda.esperando");
    }

    private static int alto(AyudaCliente.Mio m) {
        int h = DENTRO + 8 + (m.contra().isEmpty() ? 0 : 10) + 3 + renglones(m.texto(), TEXTO_W, RENGLONES_TEXTO).size() * 10 + 4 + 10;
        if (m.estado() == Reporte.CERRADO && !m.respuesta().isEmpty()) h += Ui.fuente().split(Component.literal(m.respuesta()), TEXTO_W - 6).size() * 10 + 4;
        return h + DENTRO - 2;
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my, float parcial) {
        List<AyudaCliente.Mio> mis = AyudaCliente.MIS;
        int alto = H - ABAJO - ARRIBA;
        botonNuevo = null;
        if (mis.isEmpty()) {
            if (!AyudaCliente.misRecibidos) return;
            Ui.glifo(g, Ui.G_CAMPANA, W / 2 - 4, ARRIBA + 40, Ui.TEXTO2);
            Gente.parrafo(g, Component.translatable("movil.nova3.ayuda.vacia"), W / 2, ARRIBA + 56, W - 24, Ui.TEXTO2);
            botonNuevo = new int[]{16, ARRIBA + 120, W - 32, 18};
            boolean encima = Ui.dentro(mx, my, botonNuevo[0], botonNuevo[1], botonNuevo[2], botonNuevo[3]);
            Ui.redondo(g, botonNuevo[0], botonNuevo[1], botonNuevo[2], botonNuevo[3], 6, encima ? 0xFF3FE08D : Ui.ACENTO);
            Ui.centrado(g, I18n.get("movil.nova3.ayuda.nuevo"), W / 2, botonNuevo[1] + 5, Ui.BLANCO);
            return;
        }
        int total = 4;
        for (AyudaCliente.Mio m : mis) total += alto(m) + 4;
        lista.colocar(0, ARRIBA, W, alto, total);
        lista.dibujar(g, movil, () -> {
            int y = lista.origenY() + 4;
            for (AyudaCliente.Mio m : mis) {
                int h = alto(m);
                if (y + h >= ARRIBA && y <= ARRIBA + alto) tarjeta(g, m, y, h);
                y += h + 4;
            }
        });
    }

    private void tarjeta(GuiGraphics g, AyudaCliente.Mio m, int y, int h) {
        int x = MARGEN, tx = x + DENTRO;
        Ui.redondo(g, x, y, TARJETA_W, h, 5, Ui.TARJETA);
        int ty = y + DENTRO;
        // arriba: número y tipo; a la derecha, el estado en su pastilla
        String estado = nombreEstado(m.estado()).toUpperCase();
        int pw = Ui.anchoMini(estado) + 6;
        Ui.redondo(g, x + TARJETA_W - DENTRO - pw, ty - 2, pw, 9, 3, colorEstado(m.estado()));
        Ui.mini(g, estado, x + TARJETA_W - DENTRO - pw + 3, ty, 0xFF0F1419);
        String arriba = "#" + m.n() + " " + I18n.get("reportes.nova3.tipo." + com.nova3.admin.reportes.Reporte.tipoMostrado(m.tipo())) + (m.foto() ? " +FOTO" : "");
        Ui.mini(g, Ui.cortarMini(arriba, TEXTO_W - pw - 4), tx, ty, Ui.TEXTO2);
        ty += 8;
        if (!m.contra().isEmpty()) {
            Ui.texto(g, Ui.cortar(I18n.get("movil.nova3.ayuda.sobre", m.contra()), TEXTO_W), tx, ty, Ui.TEXTO2);
            ty += 10;
        }
        ty += 3;
        for (FormattedCharSequence r : renglones(m.texto(), TEXTO_W, RENGLONES_TEXTO)) {
            g.drawString(Ui.fuente(), r, tx, ty, Ui.TEXTO, false);
            ty += 10;
        }
        ty += 4;
        Ui.texto(g, Ui.cortar(quien(m), TEXTO_W), tx, ty, m.estado() == Reporte.ABIERTO ? Ui.TEXTO2 : colorEstado(m.estado()));
        ty += 10;
        if (m.estado() == Reporte.CERRADO && !m.respuesta().isEmpty()) {
            // la respuesta, en su bocadillo
            List<FormattedCharSequence> rs = Ui.fuente().split(Component.literal(m.respuesta()), TEXTO_W - 6);
            Ui.redondo(g, tx - 2, ty, TEXTO_W + 4, rs.size() * 10 + 3, 3, 0xFF22303A);
            int ry = ty + 2;
            for (FormattedCharSequence r : rs) {
                g.drawString(Ui.fuente(), r, tx + 1, ry, Ui.TEXTO, false);
                ry += 10;
            }
        }
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        int[] b = botonNuevo;
        if (b != null && Ui.dentro(mx, my, b[0], b[1], b[2], b[3])) {
            Ui.clic();
            movil.abrir(new VistaNuevoReporte());
            return true;
        }
        return false;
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
