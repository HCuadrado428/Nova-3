package com.nova3.client.admin.eventos;

import com.nova3.admin.Etiquetas;
import com.nova3.admin.eventos.Pinata;
import com.nova3.client.admin.PanelUi;
import com.nova3.client.admin.VistaPanel;
import com.nova3.client.movil.ui.Ui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** La piñata en el panel: elegir a un jugador conectado y lanzarla; o, si hay una en marcha, cómo va y pararla. */
public class VistaPinata extends VistaPanel {

    private static final int FILA = 18, BOTON = 16;

    // lo último que ha contado el servidor
    private static boolean activa;
    private static int segundos = 60, tope = 80, quedan, soltadas, recibido;
    /** Los tics que faltaban para poder lanzar otra piñata cuando el servidor lo dijo, y cuándo lo dijo. */
    private static int espera, esperaRecibida;
    private static UUID objetivo;
    private static String nombre = "";

    private final PanelUi.Filas filas = new PanelUi.Filas();
    private UUID elegido;

    static void alEstado(FriendlyByteBuf b) {
        activa = b.readBoolean();
        segundos = b.readVarInt();
        tope = b.readVarInt();
        espera = b.readVarInt();
        esperaRecibida = EventosCliente.tics;
        if (!activa) return;
        objetivo = b.readUUID();
        nombre = b.readUtf();
        quedan = b.readVarInt();
        soltadas = b.readVarInt();
        recibido = EventosCliente.tics;
    }

    static boolean enMarcha() {
        return activa;
    }

    /** Los tics que le quedan a la piñata, descontando lo que ha pasado desde que el servidor lo dijo. */
    private static int quedanAhora() {
        return Math.max(0, quedan - (EventosCliente.tics - recibido));
    }

    /** Los tics que faltan para poder lanzar otra piñata (0: ya se puede). */
    private static int esperaAhora() {
        return Math.max(0, espera - (EventosCliente.tics - esperaRecibida));
    }

    /** Elige a ese jugador (como si se hiciera clic en su fila). */
    public void elegir(UUID jugador) {
        elegido = jugador;
    }

    /** Los conectados que este jugador ve en su lista: quien está en vanish no sale (no puede ser piñata). */
    private static List<PlayerInfo> conectados() {
        ClientPacketListener c = Minecraft.getInstance().getConnection();
        List<PlayerInfo> l = new ArrayList<>();
        if (c == null) return l;
        for (PlayerInfo p : c.getListedOnlinePlayers())
            if (!Etiquetas.CLIENTE_VANISH.contains(p.getProfile().getId())) l.add(p);
        l.sort(Comparator.comparing(p -> p.getProfile().getName(), String.CASE_INSENSITIVE_ORDER));
        return l;
    }

    private int yBoton() {
        return y + h - BOTON;
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my) {
        if (activa) {
            dibujarEnMarcha(g, mx, my);
            return;
        }
        List<PlayerInfo> js = conectados();
        PanelUi.rotulo(g, Ui.cortar(I18n.get("evento.nova3.pinata.quien"), w), x, y);
        filas.colocar(x, y + 13, w, yBoton() - 18 - (y + 13), FILA, js.size());
        int encima = filas.filaEn(mx, my);
        boolean hayElegido = false;
        for (PlayerInfo p : js) hayElegido |= p.getProfile().getId().equals(elegido);
        filas.dibujar(g, () -> {
            for (int i = 0; i < js.size(); i++) {
                PlayerInfo p = js.get(i);
                int fy = filas.yDe(i);
                boolean suyo = p.getProfile().getId().equals(elegido);
                if (suyo || i == encima) Ui.redondo(g, x, fy, w - 4, FILA - 2, 3, suyo ? PanelUi.ELEGIDO : PanelUi.ENCIMA);
                Ui.circulo(g, x + 10, fy + 8, 4, suyo ? Ui.ACENTO : 0xFF3A444F);
                if (!suyo) Ui.circulo(g, x + 10, fy + 8, 3, i == encima ? PanelUi.ENCIMA : Ui.FONDO);
                Ui.texto(g, Ui.cortar(p.getProfile().getName(), w - 30), x + 20, fy + 4, Ui.TEXTO);
            }
        });
        // debajo de la lista: cuánto hay que esperar para la siguiente, por qué no se ha podido, o cuánto dura
        EventosCliente.Resultado r = EventosCliente.resultado(Pinata.ID);
        int faltan = esperaAhora();
        boolean mal = faltan == 0 && r != null && !r.bien(), puede = hayElegido && faltan == 0;
        String debajo = faltan > 0 ? I18n.get("evento.nova3.pinata.espera_quedan", (faltan + 19) / 20) : mal ? I18n.get(r.motivo())
                : I18n.get("evento.nova3.pinata.dura", segundos, tope);
        Ui.texto(g, Ui.cortar(debajo, w), x, yBoton() - 13, faltan > 0 ? Ui.AMARILLO : mal ? Ui.ROJO : PanelUi.APAGADO);
        PanelUi.boton(g, x, yBoton(), w, BOTON, I18n.get("evento.nova3.pinata.lanzar"), puede ? Ui.ACENTO : Ui.TARJETA,
                puede ? 0xFF0F1419 : PanelUi.APAGADO, puede && Ui.dentro(mx, my, x, yBoton(), w, BOTON));
    }

    private void dibujarEnMarcha(GuiGraphics g, int mx, int my) {
        int quedanAhora = quedanAhora(), total = Math.max(1, segundos * 20);
        Ui.redondo(g, x, y, w, 66, 5, Ui.TARJETA);
        Ui.circulo(g, x + 11, y + 11, 3, Ui.ACENTO);
        Ui.texto(g, I18n.get("evento.nova3.pinata.en_marcha"), x + 19, y + 7, Ui.ACENTO);
        Ui.texto(g, Ui.cortar(nombre, w - 16), x + 8, y + 22, Ui.TEXTO);
        // la barra del tiempo que queda
        int bw = w - 16, lleno = Math.max(0, Math.min(bw, bw * quedanAhora / total));
        Ui.redondo(g, x + 8, y + 37, bw, 4, 2, 0xFF3A444F);
        if (lleno > 1) Ui.redondo(g, x + 8, y + 37, lleno, 4, 2, 0xFFFF6FA5);
        String tiempo = I18n.get("evento.nova3.quedan", (quedanAhora + 19) / 20), chuches = I18n.get("evento.nova3.pinata.chuches", soltadas, tope);
        Ui.texto(g, tiempo, x + 8, y + 48, Ui.TEXTO2);
        Ui.texto(g, chuches, x + w - 8 - Ui.ancho(chuches), y + 48, Ui.TEXTO2);

        int ty = y + 66 + 10;
        for (int i = 1; i <= 3; i++) {
            Ui.circulo(g, x + 4, ty + 4, 1, Ui.TEXTO2);
            Ui.texto(g, Ui.cortar(I18n.get("evento.nova3.pinata.ayuda" + i), w - 12), x + 11, ty, Ui.TEXTO2);
            ty += 12;
        }
        PanelUi.boton(g, x, yBoton(), w, BOTON, I18n.get("evento.nova3.parar"), Ui.TARJETA, Ui.ROJO, Ui.dentro(mx, my, x, yBoton(), w, BOTON));
    }

    @Override
    public boolean clic(double mx, double my, int boton) {
        if (activa) {
            if (!Ui.dentro(mx, my, x, yBoton(), w, BOTON)) return false;
            Ui.clic();
            EventosCliente.parar(Pinata.ID);
            return true;
        }
        List<PlayerInfo> js = conectados();
        int i = filas.filaEn(mx, my);
        if (i >= 0 && i < js.size()) {
            Ui.clic();
            elegido = js.get(i).getProfile().getId();
            return true;
        }
        if (Ui.dentro(mx, my, x, yBoton(), w, BOTON)) {
            // mientras dura la espera el botón está apagado (el servidor tampoco la lanzaría)
            if (esperaAhora() > 0) return true;
            UUID aQuien = elegido;
            for (PlayerInfo p : js)
                if (p.getProfile().getId().equals(aQuien)) {
                    Ui.clic();
                    EventosCliente.lanzar(Pinata.ID, b -> b.writeUUID(aQuien));
                }
            return true;
        }
        return false;
    }

    @Override
    public boolean rueda(double mx, double my, double cuanto) {
        return !activa && filas.rueda(mx, my, cuanto);
    }
}
