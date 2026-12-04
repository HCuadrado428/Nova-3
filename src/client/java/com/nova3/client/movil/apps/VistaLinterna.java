package com.nova3.client.movil.apps;

import com.nova3.client.movil.MovilCliente;
import com.nova3.client.movil.Vista;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.linterna.Linterna;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

/** La app Linterna: un botón grande. La luz la pone el servidor (ver {@link Linterna}). */
public class VistaLinterna extends Vista {

    /** Si el servidor dice que la linterna de este jugador está encendida. */
    public static boolean encendida;

    private static final int BOTON_X = W / 2, BOTON_Y = 104, RADIO = 28;

    @Override
    public Component titulo() {
        return Component.translatable("movil.nova3.app.linterna");
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my, float parcial) {
        if (encendida) {
            Ui.circulo(g, BOTON_X, BOTON_Y, RADIO + 12, 0x18F5C84C);
            Ui.circulo(g, BOTON_X, BOTON_Y, RADIO + 6, 0x30F5C84C);
        }
        boolean encima = Ui.enCirculo(mx, my, BOTON_X, BOTON_Y, RADIO);
        Ui.circulo(g, BOTON_X, BOTON_Y, RADIO, encendida ? Ui.AMARILLO : encima ? 0xFF34404C : 0xFF2A333D);
        // el glifo, al doble de tamaño
        g.pose().pushPose();
        g.pose().translate(BOTON_X - 9, BOTON_Y - 9, 0);
        g.pose().scale(2, 2, 1);
        Ui.glifo(g, Ui.G_LINTERNA, 0, 0, encendida ? 0xFF3A2E05 : Ui.TEXTO);
        g.pose().popPose();

        Ui.centrado(g, I18n.get(encendida ? "movil.nova3.linterna.encendida" : "movil.nova3.linterna.apagada"),
                W / 2, BOTON_Y + RADIO + 18, encendida ? Ui.AMARILLO : Ui.TEXTO2);
        Ui.miniCentrado(g, I18n.get("movil.nova3.linterna.ayuda"), W / 2, BOTON_Y + RADIO + 38, Ui.TEXTO2);
        Ui.miniCentrado(g, I18n.get("movil.nova3.linterna.ayuda2"), W / 2, BOTON_Y + RADIO + 48, 0xFF59636D);
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        if (!Ui.enCirculo(mx, my, BOTON_X, BOTON_Y, RADIO + 4)) return false;
        Ui.clic();
        boolean quiero = !encendida;
        MovilCliente.accion(Linterna.APP.id(), "poner", b -> b.writeBoolean(quiero));
        return true;
    }
}
