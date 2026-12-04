package com.nova3.client.movil.apps;

import com.nova3.client.movil.MovilCliente;
import com.nova3.client.movil.Vista;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.apps.Reloj;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

/** La app Reloj: la hora del juego y la alarma. La alarma la guarda y la hace sonar el servidor. */
public class VistaReloj extends Vista {

    /** La hora que se propone al activar la alarma por primera vez: las 7:00. */
    private static final int POR_DEFECTO = 7 * 60;
    private static final int TARJETA_Y = 96, BOTONES_Y = TARJETA_Y + 58;
    private static final int[] PASOS = {-60, 60, -5, 5};
    private static final String[] ROTULOS = {"-1H", "+1H", "-5M", "+5M"};

    /** La última hora de alarma que se ha visto puesta, para recuperarla al volver a activarla. */
    private int ultima = POR_DEFECTO;

    @Override
    public Component titulo() {
        return Component.translatable("movil.nova3.app.reloj");
    }

    private static int alarma() {
        CompoundTag datos = MovilCliente.datos(Reloj.APP.id());
        return datos.contains("alarma") ? datos.getInt("alarma") : Reloj.SIN_ALARMA;
    }

    private static void pedir(int minuto) {
        MovilCliente.accion(Reloj.APP.id(), "alarma", b -> b.writeVarInt(minuto));
    }

    private static int botonX(int i) {
        return 12 + i * 28;
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my, float parcial) {
        ClientLevel l = Minecraft.getInstance().level;
        if (l != null) {
            Ui.grande(g, Reloj.hora(Reloj.minutoDelDia(l.getDayTime())), W / 2, 44, 3, Ui.TEXTO);
            Ui.centrado(g, I18n.get("movil.nova3.dia", l.getDayTime() / 24000L + 1), W / 2, 76, Ui.TEXTO2);
        }

        int a = alarma();
        boolean puesta = a >= 0;
        if (puesta) ultima = a;
        Ui.redondo(g, 8, TARJETA_Y, W - 16, 84, 5, Ui.TARJETA);
        Ui.glifo(g, Ui.G_ALARMA, 16, TARJETA_Y + 9, puesta ? Ui.ACENTO : Ui.TEXTO2);
        Ui.texto(g, I18n.get("movil.nova3.reloj.alarma"), 29, TARJETA_Y + 10, Ui.TEXTO);
        Ui.interruptor(g, W - 38, TARJETA_Y + 8, puesta);
        Ui.grande(g, Reloj.hora(ultima), W / 2, TARJETA_Y + 30, 2, puesta ? Ui.TEXTO : 0xFF59636D);
        for (int i = 0; i < PASOS.length; i++) {
            int x = botonX(i);
            boolean encima = puesta && Ui.dentro(mx, my, x, BOTONES_Y, 24, 16);
            Ui.redondo(g, x, BOTONES_Y, 24, 16, 4, encima ? 0xFF34404C : Ui.LINEA);
            Ui.miniCentrado(g, ROTULOS[i], x + 12, BOTONES_Y + 6, puesta ? Ui.TEXTO : 0xFF59636D);
        }
        Ui.miniCentrado(g, I18n.get("movil.nova3.reloj.alarma_ayuda"), W / 2, TARJETA_Y + 92, Ui.TEXTO2);
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        int a = alarma();
        if (Ui.dentro(mx, my, W - 42, TARJETA_Y + 4, 30, 20)) {
            Ui.clic();
            pedir(a >= 0 ? Reloj.SIN_ALARMA : ultima);
            return true;
        }
        if (a < 0) return false;
        for (int i = 0; i < PASOS.length; i++)
            if (Ui.dentro(mx, my, botonX(i), BOTONES_Y, 24, 16)) {
                Ui.clic();
                pedir(Math.floorMod(a + PASOS[i], 1440));
                return true;
            }
        return false;
    }
}
