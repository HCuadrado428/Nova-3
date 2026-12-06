package com.nova3.client.admin.moderar;

import com.nova3.admin.moderar.Moderacion;
import com.nova3.admin.moderar.Moderar;
import com.nova3.client.admin.PanelUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * La sección Moderar: de quien se elige a la izquierda, tres cosas que ver con el botón de arriba.
 * <ul>
 *   <li><b>Acciones</b>: cómo está (conectado, congelado, silenciado y cuánto le queda), congelar o descongelar,
 *       silenciar (con la duración elegida) o quitarle el silencio; abajo, ir a él y traerlo.</li>
 *   <li><b>Inventario</b>: abajo, abrir su inventario o su cofre de ender de solo lectura (un cofre del juego que no se
 *       puede tocar); arriba, la lista de lo que lleva y, si se es op, quitar lo elegido.</li>
 *   <li><b>Historial</b>: quién le ha hecho qué y cuándo, por páginas.</li>
 * </ul>
 */
public class VistaModerar extends VistaModeracion {

    public static final int ACCIONES = 0, INVENTARIO = 1, HISTORIAL = 2;

    private int duracion;
    /** El objeto elegido en la lista del inventario: zona * 100 + hueco, o -1. */
    private int objeto = -1;
    private PanelUi.Lista lista;

    public VistaModerar() {
        super(Moderacion.MODERAR, "panel.nova3.moderar.modo.acciones", "panel.nova3.moderar.modo.inventario", "panel.nova3.moderar.modo.historial");
    }

    @Override
    protected void alElegir() {
        objeto = -1;
        ModeracionCliente.pedirEstado(seccion, elegido);
        if (modo == INVENTARIO) ModeracionCliente.accion(seccion, "pedir_inventario", b -> b.writeUUID(elegido));
        if (modo == HISTORIAL) pedirHistorial(Long.MAX_VALUE);
    }

    private void pedirHistorial(long antesDe) {
        ModeracionCliente.accion(seccion, "pedir_historial", b -> {
            b.writeUUID(elegido);
            b.writeLong(antesDe);
        });
    }

    /** Si este cliente es op (lo sabe porque el servidor le deja usar la sección Móvil, que es solo de op). */
    private static boolean soyOp() {
        return com.nova3.client.admin.PanelCliente.SECCIONES.contains(Moderacion.MOVILES);
    }

    @Override
    protected void iniciarDerecha(int dx, int dy, int dw, int dh) {
        PanelUi.Lista antes = lista;
        lista = null;
        if (modo == ACCIONES) iniciarAcciones(dx, dy, dw);
        else if (modo == INVENTARIO) iniciarInventario(dx, dy, dw, dh, antes);
        else iniciarHistorial(dx, dy, dw, dh, antes);
    }

    private void iniciarAcciones(int dx, int dy, int dw) {
        ModeracionCliente.Estado e = estado();
        int mitad = (dw - HUECO) / 2, fila = dy + 12;
        boolean congelado = e != null && e.congelado(), silenciado = e != null && e.silencioHasta() != 0;
        Button congelar = boton(dx, fila, dw, Component.translatable(congelado ? "panel.nova3.moderar.descongelar" : "panel.nova3.moderar.congelar"),
                "panel.nova3.moderar.congelar.ayuda", b -> ModeracionCliente.accion(seccion, "congelar", x -> {
                    x.writeUUID(elegido);
                    x.writeBoolean(!congelado);
                }));
        congelar.active = e != null;
        explicar(congelar, porQueNo(e, congelado, congelado && e.congeladoPorOp(), soyOp()));
        List<Integer> valores = new ArrayList<>();
        for (int i = 0; i < Moderacion.DURACIONES.length; i++) valores.add(i);
        CycleButton<Integer> dur = anadir(CycleButton.<Integer>builder(VistaModeracion::duracion).withValues(valores).withInitialValue(duracion)
                .displayOnlyValue().create(dx, fila + BOTON + HUECO, mitad, BOTON, Component.translatable("panel.nova3.moderar.duracion"),
                        (b, v) -> duracion = v));
        dur.active = e != null;
        String noSilencio = porQueNo(e, silenciado, silenciado && e.silencioPorOp(), soyOp());
        explicar(dur, silenciado ? "panel.nova3.moderar.porque.ya_silenciado" : noSilencio);
        Button silenciar = boton(dx + mitad + HUECO, fila + BOTON + HUECO, dw - mitad - HUECO,
                Component.translatable(silenciado ? "panel.nova3.moderar.quitar_silencio" : "panel.nova3.moderar.silenciar"),
                "panel.nova3.moderar.silenciar.ayuda", b -> ModeracionCliente.accion(seccion, "silenciar", x -> {
                    x.writeUUID(elegido);
                    x.writeVarInt(silenciado ? -1 : duracion);
                }));
        silenciar.active = e != null;
        explicar(silenciar, noSilencio);

        boolean conectado = e != null && e.conectado();
        botonPie(0, 2, Component.translatable("panel.nova3.moderar.ir"), b -> ModeracionCliente.accion(seccion, "ir", x -> x.writeUUID(elegido))).active = conectado;
        botonPie(1, 2, Component.translatable("panel.nova3.moderar.traer"), b -> ModeracionCliente.accion(seccion, "traer", x -> x.writeUUID(elegido))).active = conectado;
    }

    private void iniciarInventario(int dx, int dy, int dw, int dh, PanelUi.Lista antes) {
        boolean listo = elegido.equals(ModeracionCliente.inventarioDe) && ModeracionCliente.inventarioPuede;
        boolean op = soyOp();
        int n = op ? 3 : 2;
        botonPie(0, n, Component.translatable("panel.nova3.moderar.ver_inventario"), b -> ver(false)).active = listo;
        botonPie(1, n, Component.translatable("panel.nova3.moderar.ver_ender"), b -> ver(true)).active = listo;
        if (op) {
            ModeracionCliente.Objeto o = elObjeto();
            botonPie(2, 3, Component.translatable("panel.nova3.moderar.quitar"), b -> quitar()).active = listo && o != null;
        }
        if (!listo) return;
        lista = anadir(new PanelUi.Lista(dx, dy, dw, dh, 18));
        List<PanelUi.Fila> filas = new ArrayList<>();
        for (ModeracionCliente.Objeto o : ModeracionCliente.OBJETOS) {
            int clave = o.zona() * 100 + o.hueco();
            String donde = donde(o.zona(), o.hueco());
            filas.add(new PanelUi.Fila(clave, Component.literal(o.nombre()), (g, fx, fy, fw, fh, mx, my, encima) -> {
                if (o.item() != null) g.renderItem(new ItemStack(o.item()), fx + 2, fy + 1);
                int ad = PanelUi.letra().width(donde) + 6;
                PanelUi.texto(g, o.cuantos() + " × " + o.nombre(), fx + 22, fy + 5, fw - 26 - ad, PanelUi.BLANCO);
                PanelUi.derecha(g, donde, fx + fw - 3, fy + 5, PanelUi.APAGADO);
            }, op ? (mx, my, fx, fy, fw) -> {
                objeto = clave;
                rehacer();
            } : null));
        }
        lista.poner(filas, objeto < 0 ? null : objeto);
        lista.seguir(antes);
    }

    /** Elige un objeto de la lista del inventario (como si se pulsara su fila). */
    public void elegirObjeto(int zona, int hueco) {
        objeto = zona * 100 + hueco;
        rehacer();
    }

    /** Dónde lleva algo: en la barra (y en qué hueco), la mochila, la armadura, la mano izquierda o el cofre de ender. */
    static String donde(int zona, int hueco) {
        if (zona == Moderar.ENDER) return I18n.get("panel.nova3.moderar.en_ender");
        if (hueco < 9) return I18n.get("panel.nova3.moderar.en_barra", hueco + 1);
        if (hueco < 36) return I18n.get("panel.nova3.moderar.en_mochila");
        if (hueco == 40) return I18n.get("panel.nova3.moderar.en_mano");
        return I18n.get("panel.nova3.moderar.en_armadura");
    }

    private ModeracionCliente.Objeto elObjeto() {
        for (ModeracionCliente.Objeto o : ModeracionCliente.OBJETOS)
            if (o.zona() * 100 + o.hueco() == objeto) return o;
        return null;
    }

    private void ver(boolean ender) {
        ModeracionCliente.accion(seccion, "ver", b -> {
            b.writeUUID(elegido);
            b.writeBoolean(ender);
        });
    }

    private void quitar() {
        ModeracionCliente.Objeto o = elObjeto();
        if (o == null) return;
        objeto = -1;
        ModeracionCliente.accion(seccion, "quitar", b -> {
            b.writeUUID(elegido);
            b.writeVarInt(o.zona());
            b.writeVarInt(o.hueco());
            b.writeUtf(o.id());
            b.writeVarInt(o.cuantos());
        });
    }

    private void iniciarHistorial(int dx, int dy, int dw, int dh, PanelUi.Lista antes) {
        boolean listo = elegido.equals(ModeracionCliente.historialDe);
        Button mas = botonPie(0, 1, Component.translatable("panel.nova3.moderar.anteriores"), b -> {
            List<ModeracionCliente.Linea> l = ModeracionCliente.HISTORIAL;
            if (!l.isEmpty()) pedirHistorial(l.get(l.size() - 1).n());
        });
        mas.active = listo && ModeracionCliente.historialMas;
        if (!listo) return;
        lista = anadir(new PanelUi.Lista(dx, dy, dw, dh, 22));
        List<PanelUi.Fila> filas = new ArrayList<>();
        for (ModeracionCliente.Linea l : ModeracionCliente.HISTORIAL)
            filas.add(new PanelUi.Fila(l.n(), Component.literal(que(l)), (g, fx, fy, fw, fh, mx, my, encima) ->
                    dosRenglones(g, fx, fy, fw, l.autor(), cuando(l.cuando()), que(l), PanelUi.BLANCO), null));
        lista.poner(filas, null);
        lista.seguir(antes);
    }

    @Override
    protected void dibujarDerecha(GuiGraphics g, int dx, int dy, int dw, int dh, int mx, int my) {
        ModeracionCliente.Estado e = estado();
        if (modo == ACCIONES) {
            if (e == null) {
                PanelUi.texto(g, I18n.get("panel.nova3.moderar.cargando"), dx, dy, dw, PanelUi.APAGADO);
                return;
            }
            List<String> partes = new ArrayList<>();
            partes.add(I18n.get(e.conectado() ? "panel.nova3.moderar.conectado" : "panel.nova3.moderar.desconectado"));
            if (e.op()) partes.add(I18n.get("panel.nova3.moderar.es_op"));
            if (e.congelado()) partes.add(I18n.get("panel.nova3.moderar.esta_congelado"));
            if (e.silencioHasta() != 0) partes.add(I18n.get("panel.nova3.moderar.esta_silenciado", queda(e.silencioHasta())));
            int color = e.congelado() || e.silencioHasta() != 0 ? PanelUi.AMARILLO : e.conectado() ? PanelUi.VERDE : PanelUi.GRIS;
            PanelUi.texto(g, String.join(" · ", partes), dx, dy, dw, color);
            // y, si algún botón está apagado, por qué (también al pasar el ratón por encima)
            String no = porQueNo(e, e.congelado(), e.congelado() && e.congeladoPorOp(), soyOp());
            if (no == null) no = porQueNo(e, e.silencioHasta() != 0, e.silencioHasta() != 0 && e.silencioPorOp(), soyOp());
            if (no != null) PanelUi.texto(g, I18n.get(no), dx, dy + 12 + 2 * (BOTON + HUECO) + 4, dw, PanelUi.GRIS);
            return;
        }
        if (modo == INVENTARIO) {
            if (!elegido.equals(ModeracionCliente.inventarioDe)) PanelUi.texto(g, I18n.get("panel.nova3.moderar.cargando"), dx, dy + 4, dw, PanelUi.APAGADO);
            else if (!ModeracionCliente.inventarioPuede) PanelUi.texto(g, I18n.get("panel.nova3.moderar.inventario_no"), dx, dy + 4, dw, PanelUi.GRIS);
            else if (ModeracionCliente.OBJETOS.isEmpty()) PanelUi.texto(g, I18n.get("panel.nova3.moderar.inventario_vacio"), dx, dy + 4, dw, PanelUi.GRIS);
            return;
        }
        if (elegido.equals(ModeracionCliente.historialDe) && ModeracionCliente.HISTORIAL.isEmpty())
            PanelUi.texto(g, I18n.get("panel.nova3.moderar.historial_vacio"), dx, dy + 4, dw, PanelUi.GRIS);
    }
}
