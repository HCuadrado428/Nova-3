package com.nova3.client.admin.eventos;

import com.nova3.admin.eventos.CuentaAtras;
import com.nova3.client.admin.PanelUi;
import com.nova3.client.admin.VistaPanel;
import com.nova3.client.movil.ui.Ui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.Mth;

/** «Cuenta atrás» en el panel: se eligen los segundos con botones y se lanza; o, si hay una en marcha, cuánto queda y pararla. */
public class VistaCuentaAtras extends VistaPanel {

    private static final int BOTON = 16, RAPIDO = 18, CAJA = 46, PASO = 22;
    /** Los segundos de los botones rápidos. */
    private static final int[] RAPIDOS = {5, 10, 30, 60, 120};

    // lo último que ha contado el servidor
    private static int maximo = 300, quedan, total, recibido;

    private int segundos = 10;

    static void alEstado(FriendlyByteBuf b) {
        maximo = b.readVarInt();
        int antes = quedanAhora();
        quedan = b.readVarInt();
        recibido = EventosCliente.tics;
        // el total no viaja: es lo que quedaba cuando empezó (o cuando se lanzó otra más larga)
        if (antes == 0 || quedan > total) total = quedan;
    }

    static boolean enMarcha() {
        return quedanAhora() > 0;
    }

    private static int quedanAhora() {
        return Math.max(0, quedan - (EventosCliente.tics - recibido));
    }

    /** Pone esos segundos (como los botones). */
    public void segundos(int cuantos) {
        segundos = Mth.clamp(cuantos, CuentaAtras.MINIMO, maximo);
    }

    private int yBoton() {
        return y + h - BOTON;
    }

    private int anchoRapido() {
        return (w - 4 * (RAPIDOS.length - 1)) / RAPIDOS.length;
    }

    /** Repartidos de borde a borde: el primero empieza donde la vista y el último acaba donde acaba. */
    private int xRapido(int i) {
        return x + i * (w - anchoRapido()) / (RAPIDOS.length - 1);
    }

    private int yCaja() {
        return y + 13 + RAPIDO + 8;
    }

    /** Cuánto suben o bajan los botones de más y menos: de uno en uno al principio, luego de cinco en cinco. */
    private int paso(boolean subir) {
        return segundos < 10 || (segundos == 10 && !subir) ? 1 : 5;
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my) {
        int ahora = quedanAhora();
        if (ahora > 0) {
            PanelUi.rotulo(g, I18n.get("evento.nova3.cuenta.en_marcha"), x, y);
            Ui.redondo(g, x, y + 13, w, 66, 5, Ui.TARJETA);
            Ui.grande(g, String.valueOf((ahora + 19) / 20), x + w / 2, y + 23, 3, Ui.TEXTO);
            int bw = w - 16, lleno = Math.max(0, Math.min(bw, bw * ahora / Math.max(1, total)));
            Ui.redondo(g, x + 8, y + 55, bw, 4, 2, 0xFF3A444F);
            if (lleno > 1) Ui.redondo(g, x + 8, y + 55, lleno, 4, 2, Ui.TEXTO);
            Ui.centrado(g, I18n.get("evento.nova3.quedan", (ahora + 19) / 20), x + w / 2, y + 65, Ui.TEXTO2);
            Ui.texto(g, Ui.cortar(I18n.get("evento.nova3.cuenta.ayuda"), w), x, y + 89, PanelUi.APAGADO);
            PanelUi.boton(g, x, yBoton(), w, BOTON, I18n.get("evento.nova3.parar"), Ui.TARJETA, Ui.ROJO, Ui.dentro(mx, my, x, yBoton(), w, BOTON));
            return;
        }
        segundos = Mth.clamp(segundos, CuentaAtras.MINIMO, maximo);
        PanelUi.rotulo(g, I18n.get("evento.nova3.cuenta.segundos"), x, y);
        String tope = I18n.get("evento.nova3.cuenta.maximo", maximo);
        Ui.texto(g, tope, x + w - Ui.ancho(tope), y, PanelUi.APAGADO);
        for (int i = 0; i < RAPIDOS.length; i++) {
            int bx = xRapido(i), bw = anchoRapido();
            boolean cabe = RAPIDOS[i] <= maximo, actual = RAPIDOS[i] == segundos;
            Ui.redondo(g, bx, y + 13, bw, RAPIDO, 3, actual ? PanelUi.ELEGIDO : cabe && Ui.dentro(mx, my, bx, y + 13, bw, RAPIDO) ? PanelUi.ENCIMA : Ui.TARJETA);
            if (actual) Ui.rect(g, bx + 5, y + 13 + RAPIDO - 2, bw - 10, 1, Ui.ACENTO);
            Ui.centrado(g, I18n.get("evento.nova3.cuenta.s", RAPIDOS[i]), bx + bw / 2, y + 13 + 5, !cabe ? PanelUi.APAGADO : actual ? Ui.TEXTO : Ui.TEXTO2);
        }
        // el número en grande, con menos y más a los lados
        int cy = yCaja();
        Ui.redondo(g, x, cy, w, CAJA, 5, Ui.TARJETA);
        Ui.grande(g, String.valueOf(segundos), x + w / 2, cy + 8, 3, Ui.TEXTO);
        Ui.centrado(g, I18n.get("evento.nova3.cuenta.unidad"), x + w / 2, cy + 34, Ui.TEXTO2);
        int by = cy + (CAJA - PASO) / 2;
        boolean menos = segundos > CuentaAtras.MINIMO, mas = segundos < maximo;
        Ui.redondo(g, x + 10, by, PASO, PASO, 4, menos && Ui.dentro(mx, my, x + 10, by, PASO, PASO) ? PanelUi.ELEGIDO : PanelUi.ENCIMA);
        Ui.glifo(g, Ui.G_MENOS, x + 10 + (PASO - 9) / 2, by + (PASO - 9) / 2, menos ? Ui.TEXTO : PanelUi.APAGADO);
        Ui.redondo(g, x + w - 10 - PASO, by, PASO, PASO, 4, mas && Ui.dentro(mx, my, x + w - 10 - PASO, by, PASO, PASO) ? PanelUi.ELEGIDO : PanelUi.ENCIMA);
        Ui.glifo(g, Ui.G_MAS, x + w - 10 - PASO + (PASO - 9) / 2, by + (PASO - 9) / 2, mas ? Ui.TEXTO : PanelUi.APAGADO);

        EventosCliente.Resultado r = EventosCliente.resultado(CuentaAtras.ID);
        boolean mal = r != null && !r.bien();
        Ui.texto(g, Ui.cortar(I18n.get(mal ? r.motivo() : "evento.nova3.cuenta.ayuda"), w), x, cy + CAJA + 8, mal ? Ui.ROJO : PanelUi.APAGADO);
        PanelUi.boton(g, x, yBoton(), w, BOTON, I18n.get("evento.nova3.cuenta.lanzar"), Ui.ACENTO, 0xFF0F1419, Ui.dentro(mx, my, x, yBoton(), w, BOTON));
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        if (quedanAhora() > 0) {
            if (!Ui.dentro(mx, my, x, yBoton(), w, BOTON)) return false;
            Ui.clic();
            EventosCliente.parar(CuentaAtras.ID);
            return true;
        }
        for (int i = 0; i < RAPIDOS.length; i++)
            if (RAPIDOS[i] <= maximo && Ui.dentro(mx, my, xRapido(i), y + 13, anchoRapido(), RAPIDO)) {
                Ui.clic();
                segundos = RAPIDOS[i];
                return true;
            }
        int by = yCaja() + (CAJA - PASO) / 2;
        if (Ui.dentro(mx, my, x + 10, by, PASO, PASO)) {
            if (segundos > CuentaAtras.MINIMO) Ui.clic();
            segundos(segundos - paso(false));
            return true;
        }
        if (Ui.dentro(mx, my, x + w - 10 - PASO, by, PASO, PASO)) {
            if (segundos < maximo) Ui.clic();
            segundos(segundos + paso(true));
            return true;
        }
        if (Ui.dentro(mx, my, x, yBoton(), w, BOTON)) {
            int cuantos = segundos;
            Ui.clic();
            EventosCliente.lanzar(CuentaAtras.ID, b -> b.writeVarInt(cuantos));
            return true;
        }
        return false;
    }
}
