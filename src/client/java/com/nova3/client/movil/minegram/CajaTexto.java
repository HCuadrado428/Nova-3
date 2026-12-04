package com.nova3.client.movil.minegram;

import com.nova3.client.movil.ui.CampoTexto;
import com.nova3.client.movil.ui.Ui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

/**
 * Una caja para escribir un texto de varias líneas (el pie de foto, la presentación): lo escrito se parte en líneas
 * y se ve entero (si no cabe, las últimas), con el contador de letras abajo a la derecha. Las teclas las lleva un
 * {@link CampoTexto} (borrar, pegar...).
 */
public final class CajaTexto {

    public final CampoTexto campo;
    private final int maximo;
    private final String pista;
    private int tics;

    public CajaTexto(int maximo, String pista) {
        this.campo = new CampoTexto(maximo, pista);
        this.maximo = maximo;
        this.pista = pista;
    }

    public String texto() {
        return campo.texto();
    }

    public void tic() {
        tics++;
        campo.tic();
    }

    public void dibujar(GuiGraphics g, int x, int y, int w, int h) {
        Ui.redondo(g, x, y, w, h, 5, campo.foco ? 0xFF222C36 : Ui.TARJETA);
        int lineas = (h - 14) / 9;
        String t = campo.texto();
        if (t.isEmpty() && !campo.foco) {
            for (FormattedCharSequence l : Ui.fuente().split(Component.literal(pista), w - 10)) {
                g.drawString(Ui.fuente(), l, x + 5, y + 5, Ui.TEXTO2, false);
                break;
            }
        } else {
            List<FormattedCharSequence> ls = Ui.fuente().split(Component.literal(t + "_"), w - 10);
            int desde = Math.max(0, ls.size() - lineas);
            int ly = y + 5;
            for (int i = desde; i < ls.size(); i++) {
                FormattedCharSequence l = ls.get(i);
                boolean ultima = i == ls.size() - 1;
                if (ultima) {
                    // la última lleva el cursor (el «_» del final), que parpadea
                    StringBuilder s = new StringBuilder();
                    l.accept((pos, estilo, cp) -> {
                        s.appendCodePoint(cp);
                        return true;
                    });
                    String sin = s.substring(0, Math.max(0, s.length() - 1));
                    Ui.texto(g, sin, x + 5, ly, Ui.TEXTO);
                    if (campo.foco && tics / 6 % 2 == 0) Ui.rect(g, x + 5 + Ui.ancho(sin), ly - 1, 1, 10, Ui.TEXTO);
                } else g.drawString(Ui.fuente(), l, x + 5, ly, Ui.TEXTO, false);
                ly += 9;
            }
        }
        String cuenta = t.length() + "/" + maximo;
        Ui.mini(g, cuenta, x + w - 5 - Ui.anchoMini(cuenta), y + h - 8, t.length() >= maximo ? MinegramUi.ROSA : Ui.TEXTO2);
    }
}
