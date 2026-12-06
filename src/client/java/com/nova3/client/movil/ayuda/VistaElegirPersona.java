package com.nova3.client.movil.ayuda;

import com.nova3.client.movil.Vista;
import com.nova3.client.movil.chats.ChatsCliente;
import com.nova3.client.movil.chats.Gente;
import com.nova3.client.movil.ui.Lista;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.chats.Contacto;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.Consumer;

/** Elegir de la agenda a quién se reporta (con «Nadie» arriba, para quitarlo). */
public class VistaElegirPersona extends Vista {

    private final Consumer<String> elegir;
    private final Lista lista = new Lista();
    private List<Contacto> gente = List.of();

    public VistaElegirPersona(Consumer<String> elegir) {
        this.elegir = elegir;
    }

    @Override
    public Component titulo() {
        return Component.translatable("movil.nova3.ayuda.elegir_quien");
    }

    @Override
    public void alAbrir() {
        ChatsCliente.pedirAgenda();
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my, float parcial) {
        gente = ChatsCliente.agenda;
        int alto = H - ABAJO - ARRIBA;
        lista.colocar(0, ARRIBA, W, alto, (gente.size() + 1) * Gente.FILA + 2);
        boolean dentro = lista.dentro(mx, my);
        lista.dibujar(g, movil, () -> {
            int y = lista.origenY();
            if (dentro && my >= y && my < y + Gente.FILA) Ui.rect(g, 0, y, W, Gente.FILA, 0xFF171E26);
            Ui.boton(g, 15, y + Gente.FILA / 2, 8, 0xFF323B45, Ui.G_PERSONA, Ui.TEXTO2);
            Ui.texto(g, I18n.get("movil.nova3.ayuda.nadie"), 28, y + 8, Ui.TEXTO2);
            Ui.rect(g, 0, y + Gente.FILA - 1, W, 1, Ui.LINEA);
            y += Gente.FILA;
            for (Contacto c : gente) {
                if (y + Gente.FILA >= ARRIBA && y <= ARRIBA + alto)
                    Gente.fila(g, c.nombre(), false, "", Ui.TEXTO2, y, W - 34, dentro && my >= y && my < y + Gente.FILA);
                y += Gente.FILA;
            }
        });
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        if (!lista.dentro(mx, my)) return false;
        int i = (int) Math.floor((my - lista.origenY()) / Gente.FILA);
        if (i < 0 || i > gente.size()) return false;
        Ui.clic();
        elegir.accept(i == 0 ? "" : gente.get(i - 1).nombre());
        movil.atras();
        return true;
    }

    @Override
    public boolean rueda(double mx, double my, double cuanto) {
        return lista.rueda(mx, my, cuanto);
    }

    @Override
    public boolean arrastre(double mx, double my, int boton, double dx, double dy) {
        return lista.arrastre(mx, my, dy);
    }
}
