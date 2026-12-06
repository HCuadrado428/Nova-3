package com.nova3.client.admin.eventos;

import com.nova3.admin.Etiquetas;
import com.nova3.admin.eventos.Pinata;
import com.nova3.client.admin.PanelUi;
import com.nova3.client.admin.VistaPanel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** La piñata en el panel: elegir a un jugador conectado en la lista y lanzarla; o, si hay una en marcha, cómo va y pararla. */
public class VistaPinata extends VistaPanel {

    private static final int FILA = 22, ROTULO = 14;

    // lo último que ha contado el servidor
    private static boolean activa;
    private static int segundos = 60, tope = 80, quedan, soltadas, recibido;
    /** Los tics que faltaban para poder lanzar otra piñata cuando el servidor lo dijo, y cuándo lo dijo. */
    private static int espera, esperaRecibida;
    private static UUID objetivo;
    private static String nombre = "";

    private PanelUi.Lista lista;
    private Button lanzar;
    private UUID elegido;
    /** Cómo estaba al montar: si cambia, se monta otra vez. */
    private boolean montadaActiva;
    private List<UUID> montados = List.of();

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
        rehacer();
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

    private static List<UUID> ids(List<PlayerInfo> js) {
        return js.stream().map(p -> p.getProfile().getId()).toList();
    }

    @Override
    protected void iniciar() {
        montadaActiva = activa;
        lanzar = null;
        if (activa) {
            botonPie(0, 1, Component.translatable("evento.nova3.parar"), b -> EventosCliente.parar(Pinata.ID));
            return;
        }
        List<PlayerInfo> js = conectados();
        montados = ids(js);
        PanelUi.Lista antes = lista;
        lista = anadir(new PanelUi.Lista(x, y + ROTULO, w, h - ROTULO - 16, FILA));
        List<PanelUi.Fila> filas = new ArrayList<>();
        for (PlayerInfo p : js) {
            UUID id = p.getProfile().getId();
            String n = p.getProfile().getName();
            filas.add(new PanelUi.Fila(id, Component.literal(n), (g, fx, fy, fw, fh, mx, my, encima) -> {
                PanelUi.cara(g, id, fx + 2, fy + 1, 16);
                PanelUi.texto(g, n, fx + 23, fy + 5, fw - 27, PanelUi.BLANCO);
            }, (mx, my, fx, fy, fw) -> elegido = id));
        }
        lista.poner(filas, elegido);
        lista.seguir(antes);
        lanzar = botonPie(0, 1, Component.translatable("evento.nova3.pinata.lanzar"), b -> {
            // mientras dura la espera el botón está apagado (el servidor tampoco la lanzaría)
            if (esperaAhora() > 0) return;
            UUID aQuien = elegido;
            for (PlayerInfo p : conectados())
                if (p.getProfile().getId().equals(aQuien)) EventosCliente.lanzar(Pinata.ID, buf -> buf.writeUUID(aQuien));
        });
    }

    @Override
    public void tic() {
        if (activa != montadaActiva || !activa && !ids(conectados()).equals(montados)) rehacer();
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my) {
        if (montadaActiva) {
            dibujarEnMarcha(g);
            return;
        }
        PanelUi.texto(g, I18n.get("evento.nova3.pinata.quien"), x, y + 2, w, PanelUi.BLANCO);
        boolean hayElegido = montados.contains(elegido);
        // debajo de la lista: cuánto hay que esperar para la siguiente, por qué no se ha podido, o cuánto dura
        EventosCliente.Resultado r = EventosCliente.resultado(Pinata.ID);
        int faltan = esperaAhora();
        boolean mal = faltan == 0 && r != null && !r.bien();
        if (lanzar != null) lanzar.active = hayElegido && faltan == 0;
        String debajo = faltan > 0 ? I18n.get("evento.nova3.pinata.espera_quedan", (faltan + 19) / 20) : mal ? I18n.get(r.motivo())
                : I18n.get("evento.nova3.pinata.dura", segundos, tope);
        PanelUi.texto(g, debajo, x, y + h - 10, w, faltan > 0 ? PanelUi.AMARILLO : mal ? PanelUi.ROJO : PanelUi.GRIS);
    }

    private void dibujarEnMarcha(GuiGraphics g) {
        int quedanAhora = quedanAhora(), total = Math.max(1, segundos * 20), cx = x + w / 2;
        PanelUi.centrado(g, I18n.get("evento.nova3.pinata.en_marcha"), cx, y + 2, w, PanelUi.VERDE);
        // quién es, con su cara, centrado
        String quien = PanelUi.cortar(nombre, w - 30);
        int ancho = 20 + PanelUi.letra().width(quien), qx = cx - ancho / 2;
        PanelUi.cara(g, objetivo, qx, y + 18, 16);
        g.drawString(PanelUi.letra(), quien, qx + 20, y + 22, PanelUi.BLANCO);
        // la barra rosa, como la que ven todos arriba
        int barra = Math.min(182, w), bx = cx - barra / 2;
        PanelUi.barra(g, bx, y + 44, barra, (float) quedanAhora / total, PanelUi.BARRA_ROSA);
        g.drawString(PanelUi.letra(), I18n.get("evento.nova3.quedan", (quedanAhora + 19) / 20), bx, y + 54, PanelUi.GRIS);
        PanelUi.derecha(g, I18n.get("evento.nova3.pinata.chuches", soltadas, tope), bx + barra, y + 54, PanelUi.GRIS);
        int ty = y + 78;
        for (int i = 1; i <= 3; i++) {
            PanelUi.centrado(g, I18n.get("evento.nova3.pinata.ayuda" + i), cx, ty, w, PanelUi.APAGADO);
            ty += 11;
        }
    }
}
