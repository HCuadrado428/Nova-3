package com.nova3.client.admin;

import com.nova3.admin.Etiquetas;
import com.nova3.admin.Panel;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** La sección Vanish, como una pantalla de opciones: el interruptor de uno mismo, qué hace y quién está en vanish ahora. */
public class VistaVanish extends VistaPanel {

    private static final int COLUMNA = 310, LINEA = 11, NOMBRE = 100;

    private CycleButton<Boolean> interruptor;

    private int cx() {
        return x + (w - columna()) / 2;
    }

    private int columna() {
        return Math.min(w, COLUMNA);
    }

    @Override
    protected void iniciar() {
        interruptor = anadir(CycleButton.onOffBuilder(PanelCliente.yoEnVanish())
                .withTooltip(si -> Tooltip.create(Component.translatable(si ? "panel.nova3.vanish.activado" : "panel.nova3.vanish.desactivado")))
                .create(cx(), y + 2, columna(), BOTON, Component.translatable("panel.nova3.seccion.vanish"),
                        (b, poner) -> PanelCliente.accion(Panel.VANISH, "poner", buf -> buf.writeBoolean(poner))));
    }

    @Override
    public void tic() {
        // lo que diga el servidor manda (también si se ha cambiado con un comando)
        boolean puesto = PanelCliente.yoEnVanish();
        if (interruptor != null && interruptor.getValue() != puesto) interruptor.setValue(puesto);
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my) {
        boolean puesto = PanelCliente.yoEnVanish();
        int cx = cx(), cw = columna(), ty = y + BOTON + 8;
        PanelUi.centrado(g, I18n.get(puesto ? "panel.nova3.vanish.activado" : "panel.nova3.vanish.desactivado"), x + w / 2, ty, w,
                puesto ? PanelUi.VERDE : PanelUi.GRIS);
        ty += LINEA + 6;
        for (int i = 1; i <= 4; i++) {
            PanelUi.texto(g, "- " + I18n.get("panel.nova3.vanish.ayuda" + i), cx, ty, cw, PanelUi.GRIS);
            ty += LINEA;
        }

        ty += 8;
        List<UUID> quienes = new ArrayList<>();
        for (UUID id : Etiquetas.CLIENTE_VANISH)
            if (PanelCliente.nombreDe(id) != null) quienes.add(id);
        quienes.sort((a, b) -> PanelCliente.nombreDe(a).compareToIgnoreCase(PanelCliente.nombreDe(b)));
        PanelUi.rotulo(g, new ItemStack(Items.ENDER_EYE), I18n.get("panel.nova3.vanish.ahora") + " (" + quienes.size() + ")", cx, ty, cw);
        ty += 14;
        if (quienes.isEmpty()) {
            PanelUi.texto(g, I18n.get("panel.nova3.vanish.nadie"), cx, ty, cw, PanelUi.APAGADO);
            return;
        }
        // en columnas, con su cara, lo que quepa
        int columnas = Math.max(1, cw / NOMBRE), i = 0;
        for (UUID id : quienes) {
            int fx = cx + (i % columnas) * NOMBRE, fy = ty + (i / columnas) * 12;
            if (fy + 10 > y + h) break;
            PanelUi.cara(g, id, fx, fy, 8);
            PanelUi.texto(g, PanelCliente.nombreDe(id), fx + 11, fy, NOMBRE - 14, PanelUi.BLANCO);
            i++;
        }
    }
}
