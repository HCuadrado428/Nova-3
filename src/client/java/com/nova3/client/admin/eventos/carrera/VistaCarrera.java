package com.nova3.client.admin.eventos.carrera;

import com.nova3.admin.eventos.carrera.Carrera;
import com.nova3.admin.eventos.carrera.Competicion;
import com.nova3.client.admin.PanelUi;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;

/**
 * La carrera en el panel. «Preparar»: el recorrido (salida, puntos en orden y meta, con dónde están), marcar cada cosa
 * donde está uno ahora, borrarlo, cuánto dura y si se lleva a todos a la salida. En marcha: quién ha llegado y en
 * cuánto.
 */
public class VistaCarrera extends VistaCompeticion {

    public static final EstadoCompeticion ESTADO = new EstadoCompeticion();
    private static final Formulario FORMULARIO = new Formulario();

    private Button puntoB, borrarB;

    public VistaCarrera() {
        super(Carrera.ID, ESTADO, FORMULARIO);
    }

    public static void alEstado(FriendlyByteBuf b) {
        ESTADO.leer(b);
    }

    public static boolean enMarcha() {
        return ESTADO.enMarcha();
    }

    /** Marca la salida, un punto o la meta donde está este jugador (como los botones). */
    public static void marcar(int tipo) {
        accion("carrera_marcar", b -> b.writeVarInt(tipo));
    }

    @Override
    protected void iniciarPreparar(int cy, int ch) {
        int abajo = cy + ch - 2 * BOTON - HUECO;
        int[] puntos = {0};
        listaMarcas(x, cy + 11, w, abajo - cy - 11 - HUECO, ESTADO.marcas, i -> {
            int tipo = ESTADO.marcas.get(i).tipo();
            return tipo == Competicion.SALIDA ? I18n.get("evento.nova3.carrera.salida")
                    : tipo == Competicion.META ? I18n.get("evento.nova3.carrera.meta") : I18n.get("evento.nova3.carrera.punto_n", ++puntos[0]);
        });
        int cuarto = (w - 3 * HUECO) / 4;
        String[] claves = {"salida_aqui", "punto_aqui", "meta_aqui"};
        int[] tipos = {Competicion.SALIDA, Competicion.PUNTO, Competicion.META};
        for (int i = 0; i < 3; i++) {
            int tipo = tipos[i];
            Button b = boton(x + i * (cuarto + HUECO), abajo, cuarto, Component.translatable("evento.nova3.carrera." + claves[i]),
                    "evento.nova3.carrera." + claves[i] + "_ayuda", btn -> marcar(tipo));
            if (tipo == Competicion.PUNTO) puntoB = b;
        }
        borrarB = boton(x + 3 * (cuarto + HUECO), abajo, w - 3 * (cuarto + HUECO), Component.translatable("evento.nova3.carrera.borrar"), null,
                b -> accion("carrera_borrar", buf -> {}));
        int mitad = (w - HUECO) / 2, fila = abajo + BOTON + HUECO;
        botonMinutos(x, fila, mitad);
        botonOpcion(x + mitad + HUECO, fila, w - mitad - HUECO, "evento.nova3.carrera.llevar");
    }

    @Override
    protected void dibujarPreparar(GuiGraphics g, int cy, int ch) {
        int puntos = ESTADO.cuantas(Competicion.PUNTO);
        g.drawString(PanelUi.letra(), I18n.get("evento.nova3.carrera.recorrido", puntos, Carrera.MAX_PUNTOS), x, cy, PanelUi.GRIS);
        if (ESTADO.marcas.isEmpty()) PanelUi.centrado(g, I18n.get("evento.nova3.carrera.sin_ruta_aun"), x + w / 2, cy + 22, w, PanelUi.APAGADO);
        if (puntoB != null) puntoB.active = puntos < Carrera.MAX_PUNTOS;
        if (borrarB != null) borrarB.active = !ESTADO.marcas.isEmpty();
    }

    @Override
    protected boolean preparada() {
        return ESTADO.cuantas(Competicion.SALIDA) > 0 && ESTADO.cuantas(Competicion.META) > 0;
    }

    @Override
    protected String ayuda() {
        return I18n.get(preparada() ? "evento.nova3.carrera.ayuda" : "evento.nova3.carrera.falta");
    }

    @Override
    protected String lineaEnMarcha() {
        return I18n.get("evento.nova3.carrera.llegados", ESTADO.podio.size());
    }

    @Override
    protected int barraColor() {
        return 3;
    }
}
