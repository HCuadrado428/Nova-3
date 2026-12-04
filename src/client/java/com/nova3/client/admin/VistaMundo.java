package com.nova3.client.admin;

import com.nova3.admin.Mundo;
import com.nova3.admin.Panel;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.apps.Reloj;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.language.I18n;

/** La sección Mundo: botones para la hora y el clima. */
public class VistaMundo extends VistaPanel {

    private static final int BOTON = 34, HUECO = 6, CLIMAS = 3;
    /** El color del puntito de cada botón: el cielo a esa hora y con ese clima. */
    private static final int[] COLOR_HORA = {0xFFF5A35C, 0xFFF5C84C, 0xFFE0705A, 0xFF5B6BC8},
            COLOR_CLIMA = {0xFFF5C84C, 0xFF4EA4F6, 0xFF8B96A1};

    private int yHoras() {
        return y + 13;
    }

    private int yClimas() {
        return y + 13 + BOTON + 14 + 13;
    }

    private int ancho(int cuantos) {
        return (w - HUECO * (cuantos - 1)) / cuantos;
    }

    private int xDe(int i, int cuantos) {
        return x + i * (ancho(cuantos) + HUECO);
    }

    /** El clima que hace ahora, como lo cuentan los botones. */
    private static int climaAhora(ClientLevel l) {
        return l == null ? -1 : l.isThundering() ? Mundo.TORMENTA : l.isRaining() ? Mundo.LLUVIA : Mundo.DESPEJADO;
    }

    private void boton(GuiGraphics g, int bx, int by, int bw, String titulo, String debajo, int punto, boolean actual, boolean encima) {
        Ui.redondo(g, bx, by, bw, BOTON, 4, actual ? PanelUi.ELEGIDO : encima ? PanelUi.ENCIMA : Ui.TARJETA);
        if (actual) Ui.rect(g, bx + 6, by + BOTON - 2, bw - 12, 1, Ui.ACENTO);
        // el nombre arriba, a todo lo ancho; debajo, el puntito de color y la explicación
        Ui.texto(g, Ui.cortar(titulo, bw - 12), bx + 7, by + 7, Ui.TEXTO);
        Ui.circulo(g, bx + 10, by + 24, 3, punto);
        Ui.texto(g, Ui.cortar(debajo, bw - 24), bx + 18, by + 20, Ui.TEXTO2);
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my) {
        ClientLevel l = Minecraft.getInstance().level;
        String hora = l == null ? "" : Reloj.hora(Reloj.minutoDelDia(l.getDayTime()));
        PanelUi.rotulo(g, I18n.get("panel.nova3.mundo.hora"), x, y);
        String ahora = I18n.get("panel.nova3.mundo.ahora", hora);
        Ui.texto(g, ahora, x + w - Ui.ancho(ahora), y, PanelUi.APAGADO);
        int n = Mundo.HORAS.length;
        for (int i = 0; i < n; i++) {
            int bx = xDe(i, n);
            boton(g, bx, yHoras(), ancho(n), I18n.get("panel.nova3.mundo.hora" + i), Reloj.hora(Reloj.minutoDelDia(Mundo.HORAS[i])),
                    COLOR_HORA[i], false, Ui.dentro(mx, my, bx, yHoras(), ancho(n), BOTON));
        }

        int clima = climaAhora(l);
        PanelUi.rotulo(g, I18n.get("panel.nova3.mundo.clima"), x, yClimas() - 13);
        if (clima >= 0) {
            ahora = I18n.get("panel.nova3.mundo.ahora", I18n.get("panel.nova3.mundo.clima" + clima));
            Ui.texto(g, ahora, x + w - Ui.ancho(ahora), yClimas() - 13, PanelUi.APAGADO);
        }
        for (int i = 0; i < CLIMAS; i++) {
            int bx = xDe(i, CLIMAS);
            boton(g, bx, yClimas(), ancho(CLIMAS), I18n.get("panel.nova3.mundo.clima" + i), I18n.get("panel.nova3.mundo.clima" + i + ".ayuda"),
                    COLOR_CLIMA[i], i == clima, Ui.dentro(mx, my, bx, yClimas(), ancho(CLIMAS), BOTON));
        }
        Ui.texto(g, Ui.cortar(I18n.get("panel.nova3.mundo.nota"), w), x, yClimas() + BOTON + 10, PanelUi.APAGADO);
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        int n = Mundo.HORAS.length;
        for (int i = 0; i < n; i++)
            if (Ui.dentro(mx, my, xDe(i, n), yHoras(), ancho(n), BOTON)) {
                final int cual = i;
                Ui.clic();
                PanelCliente.accion(Panel.MUNDO, "hora", b -> b.writeVarInt(cual));
                return true;
            }
        for (int i = 0; i < CLIMAS; i++)
            if (Ui.dentro(mx, my, xDe(i, CLIMAS), yClimas(), ancho(CLIMAS), BOTON)) {
                final int cual = i;
                Ui.clic();
                PanelCliente.accion(Panel.MUNDO, "clima", b -> b.writeVarInt(cual));
                return true;
            }
        return false;
    }
}
