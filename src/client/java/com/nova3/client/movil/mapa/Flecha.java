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
        // a cuartos de píxel: los bordes inclinados salen finos aunque la flecha esté girada
        g.pose().scale(0.25F, 0.25F, 1F);
        forma(g, tam * 4 + 6, colorBorde);
        forma(g, tam * 4, color);
        g.pose().popPose();
    }

    /**
     * La forma, de tamaño {@code s}: la punta arriba (en -s), las dos esquinas de abajo en (±0,9s, 0,8s) y la muesca
     * con su vértice en (0, 0,35s).
     */
    private static void forma(GuiGraphics g, int s, int color) {
        int abajo = Math.round(s * 0.8F);
        for (int y = -s; y < abajo; y++) {
            float fy = y + 0.5F;
            int fuera = Math.round((fy + s) / (1.8F * s) * 0.9F * s);
            int corte = fy > 0.35F * s ? Math.round((fy - 0.35F * s) / (0.45F * s) * 0.9F * s) : -1;
            if (corte < 0) g.fill(-fuera, y, fuera, y + 1, color);
            else if (corte < fuera) {
                g.fill(-fuera, y, -corte, y + 1, color);
                g.fill(corte, y, fuera, y + 1, color);
            }
        }
    }
}
