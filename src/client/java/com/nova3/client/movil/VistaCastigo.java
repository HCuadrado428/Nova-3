package com.nova3.client.movil;

import com.nova3.client.movil.ui.Ui;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;

/**
 * Lo único que enseña el móvil cuando un admin se lo ha quitado como castigo: un candado, que está retenido y cuánto le
 * queda. No hay apps a las que entrar (el servidor tampoco atendería nada); se cierra como siempre.
 */
public class VistaCastigo extends Vista {

    @Override
    public void dibujar(GuiGraphics g, int mx, int my, float parcial) {
        Ui.rect(g, 0, 0, W, H, Ui.FONDO);
        int cy = H / 2 - 30;
        Ui.circulo(g, W / 2, cy, 22, 0xFF2A333D);
        // un candado sencillo
        Ui.redondo(g, W / 2 - 9, cy - 2, 18, 13, 2, Ui.ROJO);
        Ui.rect(g, W / 2 - 6, cy - 10, 2, 8, Ui.ROJO);
        Ui.rect(g, W / 2 + 4, cy - 10, 2, 8, Ui.ROJO);
        Ui.rect(g, W / 2 - 6, cy - 12, 12, 2, Ui.ROJO);
        Ui.rect(g, W / 2 - 1, cy + 2, 2, 4, Ui.FONDO);
        Ui.centrado(g, I18n.get("movil.nova3.castigo.titulo"), W / 2, cy + 32, Ui.TEXTO);
        Ui.miniCentrado(g, I18n.get("movil.nova3.castigo.texto"), W / 2, cy + 46, Ui.TEXTO2);
        long hasta = MovilCliente.castigoHasta;
        String queda;
        if (hasta == Long.MAX_VALUE) queda = I18n.get("movil.nova3.castigo.hasta_devolver");
        else {
            long min = Math.max(1, (hasta - Util.getMillis() + 59_999L) / 60_000L);
            queda = min < 60 ? I18n.get("movil.nova3.castigo.min", min) : I18n.get("movil.nova3.castigo.h", (min + 59) / 60);
        }
        Ui.miniCentrado(g, queda, W / 2, cy + 58, Ui.AMARILLO);
    }
}
