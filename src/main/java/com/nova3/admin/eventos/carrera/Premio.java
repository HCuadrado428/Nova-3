package com.nova3.admin.eventos.carrera;

import com.nova3.banco.Banco;
import com.nova3.config.Config;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * El premio de un puesto: unos cuantos objetos de la lista permitida y/o dinero del banco. Lo que manda el panel se
 * mira con {@link #validar} antes de aceptarlo: un objeto que no está en la lista, una cantidad o un dinero por encima
 * del tope no se cambian por otros, se rechaza el lanzamiento entero.
 */
public record Premio(Item objeto, int cantidad, long dinero) {

    public static final Premio NADA = new Premio(Items.AIR, 0, 0);

    static final String PERMITIDOS = "eventos.competir.premios", MAX_OBJETOS = "eventos.competir.max_objetos",
            MAX_DINERO = "eventos.competir.max_dinero", MIN_PARTICIPANTES = "eventos.competir.min_participantes_premio",
            MAX_DINERO_DIA = "eventos.competir.max_dinero_dia";
    /** El día de hoy (para el tope diario de dinero). Solo se cambia en las pruebas. */
    public static LongSupplier hoy = () -> LocalDate.now().toEpochDay();
    /** Los objetos que se pueden dar si no se dice otra cosa. */
    public static final String PERMITIDOS_BASE = "minecraft:diamond, minecraft:emerald, minecraft:gold_ingot, minecraft:iron_ingot, "
            + "minecraft:golden_apple, minecraft:cookie, minecraft:cake, minecraft:experience_bottle, minecraft:name_tag, minecraft:firework_rocket";
    /** Cuántos objetos caben en la lista y lo que mide como mucho un id que llega del panel. */
    public static final int MAX_LISTA = 32, MAX_ID = 64;

    static void alRegistrar() {
        Config.SERVIDOR.definirTexto(PERMITIDOS, PERMITIDOS_BASE, "Búsqueda y carrera: los objetos que se pueden dar de premio, separados por comas");
        Config.SERVIDOR.definirEntero(MAX_OBJETOS, 16, 1, 64, "Búsqueda y carrera: cuántos objetos se pueden dar como mucho a cada puesto");
        Config.SERVIDOR.definirEntero(MAX_DINERO, 1000, 0, 1_000_000, "Búsqueda y carrera: cuánto dinero del banco se puede dar como mucho a cada puesto (solo un op puede dar dinero)");
        Config.SERVIDOR.definirEntero(MIN_PARTICIPANTES, 3, 1, 100,
                "Búsqueda y carrera: con menos participantes que estos se juega, pero sin premios (para que no se los den entre dos)");
        Config.SERVIDOR.definirEntero(MAX_DINERO_DIA, 3000, 0, 10_000_000,
                "Búsqueda y carrera: cuánto dinero de premio puede repartir como mucho cada op al día, sumando todos sus eventos");
    }

    public static int minParticipantes() {
        return Config.SERVIDOR.entero(MIN_PARTICIPANTES);
    }

    public static int maxDineroDia() {
        return Config.SERVIDOR.entero(MAX_DINERO_DIA);
    }

    public boolean vacio() {
        return (objeto == Items.AIR || cantidad <= 0) && dinero <= 0;
    }

    public static int maxObjetos() {
        return Config.SERVIDOR.entero(MAX_OBJETOS);
    }

    public static int maxDinero() {
        return Config.SERVIDOR.entero(MAX_DINERO);
    }

    /** Los objetos de la lista de la configuración que existen (lo que no, se salta), sin repetir. */
    public static List<Item> permitidos() {
        List<Item> l = new ArrayList<>();
        for (String trozo : Config.SERVIDOR.texto(PERMITIDOS).split(",")) {
            ResourceLocation id = ResourceLocation.tryParse(trozo.strip());
            Item o = id == null ? Items.AIR : BuiltInRegistries.ITEM.getOptional(id).orElse(Items.AIR);
            if (o != Items.AIR && !l.contains(o) && l.size() < MAX_LISTA) l.add(o);
        }
        return l;
    }

    /**
     * Mira un premio tal como llega del panel.
     *
     * @param id el id del objeto ("" si no hay objeto)
     * @return null si vale; si no, la clave del motivo
     */
    public static String validar(String id, int cantidad, long dinero) {
        if (dinero < 0 || dinero > maxDinero()) return "evento.nova3.competir.premio_dinero";
        if (id.isEmpty()) return cantidad == 0 ? null : "evento.nova3.competir.premio_cantidad";
        ResourceLocation r = ResourceLocation.tryParse(id);
        Item o = r == null ? Items.AIR : BuiltInRegistries.ITEM.getOptional(r).orElse(Items.AIR);
        if (o == Items.AIR || !permitidos().contains(o)) return "evento.nova3.competir.premio_objeto";
        if (cantidad < 1 || cantidad > maxObjetos()) return "evento.nova3.competir.premio_cantidad";
        return null;
    }

    /** El premio ya validado con {@link #validar}. */
    public static Premio de(String id, int cantidad, long dinero) {
        if (id.isEmpty()) return new Premio(Items.AIR, 0, dinero);
        return new Premio(BuiltInRegistries.ITEM.get(new ResourceLocation(id)), cantidad, dinero);
    }

    /** Cómo se escribe en el registro: «3 minecraft:diamond y 100 de dinero», o «nada». */
    public String texto() {
        List<String> l = new ArrayList<>();
        if (objeto != Items.AIR && cantidad > 0) l.add(cantidad + " " + BuiltInRegistries.ITEM.getKey(objeto));
        if (dinero > 0) l.add(dinero + " de dinero");
        return l.isEmpty() ? "nada" : String.join(" y ", l);
    }

    /**
     * Se lo da a ese jugador: los objetos, al inventario (lo que no quepa, a sus pies) y el dinero, al banco, con quien
     * lanzó el evento como autor. Todo queda en el registro.
     *
     * @return el dinero que se ha ingresado de verdad (0 si no había o no se ha podido)
     */
    public long entregar(ServerPlayer j, String evento, int puesto, String autor) {
        if (vacio()) return 0;
        int quedan = objeto == Items.AIR ? 0 : cantidad;
        while (quedan > 0) {
            int n = Math.min(quedan, objeto.getMaxStackSize());
            ItemStack pila = new ItemStack(objeto, n);
            // «add» mete lo que quepa (y dice true aunque no quepa todo): lo que sobra se queda en la pila
            j.getInventory().add(pila);
            if (!pila.isEmpty()) j.drop(pila, false);
            quedan -= n;
        }
        boolean pagado = dinero <= 0 || Banco.mover(j.server, j.getUUID(), dinero, "Premio: " + evento + " " + puesto + "º", autor);
        Competicion.registro.accept("Evento: premio del " + puesto + "º puesto de " + evento + " para " + j.getGameProfile().getName()
                + ": " + texto() + " (lo lanzó " + autor + ")" + (pagado ? "" : ". El dinero NO se ha podido ingresar"));
        return pagado ? Math.max(0, dinero) : 0;
    }
}
