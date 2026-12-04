package com.nova3.client.movil.apps;

import com.nova3.Nova3;
import com.nova3.client.movil.MovilCliente;
import com.nova3.client.movil.Vista;
import com.nova3.client.movil.VistaInicio;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.apps.Ajustes;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

/** La app Ajustes: por ahora, elegir el fondo de pantalla. */
public class VistaAjustes extends Vista {

    private static final int MINI_W = 26, MINI_H = 45, MINI_Y = ARRIBA + 24;
    private static final String VERSION = FabricLoader.getInstance().getModContainer(Nova3.MODID)
            .map(m -> m.getMetadata().getVersion().getFriendlyString()).orElse("?");

    @Override
    public Component titulo() {
        return Component.translatable("movil.nova3.app.ajustes");
    }

    private static int miniX(int i) {
        return 8 + i * 30;
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my, float parcial) {
        Ui.texto(g, I18n.get("movil.nova3.ajustes.fondo"), 8, ARRIBA + 9, Ui.TEXTO2);
        int elegido = VistaInicio.fondoElegido();
        for (int i = 0; i < Ajustes.FONDOS; i++) {
            int x = miniX(i);
            boolean encima = Ui.dentro(mx, my, x, MINI_Y, MINI_W, MINI_H);
            if (i == elegido) Ui.redondo(g, x - 2, MINI_Y - 2, MINI_W + 4, MINI_H + 4, 3, Ui.ACENTO);
            else if (encima) Ui.redondo(g, x - 1, MINI_Y - 1, MINI_W + 2, MINI_H + 2, 2, Ui.TEXTO2);
            VistaInicio.dibujarFondo(g, i, x, MINI_Y, MINI_W, MINI_H);
        }
        Ui.miniCentrado(g, "NOVA 3 · " + VERSION, W / 2, H - ABAJO - 12, 0xFF59636D);
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        for (int i = 0; i < Ajustes.FONDOS; i++)
            if (Ui.dentro(mx, my, miniX(i) - 2, MINI_Y - 2, MINI_W + 4, MINI_H + 4)) {
                final int cual = i;
                Ui.clic();
                MovilCliente.accion(Ajustes.APP.id(), "fondo", b -> b.writeVarInt(cual));
                return true;
            }
        return false;
    }
}
