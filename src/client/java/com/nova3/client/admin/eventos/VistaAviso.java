package com.nova3.client.admin.eventos;

import com.nova3.admin.eventos.Aviso;
import com.nova3.client.admin.PanelUi;
import com.nova3.client.admin.VistaPanel;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** «Aviso a todos» en el panel: se escribe un texto corto en una caja del juego, se ve cómo va a salir y se manda. */
public class VistaAviso extends VistaPanel {

    private static final int MUESTRA = 50;

    private String texto = "";
    private EditBox caja;
    private Button enviarB;
    private boolean enfocar;
    /** El resultado que ya se ha visto, para vaciar la caja una sola vez cuando el aviso sale bien. */
    private EventosCliente.Resultado visto;

    /** Escribe ese texto en la caja. */
    public void poner(String nuevo) {
        texto = nuevo;
        if (caja != null) caja.setValue(nuevo);
        enfocar = true;
        rehacer();
    }

    private String limpio() {
        return texto.strip();
    }

    /** Manda el aviso (como el botón). */
    public void enviar() {
        String t = limpio();
        if (t.isEmpty()) return;
        EventosCliente.lanzar(Aviso.ID, b -> b.writeUtf(t));
    }

    @Override
    protected void iniciar() {
        boolean estaba = enfocar || caja != null && caja.isFocused();
        enfocar = false;
        caja = anadir(new EditBox(PanelUi.letra(), x + 1, y + 12, w - 2, BOTON - 2, Component.translatable("evento.nova3.aviso.texto")));
        caja.setMaxLength(Aviso.MAX_TEXTO);
        caja.setValue(texto);
        caja.setHint(Component.translatable("evento.nova3.aviso.pista"));
        caja.setResponder(t -> texto = t);
        if (estaba) enfocar(caja);
        enviarB = botonPie(0, 1, Component.translatable("evento.nova3.aviso.enviar"), b -> enviar());
    }

    @Override
    public void tic() {
        EventosCliente.Resultado r = EventosCliente.resultado(Aviso.ID);
        if (r != null && r != visto && r.bien()) {
            texto = "";
            if (caja != null) caja.setValue("");
        }
        visto = r;
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my) {
        String t = limpio();
        if (enviarB != null) enviarB.active = !t.isEmpty();
        g.drawString(PanelUi.letra(), I18n.get("evento.nova3.aviso.texto"), x, y + 1, PanelUi.GRIS);
        PanelUi.derecha(g, texto.length() + "/" + Aviso.MAX_TEXTO, x + w, y + 1, PanelUi.APAGADO);

        // cómo lo van a ver: corto, en grande; largo, debajo de «Aviso»
        boolean grande = t.length() <= Aviso.MAX_TITULO;
        int my0 = y + 12 + BOTON + 14;
        g.drawString(PanelUi.letra(), I18n.get("evento.nova3.aviso.asi"), x, my0 - 11, PanelUi.GRIS);
        g.fill(x, my0, x + w, my0 + MUESTRA, 0xA0000000);
        String arriba = t.isEmpty() ? I18n.get("evento.nova3.aviso.muestra") : grande ? t : I18n.get("evento.nova3.aviso.titulo"),
                abajo = grande ? I18n.get("evento.nova3.aviso.de_la_administracion") : t;
        g.pose().pushPose();
        g.pose().translate(x + w / 2.0F, my0 + 8, 0.0F);
        g.pose().scale(2.0F, 2.0F, 1.0F);
        g.drawCenteredString(PanelUi.letra(), PanelUi.cortar(arriba, (w - 10) / 2), 0, 0, t.isEmpty() ? 0x7F5500 : PanelUi.DORADO);
        g.pose().popPose();
        PanelUi.centrado(g, abajo, x + w / 2, my0 + 33, w - 10, grande ? PanelUi.GRIS : PanelUi.BLANCO);
        PanelUi.texto(g, I18n.get(grande ? "evento.nova3.aviso.en_grande" : "evento.nova3.aviso.debajo", Aviso.MAX_TITULO), x, my0 + MUESTRA + 5, w, PanelUi.APAGADO);

        EventosCliente.Resultado r = EventosCliente.resultado(Aviso.ID);
        if (r != null)
            PanelUi.texto(g, I18n.get(r.bien() ? "evento.nova3.aviso.enviado" : r.motivo()), x, y + h - 10, w, r.bien() ? PanelUi.VERDE : PanelUi.ROJO);
    }

    @Override
    public boolean tecla(int codigo) {
        if (caja != null && caja.isFocused() && (codigo == GLFW.GLFW_KEY_ENTER || codigo == GLFW.GLFW_KEY_KP_ENTER)) {
            enviar();
            return true;
        }
        return false;
    }
}
