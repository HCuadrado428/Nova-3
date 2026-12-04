package com.nova3.client.movil.minegram;

import com.nova3.client.movil.Vista;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.UUID;

/** El perfil de alguien en Minegram (o el mío, abierto desde una publicación), con su cuadrícula de publicaciones. */
public class VistaPerfil extends Vista {

    private final PanelPerfil panel;

    public VistaPerfil(UUID quien, String nombre) {
        panel = new PanelPerfil(quien, nombre);
    }

    public UUID quien() {
        return panel.quien;
    }

    @Override
    public Component titulo() {
        return Component.literal(panel.nombre());
    }

    @Override
    public void alAbrir() {
        panel.alAbrir();
    }

    @Override
    public void tic() {
        panel.tic();
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my, float parcial) {
        panel.dibujar(g, movil, ARRIBA, H - ABAJO, mx, my);
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        return panel.clic(movil, mx, my);
    }

    @Override
    public boolean rueda(double mx, double my, double cuanto) {
        return panel.rueda(mx, my, cuanto);
    }

    @Override
    public boolean arrastre(double mx, double my, int boton, double dx, double dy) {
        return panel.arrastre(mx, my, dy);
    }
}
