package com.nova3.client.movil.ayuda;

import com.nova3.admin.reportes.Reporte;
import com.nova3.admin.reportes.Reportes;
import com.nova3.client.movil.MovilCliente;
import com.nova3.client.movil.Vista;
import com.nova3.client.movil.chats.Gente;
import com.nova3.client.movil.fotos.FotosCliente;
import com.nova3.client.movil.ui.CampoTexto;
import com.nova3.client.movil.ui.Ui;
import com.nova3.movil.chats.Agenda;
import com.nova3.movil.chats.Chats;
import com.nova3.movil.fotos.Fotos;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/**
 * Un reporte nuevo: el tipo (cuatro botones), a quién (escrito o elegido de la agenda; opcional), qué pasa (hasta 300
 * letras, en varios renglones), una foto de la galería si se quiere, y «Enviar». La posición la pone el servidor. Si el
 * servidor dice que no (un tope, un nombre que no existe...), se dice aquí mismo; si sí, se vuelve a mis reportes.
 */
public class VistaNuevoReporte extends Vista {

    private static final int CHIP_W = 58, CHIP_H = 13, CHIP_Y = ARRIBA + 10, QUIEN_Y = ARRIBA + 49, TEXTO_Y = ARRIBA + 76, TEXTO_H = 54,
            FOTO_Y = TEXTO_Y + TEXTO_H + 4, AVISO_Y = FOTO_Y + 18, ENVIAR_Y = H - ABAJO - 15;
    /** Los renglones que caben en la caja del texto. */
    private static final int RENGLONES = 5;
    private static final int G_FOTO = 17;

    private int tipo = Reporte.JUGADOR;
    private final CampoTexto quien = new CampoTexto(Reportes.MAX_NOMBRE, I18n.get("movil.nova3.ayuda.quien_pista"));
    private final CampoTexto texto = new CampoTexto(Reportes.MAX_TEXTO, "");
    private String foto = "";
    /** El error que se enseña (clave de idioma), o "". */
    private String error = "";
    private boolean esperando;
    private int respuestasAntes, tics;

    @Override
    public Component titulo() {
        return Component.translatable("movil.nova3.ayuda.nuevo");
    }

    // ------------------------------------------------------------------ lo que se puede hacer desde fuera (y las pruebas)

    public void tipo(int t) {
        tipo = t;
    }

    public void quien(String nombre) {
        quien.poner(nombre);
    }

    public void escribir(String t) {
        texto.poner(t);
    }

    public void foto(String id) {
        foto = id;
    }

    /** Lo manda al servidor. */
    public void enviar() {
        if (esperando) return;
        if (texto.texto().isBlank()) {
            error = "movil.nova3.ayuda.error.texto";
            return;
        }
        error = "";
        esperando = true;
        respuestasAntes = AyudaCliente.respuestas;
        int t = tipo;
        String q = quien.texto().strip(), x = texto.texto(), f = foto;
        MovilCliente.accion(Reportes.APP.id(), "crear", b -> {
            b.writeVarInt(t);
            b.writeUtf(q);
            b.writeUtf(x);
            b.writeUtf(f);
        });
    }

    @Override
    public void tic() {
        tics++;
        quien.tic();
        texto.tic();
        if (esperando && AyudaCliente.respuestas != respuestasAntes) {
            esperando = false;
            if (AyudaCliente.error.isEmpty()) movil.atras();
            else error = AyudaCliente.error;
        }
    }

    private static boolean fotosActivas() {
        return MovilCliente.APPS_ACTIVAS.contains(Fotos.APP.id());
    }

    private static boolean agendaActiva() {
        return MovilCliente.APPS_ACTIVAS.contains(Agenda.APP.id()) || MovilCliente.APPS_ACTIVAS.contains(Chats.APP.id());
    }

    private static int chipX(int i) {
        return 6 + (i % 2) * (CHIP_W + 4);
    }

    private static int chipY(int i) {
        return CHIP_Y + (i / 2) * (CHIP_H + 3);
    }

    // ------------------------------------------------------------------ dibujar

    @Override
    public void dibujar(GuiGraphics g, int mx, int my, float parcial) {
        Ui.mini(g, I18n.get("movil.nova3.ayuda.tipo"), 6, ARRIBA + 3, Ui.TEXTO2);
        for (int i = 0; i < Reporte.TIPOS; i++) {
            int x = chipX(i), y = chipY(i);
            boolean elegido = i == tipo, encima = Ui.dentro(mx, my, x, y, CHIP_W, CHIP_H);
            Ui.redondo(g, x, y, CHIP_W, CHIP_H, 4, elegido ? Ui.ACENTO : encima ? 0xFF2B3540 : Ui.TARJETA);
            String nombre = I18n.get("reportes.nova3.tipo." + i);
            Ui.centrado(g, Ui.cortar(nombre, CHIP_W - 4), x + CHIP_W / 2, y + 3, elegido ? Ui.BLANCO : Ui.TEXTO);
        }

        Ui.mini(g, I18n.get("movil.nova3.ayuda.quien"), 6, QUIEN_Y - 7, Ui.TEXTO2);
        boolean agenda = agendaActiva();
        quien.dibujar(g, 6, QUIEN_Y, agenda ? W - 30 : W - 12, 15);
        if (agenda) {
            boolean encima = Ui.enCirculo(mx, my, W - 14, QUIEN_Y + 7, 7);
            Ui.boton(g, W - 14, QUIEN_Y + 7, 7, encima ? 0xFF3FE08D : Ui.ACENTO, Ui.G_PERSONA, Ui.BLANCO);
        }

        String cuenta = texto.texto().length() + "/" + Reportes.MAX_TEXTO;
        Ui.mini(g, I18n.get("movil.nova3.ayuda.que"), 6, TEXTO_Y - 7, Ui.TEXTO2);
        Ui.mini(g, cuenta, W - 6 - Ui.anchoMini(cuenta), TEXTO_Y - 7, texto.texto().length() >= Reportes.MAX_TEXTO ? Ui.ROJO : Ui.TEXTO2);
        dibujarTexto(g);

        dibujarFoto(g, mx, my);

        // el error, si lo hay; si no, que se manda también dónde está
        if (!error.isEmpty()) Gente.parrafo(g, Component.translatable(error), W / 2, AVISO_Y, W - 12, Ui.ROJO);
        else Gente.parrafo(g, Component.translatable("movil.nova3.ayuda.posicion"), W / 2, AVISO_Y, W - 12, Ui.TEXTO2);

        boolean listo = !esperando && !texto.texto().isBlank(), encima = Ui.dentro(mx, my, 6, ENVIAR_Y, W - 12, 15);
        Ui.redondo(g, 6, ENVIAR_Y, W - 12, 15, 5, !listo ? 0xFF2B3540 : encima ? 0xFF3FE08D : Ui.ACENTO);
        Ui.centrado(g, I18n.get(esperando ? "movil.nova3.ayuda.enviando" : "movil.nova3.ayuda.enviar"), W / 2, ENVIAR_Y + 4, listo ? Ui.BLANCO : Ui.TEXTO2);
    }

    /** La caja del texto, en varios renglones: si no cabe, se ven los últimos (lo que se está escribiendo). */
    private void dibujarTexto(GuiGraphics g) {
        Ui.redondo(g, 6, TEXTO_Y, W - 12, TEXTO_H, 5, texto.foco ? 0xFF2B3540 : Ui.TARJETA);
        int ancho = W - 12 - 10;
        if (texto.texto().isEmpty() && !texto.foco) {
            Gente.parrafo(g, Component.translatable("movil.nova3.ayuda.que_pista"), W / 2, TEXTO_Y + 6, ancho, Ui.TEXTO2);
            return;
        }
        // con un carácter de más al final, para saber dónde va el cursor aunque el texto acabe en espacio
        List<FormattedCharSequence> rs = Ui.fuente().split(Component.literal(texto.texto() + "_"), ancho);
        int desde = Math.max(0, rs.size() - RENGLONES), y = TEXTO_Y + 4;
        for (int i = desde; i < rs.size(); i++) {
            StringBuilder s = new StringBuilder();
            rs.get(i).accept((k, estilo, letra) -> {
                s.appendCodePoint(letra);
                return true;
            });
            String renglon = i == rs.size() - 1 ? s.substring(0, s.length() - 1) : s.toString();
            Ui.texto(g, renglon, 11, y, Ui.TEXTO);
            if (i == rs.size() - 1 && texto.foco && tics / 6 % 2 == 0) Ui.rect(g, 11 + Ui.ancho(renglon), y - 1, 1, 10, Ui.TEXTO);
            y += 10;
        }
    }

    private void dibujarFoto(GuiGraphics g, int mx, int my) {
        if (!foto.isEmpty()) {
            FotosCliente.Imagen im = FotosCliente.imagen(foto, FotosCliente.Forma.CUADRADO);
            if (im != null) im.llenar(g, 6, FOTO_Y, 14, 14);
            else Ui.rect(g, 6, FOTO_Y, 14, 14, Ui.TARJETA);
            boolean video = FotosCliente.GALERIA.values().stream().anyMatch(x -> x.id().equals(foto) && x.video());
            Ui.texto(g, Ui.cortar(I18n.get(video ? "movil.nova3.ayuda.video_puesto" : "movil.nova3.ayuda.foto_puesta"), W - 60), 24, FOTO_Y + 3, Ui.TEXTO);

            boolean encima = Ui.dentro(mx, my, W - 34, FOTO_Y, 28, 14);
            Ui.redondo(g, W - 34, FOTO_Y, 28, 14, 4, encima ? 0xFF4A2A2A : Ui.TARJETA);
            Ui.glifo(g, Ui.G_PAPELERA, W - 24, FOTO_Y + 2, Ui.ROJO);
            return;
        }
        if (!fotosActivas()) return;
        boolean encima = Ui.dentro(mx, my, 6, FOTO_Y, W - 12, 14);
        Ui.redondo(g, 6, FOTO_Y, W - 12, 14, 4, encima ? 0xFF2B3540 : Ui.TARJETA);
        Ui.glifo(g, G_FOTO, 12, FOTO_Y + 2, Ui.TEXTO2);
        Ui.texto(g, Ui.cortar(I18n.get("movil.nova3.ayuda.foto"), W - 40), 26, FOTO_Y + 3, Ui.TEXTO2);
    }

    // ------------------------------------------------------------------ tocar y escribir

    @Override
    public boolean clic(double mx, double my, int boton) {
        quien.foco = false;
        texto.foco = false;
        for (int i = 0; i < Reporte.TIPOS; i++)
            if (Ui.dentro(mx, my, chipX(i), chipY(i), CHIP_W, CHIP_H)) {
                Ui.clic();
                tipo = i;
                return true;
            }
        if (agendaActiva() && Ui.enCirculo(mx, my, W - 14, QUIEN_Y + 7, 7)) {
            Ui.clic();
            movil.abrir(new VistaElegirPersona(this::quien));
            return true;
        }
        if (Ui.dentro(mx, my, 6, QUIEN_Y, W - 12, 15)) {
            quien.foco = true;
            return true;
        }
        if (Ui.dentro(mx, my, 6, TEXTO_Y, W - 12, TEXTO_H)) {
            texto.foco = true;
            return true;
        }
        if (!foto.isEmpty() && Ui.dentro(mx, my, W - 34, FOTO_Y, 28, 14)) {
            Ui.clic();
            foto = "";
            return true;
        }
        if (foto.isEmpty() && fotosActivas() && Ui.dentro(mx, my, 6, FOTO_Y, W - 12, 14)) {
            Ui.clic();
            movil.abrir(new VistaElegirFoto(this::foto));
            return true;
        }
        if (Ui.dentro(mx, my, 6, ENVIAR_Y, W - 12, 15)) {
            Ui.clic();
            enviar();
            return true;
        }
        return false;
    }

    @Override
    public boolean letra(char letra, int modificadores) {
        return quien.letra(letra) || texto.letra(letra);
    }

    @Override
    public boolean tecla(int codigo, int escaneo, int modificadores) {
        if (codigo == GLFW.GLFW_KEY_TAB && (quien.foco || texto.foco)) {
            boolean q = quien.foco;
            quien.foco = !q;
            texto.foco = q;
            return true;
        }
        return quien.tecla(codigo) || texto.tecla(codigo);
    }

    @Override
    public boolean escribiendo() {
        return quien.foco || texto.foco;
    }
}
