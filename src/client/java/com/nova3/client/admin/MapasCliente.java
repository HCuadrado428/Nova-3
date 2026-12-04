package com.nova3.client.admin;

import com.nova3.Nova3;
import com.nova3.admin.Etiquetas;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Quien está en vanish no sale en los minimapas de los demás (y se le sigue viendo en el mundo).
 *
 * <p>No hay una forma común a todos los minimapas, y Nova 3 no puede compilarse contra ellos. Lo que sí tienen todos
 * en común es que, para pintar a los jugadores cercanos, <b>le preguntan al juego</b>: qué entidades hay, quiénes son
 * los jugadores, si este es invisible, si está agachado. Así que aquí no se toca ningún minimapa: se cambia lo que el
 * juego responde <b>cuando quien pregunta es un minimapa</b>. Se sabe mirando quién ha hecho la llamada
 * ({@link #preguntaUnMapa}): las clases de Xaero's Minimap y World Map, JourneyMap, VoxelMap y FTB Chunks, y en
 * general cualquier clase de otro mod que se llame «minimap», «worldmap» o «radar». Al propio juego (que es quien
 * dibuja al jugador en el mundo) y a los demás mods se les responde la verdad.
 *
 * <p>Para un minimapa, quien está en vanish (si este jugador no puede verle):
 * <ul>
 *   <li>no está en la lista de entidades ni en la de jugadores del mundo;</li>
 *   <li>si aun así lo tiene, es invisible y está agachado (los radares no pintan ni lo uno ni lo otro).</li>
 * </ul>
 * Con JourneyMap se usa además lo que su API publica para esto (el aviso de «voy a pintar esta entidad en el radar»,
 * que se puede cancelar), buscado por nombre para no depender de que esté instalado.
 *
 * <p>Los mixins de esto van en un archivo aparte y <b>no obligatorio</b> ({@code nova3.mapas.mixins.json}, paquete {@code client.mixin.mapas}): si un
 * día no encajaran, el juego arranca igual y simplemente no se tapa. Nada de aquí puede impedir arrancar: no se carga
 * ninguna clase de ningún minimapa salvo las de la API de JourneyMap, y esas solo si está instalado y entre
 * {@code try}.
 *
 * <p>Como todo el vanish: tapa, no es un secreto. Un minimapa que pregunte de otra manera, o un cliente trucado, puede
 * verle.
 */
public final class MapasCliente {

    private MapasCliente() {}

    /** Por dónde empiezan los nombres de las clases de los minimapas conocidos. */
    private static final String[] MAPAS = {"xaero.", "journeymap.", "com.mamiyaotaru.", "dev.ftb.mods.ftbchunks."};
    /** Trozos que delatan a un minimapa que no conocemos (en el nombre de la clase, en minúsculas). */
    private static final String[] PISTAS = {"minimap", "worldmap", "radar"};
    /** Cuántas llamadas hacia atrás se miran: el minimapa está justo encima de la pregunta al juego. */
    private static final int FONDO = 12;

    private static final Map<String, Boolean> ES_MAPA = new ConcurrentHashMap<>();
    private static final StackWalker PILA = StackWalker.getInstance();

    static void registrar() {
        if (!FabricLoader.getInstance().isModLoaded("journeymap")) return;
        try {
            engancharJourneyMap();
            Nova3.LOG.info("JourneyMap está instalado: quien esté en vanish no saldrá en su radar");
        } catch (Throwable t) {
            // otra versión de JourneyMap, o su API ha cambiado: queda lo general, que no depende de esto
            Nova3.LOG.info("No se ha podido usar la API de JourneyMap para tapar el vanish ({}); se usa solo el método general", t.toString());
        }
    }

    // ------------------------------------------------------------------ quién se tapa y a quién

    /** Si ahora mismo hay alguien a quien tapar: hay gente en vanish y este jugador no puede verla. */
    public static boolean hayOcultos() {
        return !Etiquetas.clienteVeVanish && !Etiquetas.CLIENTE_VANISH.isEmpty();
    }

    /** Si esa entidad es un jugador en vanish al que este jugador no puede ver. */
    public static boolean oculta(Entity e) {
        return e instanceof Player && hayOcultos() && Etiquetas.CLIENTE_VANISH.contains(e.getUUID()) && e.level().isClientSide;
    }

    /** Si el nombre de esa clase es el de un minimapa. */
    public static boolean esMapa(String clase) {
        return ES_MAPA.computeIfAbsent(clase, c -> {
            // el juego, Java, las bibliotecas y el propio mod no son minimapas, se llamen como se llamen
            if (c.startsWith("net.minecraft.") || c.startsWith("com.mojang.") || c.startsWith("java.") || c.startsWith("jdk.")
                    || c.startsWith("net.fabricmc.") || c.startsWith("com.nova3.client.admin.") || c.startsWith("com.nova3.client.mixin.")
                    || c.startsWith("org.spongepowered.") || c.startsWith("com.llamalad7.")) return false;
            for (String mapa : MAPAS)
                if (c.startsWith(mapa)) return true;
            String minusculas = c.toLowerCase(Locale.ROOT);
            for (String pista : PISTAS)
                if (minusculas.contains(pista)) return true;
            return false;
        });
    }

    /** Si quien le está preguntando al juego (unas pocas llamadas más arriba) es un minimapa. */
    public static boolean preguntaUnMapa() {
        return PILA.walk(pila -> pila.limit(FONDO).anyMatch(llamada -> esMapa(llamada.getClassName())));
    }

    /** Si a quien pregunta hay que decirle que esa entidad no se ve: es alguien en vanish y pregunta un minimapa. */
    public static boolean ocultaParaQuienPregunta(Entity e) {
        return oculta(e) && preguntaUnMapa();
    }

    /** Esa lista de entidades, sin los que están en vanish si quien la pide es un minimapa. Si no, la misma lista. */
    public static <T> List<T> sinOcultos(List<T> entidades) {
        if (!hayOcultos() || entidades.isEmpty()) return entidades;
        boolean alguno = false;
        for (T e : entidades)
            if (e instanceof Entity entidad && oculta(entidad)) {
                alguno = true;
                break;
            }
        if (!alguno || !preguntaUnMapa()) return entidades;
        List<T> l = new ArrayList<>(entidades.size());
        for (T e : entidades)
            if (!(e instanceof Entity entidad && oculta(entidad))) l.add(e);
        return l;
    }

    /** Lo mismo para la lista de todo lo que hay a la vista, que el juego da como algo que se recorre. */
    public static Iterable<Entity> sinOcultosAlRecorrer(Iterable<Entity> entidades) {
        if (!hayOcultos() || !preguntaUnMapa()) return entidades;
        return () -> new Iterator<>() {
            private final Iterator<Entity> dentro = entidades.iterator();
            private Entity siguiente;

            @Override
            public boolean hasNext() {
                while (siguiente == null && dentro.hasNext()) {
                    Entity e = dentro.next();
                    if (!oculta(e)) siguiente = e;
                }
                return siguiente != null;
            }

            @Override
            public Entity next() {
                if (!hasNext()) throw new NoSuchElementException();
                Entity e = siguiente;
                siguiente = null;
                return e;
            }
        };
    }

    // ------------------------------------------------------------------ JourneyMap, por su API

    /**
     * JourneyMap avisa antes de pintar cada entidad en su radar ({@code FabricEvents.ENTITY_RADAR_UPDATE_EVENT}, de su
     * API 1.9 para Fabric) y deja cancelarlo o apagar la entidad. Todo se busca por nombre: si no está, o ha cambiado,
     * salta una excepción que recoge {@link #registrar} y no pasa nada.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void engancharJourneyMap() throws ReflectiveOperationException {
        Class<?> eventos = Class.forName("journeymap.client.api.event.fabric.FabricEvents");
        Class<?> oyente = Class.forName("journeymap.client.api.event.fabric.FabricEvents$EntityRadarUpdate");
        Class<?> aviso = Class.forName("journeymap.client.api.event.fabric.EntityRadarUpdateEvent");
        Class<?> envuelta = Class.forName("journeymap.client.api.model.WrappedEntity");
        Method laEntidad = aviso.getMethod("getWrappedEntity"), cancelar = aviso.getMethod("setCanceled", boolean.class),
                suEntidad = envuelta.getMethod("getEntityLivingRef"), apagar = envuelta.getMethod("setDisable", boolean.class);
        Event evento = (Event) eventos.getField("ENTITY_RADAR_UPDATE_EVENT").get(null);
        boolean[] avisado = new boolean[1];
        Object nuestro = Proxy.newProxyInstance(oyente.getClassLoader(), new Class<?>[]{oyente}, (proxy, metodo, args) -> {
            if (metodo.getDeclaringClass() == Object.class) {
                return switch (metodo.getName()) {
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    default -> "Nova 3 (vanish)";
                };
            }
            try {
                if (args != null && args.length == 1 && aviso.isInstance(args[0]) && hayOcultos()) {
                    Object e = laEntidad.invoke(args[0]);
                    Object viva = e == null ? null : ((WeakReference<?>) suEntidad.invoke(e)).get();
                    if (viva instanceof Entity entidad && oculta(entidad)) {
                        apagar.invoke(e, true);
                        cancelar.invoke(args[0], true);
                    }
                }
            } catch (Throwable t) {
                if (!avisado[0]) Nova3.LOG.warn("La API de JourneyMap no responde como se esperaba; el vanish en su radar queda con el método general", t);
                avisado[0] = true;
            }
            return null;
        });
        evento.register(nuestro);
    }
}
