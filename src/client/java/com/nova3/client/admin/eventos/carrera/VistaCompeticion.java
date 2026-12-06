package com.nova3.client.admin.eventos.carrera;

import com.nova3.admin.Panel;
import com.nova3.admin.eventos.carrera.Competicion;
import com.nova3.client.admin.PanelCliente;
import com.nova3.client.admin.PanelUi;
import com.nova3.client.admin.VistaPanel;
import com.nova3.client.admin.eventos.EventosCliente;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Lo que comparten las vistas de la búsqueda y de la carrera en el panel. Sin evento en marcha, dos pestañas:
 * «Preparar» (lo de cada una: cofres o recorrido, cuánto dura y su opción) y «Premios» (objeto, cantidad y dinero para
 * los tres primeros), y abajo el botón de empezar. En marcha: el tiempo, quién va ganando y el botón de parar.
 */
public abstract class VistaCompeticion extends VistaPanel {

    /** Los minutos que se pueden elegir (hasta el máximo del servidor). */
    private static final int[] MINUTOS = {2, 5, 10, 15, 20, 30, 45, 60};
    protected static final int FILA = 12;

    /** Lo que se está preparando: se queda aunque se cierre el panel. */
    protected static final class Formulario {
        int pestana, minutos = 10;
        boolean opcion = true;
        final String[] objetos = {"", "", ""}, cantidades = {"", "", ""}, dineros = {"", "", ""};
    }

    protected final String id;
    protected final EstadoCompeticion estado;
    protected final Formulario f;
    private Button empezar;
    private int montadoCon;

    protected VistaCompeticion(String id, EstadoCompeticion estado, Formulario f) {
        this.id = id;
        this.estado = estado;
        this.f = f;
    }

    /** Lo que se ve en «Preparar» entre las pestañas y la línea de abajo ({@code cy} a {@code cy + ch}). */
    protected abstract void iniciarPreparar(int cy, int ch);

    protected abstract void dibujarPreparar(GuiGraphics g, int cy, int ch);

    /** Lo que se ve con el evento en marcha, debajo del podio (la búsqueda pone ahí las pistas). */
    protected void iniciarEnMarcha() {}

    /** Si está todo preparado para empezar. */
    protected abstract boolean preparada();

    /** Lo que dice la línea de abajo si no hay nada más que decir. */
    protected abstract String ayuda();

    /** La línea de en marcha que es de cada una (cofres encontrados, llegados...). */
    protected abstract String lineaEnMarcha();

    /** Elige una pestaña (como el botón). */
    public void pestana(int cual) {
        f.pestana = cual;
        rehacer();
    }

    /** Pone el premio de ese puesto (como si se eligiera en la pestaña). */
    public void premio(int puesto, String objeto, int cantidad, long dinero) {
        f.objetos[puesto] = objeto;
        f.cantidades[puesto] = cantidad > 0 ? String.valueOf(cantidad) : "";
        f.dineros[puesto] = dinero > 0 ? String.valueOf(dinero) : "";
        rehacer();
    }

    /** Pide al servidor que la empiece con lo que hay en el formulario. */
    public void empezar() {
        int minutos = Math.min(f.minutos, estado.maxMinutos);
        boolean opcion = f.opcion;
        String[] objetos = f.objetos.clone();
        int[] cantidades = new int[3];
        long[] dineros = new long[3];
        for (int i = 0; i < 3; i++) {
            cantidades[i] = objetos[i].isEmpty() ? 0 : numero(f.cantidades[i], 1);
            dineros[i] = numero(f.dineros[i], 0);
        }
        EventosCliente.lanzar(id, b -> {
            b.writeVarInt(minutos);
            for (int i = 0; i < 3; i++) {
                b.writeUtf(objetos[i]);
                b.writeVarInt(cantidades[i]);
                b.writeVarLong(dineros[i]);
            }
            b.writeBoolean(opcion);
        });
    }

    private static int numero(String s, int siVacio) {
        if (s.isEmpty()) return siVacio;
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return siVacio;
        }
    }

    /** Pide una acción de esta sección al servidor (poner un cofre, marcar la salida...). */
    protected static void accion(String accion, java.util.function.Consumer<net.minecraft.network.FriendlyByteBuf> datos) {
        PanelCliente.accion(Panel.EVENTOS, accion, datos);
    }

    private int firma() {
        return Objects.hash(estado.fase, estado.marcas, estado.podio.size(), estado.permitidos, estado.maxMinutos);
    }

    @Override
    public boolean usaPie() {
        return true;
    }

    @Override
    protected void iniciar() {
        montadoCon = firma();
        empezar = null;
        if (estado.enMarcha()) {
            botonPie(0, 1, Component.translatable("evento.nova3.parar"), b -> EventosCliente.parar(id));
            iniciarEnMarcha();
            return;
        }
        int mitad = (w - HUECO) / 2;
        Button prep = boton(x, y, mitad, Component.translatable("evento.nova3.competir.preparar"), null, b -> pestana(0));
        Button prem = boton(x + mitad + HUECO, y, w - mitad - HUECO, Component.translatable("evento.nova3.competir.premios"), null, b -> pestana(1));
        prep.active = f.pestana != 0;
        prem.active = f.pestana != 1;
        int cy = y + BOTON + 6, ch = h - BOTON - 6 - 13;
        if (f.pestana == 0) iniciarPreparar(cy, ch);
        else iniciarPremios(cy);
        empezar = botonPie(0, 1, Component.translatable("evento.nova3." + id + ".lanzar"), b -> empezar());
    }

    /** Los minutos que se pueden elegir con el máximo que dice el servidor. */
    protected List<Integer> minutos() {
        List<Integer> l = new ArrayList<>();
        for (int m : MINUTOS)
            if (m <= estado.maxMinutos) l.add(m);
        if (l.isEmpty()) l.add(estado.maxMinutos);
        if (!l.contains(f.minutos)) f.minutos = l.get(Math.min(1, l.size() - 1));
        return l;
    }

    /** El botón de cuánto dura, en ese hueco. */
    protected void botonMinutos(int bx, int by, int bw) {
        anadir(CycleButton.<Integer>builder(m -> Component.translatable("evento.nova3.competir.min", m)).withValues(minutos())
                .withInitialValue(f.minutos).create(bx, by, bw, BOTON, Component.translatable("evento.nova3.competir.dura"), (b, v) -> f.minutos = v));
    }

    /** El interruptor de la opción de cada una, en ese hueco. */
    protected void botonOpcion(int bx, int by, int bw, String clave) {
        anadir(CycleButton.onOffBuilder(f.opcion).create(bx, by, bw, BOTON, Component.translatable(clave), (b, v) -> f.opcion = v));
    }

    // ------------------------------------------------------------------ premios

    private static Item objeto(String id) {
        ResourceLocation r = id.isEmpty() ? null : ResourceLocation.tryParse(id);
        return r == null ? Items.AIR : BuiltInRegistries.ITEM.getOptional(r).orElse(Items.AIR);
    }

    private int anchoPuesto() {
        return PanelUi.letra().width("3º") + 6;
    }

    private void iniciarPremios(int cy) {
        List<String> valores = new ArrayList<>();
        valores.add("");
        valores.addAll(estado.permitidos);
        int px = x + anchoPuesto(), cant = 30, dinero = 60, obj = w - anchoPuesto() - cant - dinero - 2 * HUECO;
        for (int i = 0; i < 3; i++) {
            int puesto = i, fy = cy + 11 + i * (BOTON + HUECO);
            if (!valores.contains(f.objetos[i])) f.objetos[i] = "";
            // un hueco a la izquierda para el icono del objeto
            anadir(CycleButton.<String>builder(v -> v.isEmpty() ? Component.translatable("evento.nova3.competir.sin_objeto")
                            : Component.literal("    ").append(objeto(v).getDescription()))
                    .withValues(valores).withInitialValue(f.objetos[i]).displayOnlyValue()
                    .create(px, fy, obj, BOTON, Component.translatable("evento.nova3.competir.objeto"), (b, v) -> {
                        f.objetos[puesto] = v;
                        if (!v.isEmpty() && f.cantidades[puesto].isEmpty()) f.cantidades[puesto] = "1";
                        rehacer();
                    }));
            EditBox c = anadir(new EditBox(PanelUi.letra(), px + obj + HUECO + 1, fy + 1, cant - 2, BOTON - 2, Component.translatable("evento.nova3.competir.cantidad")));
            c.setMaxLength(2);
            c.setFilter(t -> t.chars().allMatch(Character::isDigit));
            c.setValue(f.cantidades[i]);
            c.setResponder(t -> f.cantidades[puesto] = t);
            c.setEditable(!f.objetos[i].isEmpty());
            EditBox d = anadir(new EditBox(PanelUi.letra(), px + obj + cant + 2 * HUECO + 1, fy + 1, dinero - 2, BOTON - 2, Component.translatable("evento.nova3.competir.dinero")));
            d.setMaxLength(7);
            d.setFilter(t -> t.chars().allMatch(Character::isDigit));
            d.setValue(f.dineros[i]);
            d.setHint(Component.literal("0").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
            d.setResponder(t -> f.dineros[puesto] = t);
        }
    }

    private void dibujarPremios(GuiGraphics g, int cy) {
        int px = x + anchoPuesto(), cant = 30, dinero = 60, obj = w - anchoPuesto() - cant - dinero - 2 * HUECO;
        g.drawString(PanelUi.letra(), I18n.get("evento.nova3.competir.objeto"), px, cy, PanelUi.GRIS);
        g.drawString(PanelUi.letra(), I18n.get("evento.nova3.competir.cant"), px + obj + HUECO, cy, PanelUi.GRIS);
        g.drawString(PanelUi.letra(), I18n.get("evento.nova3.competir.dinero"), px + obj + cant + 2 * HUECO, cy, PanelUi.GRIS);
        for (int i = 0; i < 3; i++) {
            int fy = cy + 11 + i * (BOTON + HUECO);
            g.drawString(PanelUi.letra(), (i + 1) + "º", x, fy + 6, i == 0 ? PanelUi.DORADO : PanelUi.BLANCO);
        }
    }

    @Override
    public void dibujarEncima(GuiGraphics g, int mx, int my) {
        if (estado.enMarcha() || f.pestana != 1) return;
        int px = x + anchoPuesto(), cy = y + BOTON + 6;
        // el icono del objeto, encima de su botón
        for (int i = 0; i < 3; i++) {
            Item o = objeto(f.objetos[i]);
            if (o != Items.AIR) g.renderItem(new ItemStack(o), px + 3, cy + 11 + i * (BOTON + HUECO) + 2);
        }
    }

    // ------------------------------------------------------------------ dibujar

    @Override
    public void tic() {
        if (firma() != montadoCon) rehacer();
    }

    @Override
    public void dibujar(GuiGraphics g, int mx, int my) {
        if (estado.enMarcha()) {
            dibujarEnMarcha(g);
            return;
        }
        int cy = y + BOTON + 6, ch = h - BOTON - 6 - 13;
        if (f.pestana == 0) dibujarPreparar(g, cy, ch);
        else dibujarPremios(g, cy);

        int faltan = estado.esperaAhora();
        if (empezar != null) empezar.active = faltan == 0 && preparada();
        EventosCliente.Resultado r = EventosCliente.resultado(id);
        String debajo;
        int color;
        if (r != null && !r.bien()) {
            debajo = I18n.get(r.motivo());
            color = PanelUi.ROJO;
        } else if (faltan > 0) {
            debajo = I18n.get("evento.nova3.competir.espera_quedan", (faltan + 19) / 20);
            color = PanelUi.AMARILLO;
        } else if (f.pestana == 1) {
            debajo = I18n.get("evento.nova3.competir.topes", estado.maxObjetos, estado.maxDinero);
            color = PanelUi.APAGADO;
        } else {
            debajo = ayuda();
            color = PanelUi.APAGADO;
        }
        PanelUi.texto(g, debajo, x, y + h - 10, w, color);
    }

    private void dibujarEnMarcha(GuiGraphics g) {
        int cx = x + w / 2;
        boolean contando = estado.fase == Competicion.Fase.CUENTA;
        PanelUi.centrado(g, I18n.get(contando ? "evento.nova3.competir.empieza_ya" : "evento.nova3." + id + ".en_marcha"), cx, y + 2, w, PanelUi.VERDE);
        int quedan = estado.quedanAhora(), barra = Math.min(182, w), bx = cx - barra / 2;
        PanelUi.barra(g, bx, y + 16, barra, quedan / (float) Math.max(1, estado.total), barraColor());
        g.drawString(PanelUi.letra(), I18n.get("evento.nova3.competir.quedan", Competicion.tiempo(quedan)), bx, y + 25, PanelUi.GRIS);
        PanelUi.derecha(g, I18n.get("evento.nova3.competir.cuantos", estado.participantes, estado.fuera), bx + barra, y + 25, PanelUi.GRIS);
        PanelUi.centrado(g, lineaEnMarcha(), cx, y + 41, w, PanelUi.BLANCO);
        int py = y + 55;
        if (estado.podio.isEmpty()) PanelUi.centrado(g, I18n.get("evento.nova3.competir.nadie_aun"), cx, py, w, PanelUi.APAGADO);
        for (int i = 0; i < estado.podio.size(); i++) {
            EstadoCompeticion.Puesto p = estado.podio.get(i);
            PanelUi.centrado(g, I18n.get("evento.nova3.competir.puesto", i + 1, p.nombre(), Competicion.tiempo(p.tics())), cx, py + i * 11, w,
                    i == 0 ? PanelUi.DORADO : PanelUi.BLANCO);
        }
        EventosCliente.Resultado r = EventosCliente.resultado(id);
        if (r != null && !r.bien()) PanelUi.texto(g, I18n.get(r.motivo()), x, y + h - 10, w, PanelUi.ROJO);
    }

    /** El color de la barra de arriba en el panel: el mismo que ven todos en el juego. */
    protected abstract int barraColor();

    // ------------------------------------------------------------------ piezas para las listas

    /** Dónde está algo, dicho corto: «a 12 m» si está en esta dimensión, o el nombre de la dimensión. */
    protected static String donde(EstadoCompeticion.Marca m) {
        Minecraft mc = Minecraft.getInstance();
        String pos = m.pos().getX() + ", " + m.pos().getY() + ", " + m.pos().getZ();
        if (mc.player != null && mc.player.level().dimension().location().toString().equals(m.dimension()))
            return I18n.get("evento.nova3.competir.donde", pos, (int) Math.sqrt(mc.player.blockPosition().distSqr(m.pos())));
        ResourceLocation r = ResourceLocation.tryParse(m.dimension());
        return pos + " · " + (r == null ? m.dimension() : r.getPath());
    }

    /** Una lista de marcas (cofres o puntos del recorrido) con su nombre y dónde están. */
    protected void listaMarcas(int lx, int ly, int lw, int lh, List<EstadoCompeticion.Marca> marcas, java.util.function.IntFunction<String> nombre) {
        PanelUi.Lista lista = anadir(new PanelUi.Lista(lx, ly, lw, lh, FILA));
        List<PanelUi.Fila> filas = new ArrayList<>();
        for (int i = 0; i < marcas.size(); i++) {
            EstadoCompeticion.Marca m = marcas.get(i);
            String n = nombre.apply(i);
            filas.add(new PanelUi.Fila(i, Component.literal(n), (g, fx, fy, fw, fh, mx, my, encima) -> {
                int ancho = PanelUi.letra().width(n);
                g.drawString(PanelUi.letra(), n, fx + 2, fy + 2, color(m.tipo()));
                PanelUi.texto(g, donde(m), fx + 8 + ancho, fy + 2, fw - 12 - ancho, PanelUi.GRIS);
            }, null));
        }
        lista.poner(filas, null);
    }

    protected static int color(int tipo) {
        return switch (tipo) {
            case Competicion.SALIDA -> PanelUi.BLANCO;
            case Competicion.META -> PanelUi.VERDE;
            default -> PanelUi.DORADO;
        };
    }
}
