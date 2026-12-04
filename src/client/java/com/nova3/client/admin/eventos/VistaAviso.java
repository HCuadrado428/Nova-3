package com.nova3.client.admin.eventos;

import com.nova3.admin.eventos.Aviso;
import com.nova3.client.admin.PanelUi;
import com.nova3.client.admin.VistaPanel;
import com.nova3.client.movil.ui.CampoTexto;
import com.nova3.client.movil.ui.Ui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import org.lwjgl.glfw.GLFW;

/** «Aviso a todos» en el panel: se escribe un texto corto, se ve cómo va a salir y se manda. */
public class VistaAviso extends VistaPanel {

    private static final int CAMPO = 16, BOTON = 16, MUESTRA = 52;
    private static final int DORADO = 0xFFFFAA00;

    private final CampoTexto campo = new CampoTexto(Aviso.MAX_TEXTO, I18n.get("evento.nova3.aviso.pista"));
    /** El resultado que ya se ha visto, para vaciar la caja una sola vez cuando el aviso sale bien. */
    private EventosCliente.Resultado visto;

    /** Escribe ese texto en la caja. */
    public void poner(String texto) {
        campo.poner(texto);
        campo.foco = true;
    }

    private String texto() {
        return campo.texto().strip();
    }

    private int yBoton() {
        return y + h - BOTON;
    }

    /** Manda el aviso (como el botón). */
    public void enviar() {
        String t = texto();
        if (t.isEmpty()) return;
        EventosCliente.lanzar(Aviso.ID, b -> b.writeUtf(t));
    }

    @Override
    public void tic() {
        campo.tic();
        EventosCliente.Resultado r = EventosCliente.resultado(Aviso.ID);
        if (r != null && r != visto && r.bien()) campo.poner("");
        visto = r;
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my) {
        String t = texto();
        PanelUi.rotulo(g, I18n.get("evento.nova3.aviso.texto"), x, y);
        String cuenta = campo.texto().length() + "/" + Aviso.MAX_TEXTO;
        Ui.texto(g, cuenta, x + w - Ui.ancho(cuenta), y, PanelUi.APAGADO);
        campo.dibujar(g, x, y + 11, w, CAMPO);

        // cómo lo van a ver: corto, en grande; largo, debajo de «Aviso»
        boolean grande = t.length() <= Aviso.MAX_TITULO;
        int my0 = y + 11 + CAMPO + 8 + 11;
        PanelUi.rotulo(g, I18n.get("evento.nova3.aviso.asi"), x, my0 - 11);
        Ui.redondo(g, x, my0, w, MUESTRA, 4, 0xFF090C10);
        String arriba = t.isEmpty() ? I18n.get("evento.nova3.aviso.muestra") : grande ? t : I18n.get("evento.nova3.aviso.titulo"),
                abajo = grande ? I18n.get("evento.nova3.aviso.de_la_administracion") : t;
        Ui.grande(g, arriba, x + w / 2, my0 + 11, 2, t.isEmpty() ? 0xFF5B4A1E : DORADO);
        Ui.centrado(g, Ui.cortar(abajo, w - 10), x + w / 2, my0 + 35, grande ? Ui.TEXTO2 : Ui.TEXTO);
        Ui.texto(g, Ui.cortar(I18n.get(grande ? "evento.nova3.aviso.en_grande" : "evento.nova3.aviso.debajo", Aviso.MAX_TITULO), w), x, my0 + MUESTRA + 6, PanelUi.APAGADO);

        EventosCliente.Resultado r = EventosCliente.resultado(Aviso.ID);
        if (r != null)
            Ui.texto(g, Ui.cortar(I18n.get(r.bien() ? "evento.nova3.aviso.enviado" : r.motivo()), w), x, yBoton() - 13, r.bien() ? Ui.ACENTO : Ui.ROJO);
        boolean puede = !t.isEmpty();
        PanelUi.boton(g, x, yBoton(), w, BOTON, I18n.get("evento.nova3.aviso.enviar"), puede ? Ui.ACENTO : Ui.TARJETA, puede ? 0xFF0F1419 : PanelUi.APAGADO,
                puede && Ui.dentro(mx, my, x, yBoton(), w, BOTON));
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        campo.foco = Ui.dentro(mx, my, x, y + 11, w, CAMPO);
        if (campo.foco) return true;
        if (Ui.dentro(mx, my, x, yBoton(), w, BOTON)) {
            if (!texto().isEmpty()) {
                Ui.clic();
                enviar();
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean tecla(int codigo) {
        if (!campo.foco) return false;
        if (codigo == GLFW.GLFW_KEY_ENTER || codigo == GLFW.GLFW_KEY_KP_ENTER) {
            enviar();
            return true;
        }
        if (codigo == GLFW.GLFW_KEY_ESCAPE) {
            campo.foco = false;
            return true;
        }
        return campo.tecla(codigo);
    }

    @Override
    public boolean letra(char letra) {
        return campo.letra(letra);
    }

    @Override
    public boolean escribiendo() {
        return campo.foco;
    }
}
