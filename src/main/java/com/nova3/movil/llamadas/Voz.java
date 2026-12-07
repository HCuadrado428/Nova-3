package com.nova3.movil.llamadas;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * El puente con Simple Voice Chat, sin usar su API: así el mod arranca aunque no esté. Lo rellena el plugin
 * ({@link com.nova3.movil.llamadas.voz.PluginVoz}), que solo carga el propio chat de voz si está instalado.
 *
 * <p>Aquí está, en Java puro, la regla de «a quién se reenvía lo que dice cada uno»: {@link Llamadas} cambia la parte de
 * una llamada cada vez que alguien de ella entra, sale o se silencia ({@link #cambiar}), y el plugin solo la consulta
 * desde el hilo de red del chat de voz. Por eso lo que se lee entre hilos es un mapa que no cambia: se sustituye entero.
 */
public final class Voz {

    private Voz() {}

    /** Cuánto tiempo después del último paquete de micro se sigue diciendo que alguien habla (ms). */
    public static final long HABLA_MS = 350L;

    private static volatile boolean disponible;
    private static volatile Predicate<UUID> conectado = u -> false;
    /** Quien habla → quienes le oyen por el móvil. Nunca se cambia: se sustituye entero. */
    private static volatile Map<UUID, Set<UUID>> socios = Map.of();
    /** Cuándo llegó el último paquete de micro de cada uno (ms). */
    private static final Map<UUID, Long> HABLA = new ConcurrentHashMap<>();

    /** Si el chat de voz está funcionando en este servidor. */
    public static boolean disponible() {
        return disponible;
    }

    /** Si ese jugador tiene el chat de voz instalado y encendido. Sin chat de voz en el servidor, nadie. */
    public static boolean conectado(UUID quien) {
        try {
            return disponible && conectado.test(quien);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Lo llama el plugin cuando arranca el chat de voz del servidor. */
    public static void activar(Predicate<UUID> quienEsta) {
        conectado = quienEsta;
        disponible = true;
    }

    /** Lo llama el plugin cuando se para el chat de voz del servidor. */
    public static void desactivar() {
        disponible = false;
        conectado = u -> false;
        HABLA.clear();
    }

    /** Pone la regla nueva de quién oye a quién, entera (se copia: lo que se pasa puede cambiar después sin que afecte). */
    public static void fijar(Map<UUID, Set<UUID>> nuevos) {
        socios = Map.of();
        cambiar(Set.of(), nuevos);
    }

    /**
     * Cambia solo una parte de la regla (la de una llamada): quita lo de {@code quitar} y pone lo de {@code poner}; lo
     * demás se queda como estaba. Solo desde el hilo del servidor.
     */
    public static void cambiar(Collection<UUID> quitar, Map<UUID, Set<UUID>> poner) {
        Map<UUID, Set<UUID>> copia = new HashMap<>(socios);
        for (UUID u : quitar) copia.remove(u);
        poner.forEach((de, para) -> {
            if (!para.isEmpty()) copia.put(de, Set.copyOf(para));
        });
        socios = Map.copyOf(copia);
    }

    /** La regla entera como está ahora (no cambia: para guardarla y volver a ponerla en las pruebas). */
    public static Map<UUID, Set<UUID>> regla() {
        return socios;
    }

    /** A quién hay que reenviar lo que dice ese jugador (vacío si no está en llamada o tiene el micro silenciado). */
    public static Set<UUID> destinos(UUID quienHabla) {
        Set<UUID> s = socios.get(quienHabla);
        return s == null ? Set.of() : s;
    }

    /**
     * Si a {@code para} hay que quitarle la copia normal (de cercanía) de lo que dice {@code de}: ya le llega por el
     * móvil y, si están al lado, lo oiría dos veces. Con el micro silenciado no le llega por el móvil, así que la de
     * cercanía se queda: estando al lado se sigue oyendo como siempre.
     */
    public static boolean quitarCopia(UUID de, UUID para) {
        return destinos(de).contains(para);
    }

    /**
     * Ha llegado un paquete del micro de ese jugador (desde el hilo del chat de voz). Solo se apunta si está en una
     * llamada con el micro abierto: de los demás no hace falta saberlo (ni guardarlo).
     */
    public static void marcarHabla(UUID quien, long ahora) {
        if (!socios.containsKey(quien)) return;
        HABLA.put(quien, ahora);
    }

    /** Si ese jugador está hablando ahora (para mover el indicador en la llamada). */
    public static boolean habla(UUID quien, long ahora) {
        Long t = HABLA.get(quien);
        return t != null && ahora - t <= HABLA_MS;
    }

    /** Olvida a ese jugador (al salir de la llamada o del servidor). */
    public static void olvidar(UUID quien) {
        HABLA.remove(quien);
    }
}
