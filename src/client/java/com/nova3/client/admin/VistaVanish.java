package com.nova3.client.admin;

import com.nova3.admin.Etiquetas;
import com.nova3.admin.Panel;
import com.nova3.client.movil.ui.Ui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** La sección Vanish: el interruptor de uno mismo y quién está en vanish ahora. */
public class VistaVanish extends VistaPanel {

    private static final int TARJETA = 34;

    @Override
    public void dibujar(GuiGraphics g, int mx, int my) {
        boolean puesto = PanelCliente.yoEnVanish();
        boolean encima = Ui.dentro(mx, my, x, y, w, TARJETA);
        Ui.redondo(g, x, y, w, TARJETA, 5, encima ? PanelUi.ENCIMA : Ui.TARJETA);
        Ui.texto(g, I18n.get("panel.nova3.seccion.vanish"), x + 10, y + 7, Ui.TEXTO);
        Ui.texto(g, Ui.cortar(I18n.get(puesto ? "panel.nova3.vanish.activado" : "panel.nova3.vanish.desactivado"), w - 54), x + 10, y + 19,
                puesto ? Ui.ACENTO : Ui.TEXTO2);
        Ui.interruptor(g, x + w - 34, y + 11, puesto);

        int ty = y + TARJETA + 10;
        for (int i = 1; i <= 4; i++) {
            Ui.circulo(g, x + 4, ty + 4, 1, Ui.TEXTO2);
            Ui.texto(g, Ui.cortar(I18n.get("panel.nova3.vanish.ayuda" + i), w - 12), x + 11, ty, Ui.TEXTO2);
            ty += 12;
        }

        ty += 8;
        Ui.rect(g, x, ty - 5, w, 1, Ui.LINEA);
        PanelUi.rotulo(g, I18n.get("panel.nova3.vanish.ahora"), x, ty + 2);
        ty += 15;
        List<String> nombres = new ArrayList<>();
        for (UUID id : Etiquetas.CLIENTE_VANISH) {
            String nombre = PanelCliente.nombreDe(id);
            if (nombre != null) nombres.add(nombre);
        }
        nombres.sort(String.CASE_INSENSITIVE_ORDER);
        if (nombres.isEmpty()) {
            Ui.texto(g, I18n.get("panel.nova3.vanish.nadie"), x, ty, PanelUi.APAGADO);
            return;
        }
        // en columnas, lo que quepa
        int columna = 96, cx = x, cy = ty;
        for (String nombre : nombres) {
            if (cy + 10 > y + h) break;
            Ui.circulo(g, cx + 3, cy + 4, 2, Ui.ACENTO);
            Ui.texto(g, Ui.cortar(nombre, columna - 14), cx + 10, cy, Ui.TEXTO);
            cx += columna;
            if (cx + columna > x + w) {
                cx = x;
                cy += 12;
            }
        }
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        if (!Ui.dentro(mx, my, x, y, w, TARJETA)) return false;
        boolean poner = !PanelCliente.yoEnVanish();
        Ui.clic();
        PanelCliente.accion(Panel.VANISH, "poner", b -> b.writeBoolean(poner));
        return true;
    }
}
