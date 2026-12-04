package com.nova3.client.movil.ui;

import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.glfw.GLFW;

/**
 * Una caja para escribir una línea de texto dentro del móvil (un mensaje, un nombre). Se escribe siempre al final;
 * admite borrar, pegar (Ctrl+V) y vaciar. La vista le pasa las teclas y las letras mientras tiene el foco.
 */
public class CampoTexto {

    private final int maximo;
    private final String pista;
    private String texto = "";
    public boolean foco;
    private int tics;

    /**
     * @param maximo cuántas letras caben
     * @param pista  lo que se ve en gris cuando está vacía
     */
    public CampoTexto(int maximo, String pista) {
        this.maximo = maximo;
        this.pista = pista;
    }

    public String texto() {
        return texto;
    }

    public void poner(String nuevo) {
        texto = nuevo.length() > maximo ? nuevo.substring(0, maximo) : nuevo;
    }

    public void tic() {
        tics++;
    }

    public void dibujar(GuiGraphics g, int x, int y, int w, int h) {
        Ui.redondo(g, x, y, w, h, Math.min(6, h / 2), foco ? 0xFF2B3540 : Ui.TARJETA);
        int ty = y + (h - 8) / 2, hueco = w - 12;
        if (texto.isEmpty() && !foco) {
            Ui.texto(g, Ui.cortar(pista, hueco), x + 6, ty, Ui.TEXTO2);
            return;
        }
        // si no cabe, se ve el final (lo que se está escribiendo)
        String visible = texto;
        while (Ui.ancho(visible) > hueco - 2 && !visible.isEmpty()) visible = visible.substring(1);
        Ui.texto(g, visible, x + 6, ty, Ui.TEXTO);
        if (foco && tics / 6 % 2 == 0) Ui.rect(g, x + 6 + Ui.ancho(visible), ty - 1, 1, 10, Ui.TEXTO);
    }

    /** @return si la letra era para la caja */
    public boolean letra(char c) {
        if (!foco) return false;
        if (SharedConstants.isAllowedChatCharacter(c) && texto.length() < maximo) texto += c;
        return true;
    }

    /** @return si la tecla era para la caja (Intro no lo es: lo decide la vista) */
    public boolean tecla(int codigo) {
        if (!foco) return false;
        if (codigo == GLFW.GLFW_KEY_BACKSPACE) {
            if (!texto.isEmpty()) texto = texto.substring(0, Screen.hasControlDown() ? 0 : texto.length() - 1);
            return true;
        }
        if (Screen.isPaste(codigo)) {
            String pegado = SharedConstants.filterText(Minecraft.getInstance().keyboardHandler.getClipboard());
            poner(texto + pegado);
            return true;
        }
        // mientras se escribe, las teclas normales no hacen nada más (ni cierran el móvil)
        return codigo != GLFW.GLFW_KEY_ESCAPE && codigo != GLFW.GLFW_KEY_ENTER && codigo != GLFW.GLFW_KEY_KP_ENTER;
    }
}
