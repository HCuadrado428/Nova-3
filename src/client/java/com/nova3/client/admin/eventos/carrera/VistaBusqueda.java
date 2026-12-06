package com.nova3.client.admin.eventos.carrera;

import com.nova3.admin.eventos.carrera.Busqueda;
import com.nova3.admin.eventos.carrera.Competicion;
import com.nova3.client.admin.PanelUi;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;

/**
 * La búsqueda del tesoro en el panel. «Preparar»: los cofres puestos (con dónde están), poner uno donde se mira,
 * quitar el más cercano o todos, cuánto dura y si sale «caliente / frío». En marcha: cuántos cofres se han encontrado,
 * quién, y una caja para mandar pistas a todos.
 */
public class VistaBusqueda extends VistaCompeticion {

    public static final EstadoCompeticion ESTADO = new EstadoCompeticion();
    private static final Formulario FORMULARIO = new Formulario();
    /** La pista que se está escribiendo. */
    private static String pista = "";

    private Button quitarUno, quitarTodos, ponerB;

    public VistaBusqueda() {
        super(Busqueda.ID, ESTADO, FORMULARIO);
    }

    public static void alEstado(FriendlyByteBuf b) {
        ESTADO.leer(b);
    }

    public static boolean enMarcha() {
        return ESTADO.enMarcha();
    }

    /** Pone un cofre donde mira este jugador (como el botón). */
    public static void poner() {
        accion("busqueda_poner", b -> {});
    }

    /** Escribe una pista y la manda (como la caja y su botón). */
    public static void mandarPista(String texto) {
        pista = texto;
        String t = texto.strip();
        if (t.isEmpty()) return;
        accion("busqueda_pista", b -> b.writeUtf(t));
        pista = "";
    }

    @Override
    protected void iniciarPreparar(int cy, int ch) {
        int abajo = cy + ch - 2 * BOTON - HUECO;
        listaMarcas(x, cy + 11, w, abajo - cy - 11 - HUECO, ESTADO.marcas, i -> I18n.get("evento.nova3.busqueda.cofre_n", i + 1));
        int tercio = (w - 2 * HUECO) / 3;
        ponerB = boton(x, abajo, tercio, Component.translatable("evento.nova3.busqueda.poner"), "evento.nova3.busqueda.poner_ayuda", b -> poner());
        quitarUno = boton(x + tercio + HUECO, abajo, tercio, Component.translatable("evento.nova3.busqueda.quitar_uno"), "evento.nova3.busqueda.quitar_uno_ayuda",
                b -> accion("busqueda_quitar", buf -> buf.writeBoolean(false)));
        quitarTodos = boton(x + 2 * (tercio + HUECO), abajo, w - 2 * (tercio + HUECO), Component.translatable("evento.nova3.busqueda.quitar_todos"), null,
                b -> accion("busqueda_quitar", buf -> buf.writeBoolean(true)));
        int mitad = (w - HUECO) / 2, fila = abajo + BOTON + HUECO;
        botonMinutos(x, fila, mitad);
        botonOpcion(x + mitad + HUECO, fila, w - mitad - HUECO, "evento.nova3.busqueda.caliente");
    }

    @Override
    protected void dibujarPreparar(GuiGraphics g, int cy, int ch) {
        int n = ESTADO.cuantas(Competicion.COFRE);
        g.drawString(PanelUi.letra(), I18n.get("evento.nova3.busqueda.cofres", n, Busqueda.MAX_COFRES), x, cy, PanelUi.GRIS);
        if (n == 0) PanelUi.centrado(g, I18n.get("evento.nova3.busqueda.sin_cofres_aun"), x + w / 2, cy + 22, w, PanelUi.APAGADO);
        if (ponerB != null) ponerB.active = n < Busqueda.MAX_COFRES;
        if (quitarUno != null) quitarUno.active = n > 0;
        if (quitarTodos != null) quitarTodos.active = n > 0;
    }

    @Override
    protected void iniciarEnMarcha() {
        int enviar = Math.min(90, w / 3), by = y + h - 14 - BOTON;
        EditBox caja = anadir(new EditBox(PanelUi.letra(), x + 1, by + 1, w - enviar - HUECO - 2, BOTON - 2, Component.translatable("evento.nova3.busqueda.pista")));
        caja.setMaxLength(Busqueda.MAX_PISTA);
        caja.setValue(pista);
        caja.setHint(Component.translatable("evento.nova3.busqueda.pista_hint").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        caja.setResponder(t -> pista = t);
        boton(x + w - enviar, by, enviar, Component.translatable("evento.nova3.busqueda.mandar"), null, b -> {
            mandarPista(pista);
            rehacer();
        });
    }

    @Override
    protected boolean preparada() {
        return ESTADO.cuantas(Competicion.COFRE) > 0;
    }

    @Override
    protected String ayuda() {
        return I18n.get("evento.nova3.busqueda.ayuda");
    }

    @Override
    protected String lineaEnMarcha() {
        long hechos = ESTADO.marcas.stream().filter(EstadoCompeticion.Marca::hecho).count();
        return I18n.get("evento.nova3.busqueda.encontrados", hechos, ESTADO.marcas.size());
    }

    @Override
    protected int barraColor() {
        return 4;
    }
}
