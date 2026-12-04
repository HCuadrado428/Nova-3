package com.nova3.client.movil.mapa;

import com.mojang.math.Axis;
import net.minecraft.client.gui.GuiGraphics;

/** La flecha de navegación (la tuya en el mapa y la del GPS en el HUD): un triángulo con muesca, girado. */
final class Flecha {

    private Flecha() {}

    /**
     * Dibuja la flecha con el centro en (cx, cy), apuntando hacia {@code grados} (0 = arriba, en el sentido de las
     * agujas del reloj). {@code tam} es la mitad de su largo; lleva un borde de {@code borde} del color {@code colorBorde}.
     */
    static void dibujar(GuiGraphics g, float cx, float cy, float grados, int tam, int color, int colorBorde) {
        g.pose().pushPose();
        g.pose().translate(cx, cy, 0);
        g.pose().mulPose(Axis.ZP.rotationDegrees(grados));
        forma(g, tam + 1, colorBorde);
        forma(g, tam, color);
        g.pose().popPose();
    }

    private static void forma(GuiGraphics g, int s, int color) {
        for (int y = -s; y < s; y++) {
            float t = (y + s + 0.5F) / (2F * s);
            int medio = Math.max(0, Math.round(t * s * 0.95F));
            int corte = t > 0.68F ? Math.round((t - 0.68F) / 0.32F * medio * 0.9F) : 0;
            if (corte <= 0) g.fill(-medio, y, medio + 1, y + 1, color);
            else {
                g.fill(-medio, y, -corte + 1, y + 1, color);
                g.fill(corte, y, medio + 1, y + 1, color);
            }
        }
    }
}
