package com.nova3.client.movil.llamadas;

import com.nova3.client.movil.MovilScreen;
import com.nova3.client.movil.chats.Gente;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.llamadas.EstadoLlamada;
import com.nova3.movil.llamadas.Llamadas;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;

/**
 * Lo que se ve de una llamada con el móvil cerrado: el cartel de llamada entrante arriba (con la tecla para cogerla o
 * rechazarla sin abrir el móvil), una pastilla con quién y cuánto lleva mientras se habla, y un momento el final.
 */
public final class AvisoLlamada {

    private AvisoLlamada() {}

    private static final int ANCHO = 172, ALTO = 40, FIN_MS = 2500;

    static void registrar() {
        HudRenderCallback.EVENT.register((g, parcial) -> dibujar(g));
    }

    /** El nombre de la tecla de coger y colgar, como sale en Controles. */
    static String tecla() {
        return LlamadasCliente.TECLA == null ? "K" : LlamadasCliente.TECLA.getTranslatedKeyMessage().getString().toUpperCase();
    }

    /** Qué dice el final de una llamada, por su motivo. */
    static String textoFin(int motivo) {
        return I18n.get(switch (motivo) {
            case Llamadas.FIN_RECHAZADA -> "movil.nova3.llamadas.fin.rechazada";
            case Llamadas.FIN_SIN_RESPUESTA -> "movil.nova3.llamadas.fin.sin_respuesta";
            case Llamadas.FIN_OCUPADO -> "movil.nova3.llamadas.fin.ocupado";
            case Llamadas.FIN_NO_DISPONIBLE -> "movil.nova3.llamadas.fin.no_disponible";
            case Llamadas.FIN_CORTADA -> "movil.nova3.llamadas.fin.cortada";
            case Llamadas.FIN_PERDIDA -> "movil.nova3.llamadas.fin.perdida";
            case Llamadas.FIN_ESPERA -> "movil.nova3.llamadas.fin.espera";
            case Llamadas.FIN_NO_PUEDES -> "movil.nova3.llamadas.fin.no_puedes";

            default -> "movil.nova3.llamadas.fin.colgada";
        });
    }

    private static void dibujar(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.screen instanceof MovilScreen) return;
        EstadoLlamada e = LlamadasCliente.estado;
        int x = (g.guiWidth() - ANCHO) / 2, y = 5;
        g.pose().pushPose();
        g.pose().translate(0, 0, 300);
        if (e != null && LlamadasCliente.entrante()) {
            // llamada entrante: el cartel grande, que late
            boolean late = (Util.getMillis() / 500L) % 2 == 0;
            Ui.redondo(g, x - 1, y - 1, ANCHO + 2, ALTO + 2, 8, late ? 0xFF35D07F : 0xFF2E3944);
            Ui.redondo(g, x, y, ANCHO, ALTO, 7, 0xFF151B22);
            Gente.avatar(g, e.nombre(), e.chat() >= 0, x + 15, y + 14, 9, false);
            Ui.texto(g, Ui.cortar(e.nombre(), ANCHO - 36), x + 30, y + 5, Ui.BLANCO);
            Ui.texto(g, Ui.cortar(I18n.get(e.video() ? "movil.nova3.llamadas.entrante_video" : "movil.nova3.llamadas.entrante"), ANCHO - 36),
                    x + 30, y + 15, Ui.TEXTO2);
            String ayuda = I18n.get("movil.nova3.llamadas.tecla_coger", tecla());
            Ui.texto(g, Ui.cortar(ayuda, ANCHO - 10), x + (ANCHO - Math.min(ANCHO - 10, Ui.ancho(ayuda))) / 2, y + 28, Ui.ACENTO);
        } else if (e != null) {
            // en una llamada: la pastilla
            String que = LlamadasCliente.enCurso() ? Llamadas.duracion(LlamadasCliente.duracion())
                    : I18n.get("movil.nova3.llamadas.llamando");
            String texto = Ui.cortar(e.nombre(), 70) + "  " + que + "  ·  " + I18n.get("movil.nova3.llamadas.tecla_colgar", tecla());
            int w = Ui.ancho(texto) + 22, px = (g.guiWidth() - w) / 2;
            Ui.redondo(g, px, y, w, 14, 7, 0xE0151B22);
            Ui.circulo(g, px + 8, y + 7, 3, LlamadasCliente.enCurso() ? Ui.ACENTO : Ui.AMARILLO);
            Ui.texto(g, texto, px + 15, y + 3, Ui.BLANCO);
        } else if (LlamadasCliente.finMotivo >= 0 && Util.getMillis() - LlamadasCliente.finEn < FIN_MS) {
            String texto = LlamadasCliente.finNombre + ": " + textoFin(LlamadasCliente.finMotivo);
            int w = Ui.ancho(texto) + 22, px = (g.guiWidth() - w) / 2;
            Ui.redondo(g, px, y, w, 14, 7, 0xE0151B22);
            Ui.circulo(g, px + 8, y + 7, 3, Ui.ROJO);
            Ui.texto(g, texto, px + 15, y + 3, Ui.BLANCO);
        }
        g.pose().popPose();
    }
}
