package com.nova3.client.movil.minegram;

import com.nova3.client.banco.BancoUi;
import com.nova3.client.movil.Vista;
import com.nova3.client.movil.ui.Ui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** Editar mi presentación (la frase de mi perfil). */
public class VistaBio extends Vista {

    private static final int CAJA_Y = ARRIBA + 22, CAJA_H = 58, BOTON_Y = CAJA_Y + CAJA_H + 8, BOTON_H = 18;

    private final CajaTexto caja;

    public VistaBio(String antes) {
        caja = new CajaTexto(MinegramCliente.maxBio, I18n.get("movil.nova3.minegram.bio_pista"));
        caja.campo.poner(antes);
    }

    @Override
    public Component titulo() {
        return Component.translatable("movil.nova3.minegram.bio");
    }

    @Override
    public void alAbrir() {
        caja.campo.foco = true;
    }

    @Override
    public void tic() {
        caja.tic();
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my, float parcial) {
        Ui.mini(g, I18n.get("movil.nova3.minegram.bio_ayuda"), 7, ARRIBA + 9, Ui.TEXTO2);
        caja.dibujar(g, 6, CAJA_Y, W - 12, CAJA_H);
        boolean encima = Ui.dentro(mx, my, 6, BOTON_Y, W - 12, BOTON_H);
        BancoUi.boton(g, 6, BOTON_Y, W - 12, BOTON_H, I18n.get("movil.nova3.minegram.guardar"),
                encima ? BancoUi.aclarar(MinegramUi.ROSA) : MinegramUi.ROSA, Ui.BLANCO);
    }

    private void guardar() {
        MinegramCliente.ponerBio(caja.texto().strip());
        movil.atras();
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        if (Ui.dentro(mx, my, 6, BOTON_Y, W - 12, BOTON_H)) {
            Ui.clic();
            guardar();
            return true;
        }
        caja.campo.foco = Ui.dentro(mx, my, 6, CAJA_Y, W - 12, CAJA_H);
        return true;
    }

    @Override
    public boolean tecla(int codigo, int escaneo, int modificadores) {
        if (!caja.campo.foco) return false;
        if (codigo == GLFW.GLFW_KEY_ENTER || codigo == GLFW.GLFW_KEY_KP_ENTER) {
            guardar();
            return true;
        }
        return caja.campo.tecla(codigo);
    }

    @Override
    public boolean letra(char letra, int modificadores) {
        return caja.campo.letra(letra);
    }

    @Override
    public boolean escribiendo() {
        return caja.campo.foco;
    }
}
