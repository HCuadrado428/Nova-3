package com.nova3.client.admin.eventos;

import com.nova3.admin.eventos.CuentaAtras;
import com.nova3.client.admin.PanelUi;
import com.nova3.client.admin.VistaPanel;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * «Cuenta atrás» en el panel: se eligen los segundos con botones del juego (rápidos, y menos y más) y se lanza; o, si
 * hay una en marcha, cuánto queda y pararla.
 */
public class VistaCuentaAtras extends VistaPanel {

    /** Los segundos de los botones rápidos. */
    private static final int[] RAPIDOS = {5, 10, 30, 60, 120};

    // lo último que ha contado el servidor
    private static int maximo = 300, quedan, total, recibido;

    private int segundos = 10;
    private final Button[] rapidos = new Button[RAPIDOS.length];
    private Button menos, mas;
    private boolean montadaEnMarcha;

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

    /** Cuánto suben o bajan los botones de más y menos: de uno en uno al principio, luego de cinco en cinco. */
    private int paso(boolean subir) {
        return segundos < 10 || (segundos == 10 && !subir) ? 1 : 5;
    }

    private int yNumero() {
        return y + 14 + BOTON + 10;
    }

    @Override
    protected void iniciar() {
        montadaEnMarcha = enMarcha();
        menos = mas = null;
        if (montadaEnMarcha) {
            botonPie(0, 1, Component.translatable("evento.nova3.parar"), b -> EventosCliente.parar(CuentaAtras.ID));
            return;
        }
        int ancho = (w - HUECO * (RAPIDOS.length - 1)) / RAPIDOS.length;
        for (int i = 0; i < RAPIDOS.length; i++) {
            int cuantos = RAPIDOS[i];
            rapidos[i] = boton(x + i * (ancho + HUECO), y + 12, i == RAPIDOS.length - 1 ? w - i * (ancho + HUECO) : ancho,
                    Component.translatable("evento.nova3.cuenta.s", cuantos), null, b -> segundos = cuantos);
        }
        // menos y más, a los lados del número
        int cx = x + w / 2;
        menos = boton(cx - 70, yNumero() + 4, BOTON, Component.literal("-"), null, b -> segundos(segundos - paso(false)));
        mas = boton(cx + 70 - BOTON, yNumero() + 4, BOTON, Component.literal("+"), null, b -> segundos(segundos + paso(true)));
        botonPie(0, 1, Component.translatable("evento.nova3.cuenta.lanzar"), b -> {
            int cuantos = segundos;
            EventosCliente.lanzar(CuentaAtras.ID, buf -> buf.writeVarInt(cuantos));
        });
    }

    @Override
    public void tic() {
        if (enMarcha() != montadaEnMarcha) rehacer();
    }

    /** Un número en grande (al triple), centrado. */
    private static void grande(GuiGraphics g, String s, int cx, int y, int color) {
        g.pose().pushPose();
        g.pose().translate(cx, y, 0.0F);
        g.pose().scale(3.0F, 3.0F, 1.0F);
        g.drawCenteredString(PanelUi.letra(), s, 0, 0, color);
        g.pose().popPose();
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my) {
        int ahora = quedanAhora();
        if (montadaEnMarcha) {
            PanelUi.texto(g, I18n.get("evento.nova3.cuenta.en_marcha"), x, y + 2, w, PanelUi.VERDE);
            grande(g, String.valueOf((ahora + 19) / 20), x + w / 2, y + 22, PanelUi.BLANCO);
            int ancho = Math.min(182, w);
            PanelUi.barra(g, x + (w - ancho) / 2, y + 56, ancho, (float) ahora / Math.max(1, total), PanelUi.BARRA_BLANCA);
            PanelUi.centrado(g, I18n.get("evento.nova3.quedan", (ahora + 19) / 20), x + w / 2, y + 66, w, PanelUi.GRIS);
            PanelUi.centrado(g, I18n.get("evento.nova3.cuenta.ayuda"), x + w / 2, y + 88, w, PanelUi.APAGADO);
            return;
        }
        segundos = Mth.clamp(segundos, CuentaAtras.MINIMO, maximo);
        for (int i = 0; i < RAPIDOS.length; i++)
            if (rapidos[i] != null) rapidos[i].active = RAPIDOS[i] <= maximo && RAPIDOS[i] != segundos;
        if (menos != null) menos.active = segundos > CuentaAtras.MINIMO;
        if (mas != null) mas.active = segundos < maximo;

        g.drawString(PanelUi.letra(), I18n.get("evento.nova3.cuenta.segundos"), x, y + 1, PanelUi.GRIS);
        PanelUi.derecha(g, I18n.get("evento.nova3.cuenta.maximo", maximo), x + w, y + 1, PanelUi.APAGADO);
        grande(g, String.valueOf(segundos), x + w / 2, yNumero(), PanelUi.BLANCO);
        PanelUi.centrado(g, I18n.get("evento.nova3.cuenta.unidad"), x + w / 2, yNumero() + 30, w, PanelUi.GRIS);

        EventosCliente.Resultado r = EventosCliente.resultado(CuentaAtras.ID);
        boolean mal = r != null && !r.bien();
        PanelUi.centrado(g, I18n.get(mal ? r.motivo() : "evento.nova3.cuenta.ayuda"), x + w / 2, y + h - 10, w, mal ? PanelUi.ROJO : PanelUi.APAGADO);
    }
}
