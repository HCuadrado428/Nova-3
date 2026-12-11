package com.nova3.pociones.voz;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * El procesado de la voz de los que hablan con una poción de voz, en el servidor: por cada paquete del micro, decodifica
 * (Opus → PCM), pasa su {@link CadenaVoz} y vuelve a codificar. Java puro: el códec lo pone el plugin del chat de voz
 * ({@code CodecOpus}) y las pruebas ponen uno de mentira.
 *
 * <p><b>Se decide por hablante, no por paquete.</b> A quien se admite se le procesan todos sus paquetes seguidos (nunca
 * uno sí y otro no: eso trocea la voz y deja el decodificador Opus a medias). Lo que no cabe sale tal cual, sin efecto,
 * nunca roto ni callado:
 * <ul>
 *   <li><b>plazas</b>: como mucho {@link #maxHablantes} con códec abierto (y menos mientras dura la carga: la
 *       {@link #cuota}). Quien lleva más de {@link #PLAZA_NS} callado deja su plaza si hace falta;</li>
 *   <li><b>trabajo por segundo</b> ({@link #nsPorSegundo}, entre todos): si se pasa, se saca entero al que más ha
 *       gastado en ese segundo durante {@link #PAUSA_NS} (uno por segundo como mucho) y la cuota baja a los que quedan;
 *       cada segundo tranquilo (menos de la mitad del presupuesto) sube una plaza. Con el presupuesto gastado no se
 *       admite a nadie nuevo;</li>
 *   <li><b>paquetes lentos</b>: si {@link #LENTOS} de sus últimos {@link #HISTORIAL} paquetes tardan más de
 *       {@link #nsPorPaquete}, ese jugador se queda sin efecto {@link #CASTIGO_NS} (un pico suelto, por ejemplo del
 *       recolector de basura, no castiga). Los {@link #CALENTAR} primeros no cuentan;</li>
 *   <li><b>fallos</b>: si el códec o la cadena lanzan una excepción, su códec se cierra y queda una «lápida» con su
 *       castigo: no se crea otro hasta que se acabe (como mucho uno cada {@link #CASTIGO_NS});</li>
 *   <li>por cadena: {@link CadenaVoz#MAX_EFECTOS} voces y {@link CadenaVoz#MAX_MUESTRAS} muestras.</li>
 * </ul>
 * Un castigado o sacado no ocupa plaza (su códec se cierra) y, al volver, su decodificador, su codificador y su cadena
 * empiezan de cero. Si alguien vuelve a hablar tras más de {@link #SILENCIO_NS} callado, también: sin restos de la frase
 * anterior. Todo el trabajo se mide (también crear el códec y lo que acaba en excepción). A quien no lleva voz no se le
 * toca nada: ni se decodifica su audio ni se le crea nada. Tras {@link #cerrarTodo} no se crea nada más.
 *
 * <p>Se llama desde el hilo de red del chat de voz; está todo bajo un cerrojo (el trabajo es pequeño y el chat de voz
 * procesa los paquetes en un solo hilo).
 */
public final class Hablantes {

    /** Decodificar y codificar Opus (uno por jugador: guarda estado entre paquetes). */
    public interface Codec {
        short[] decodificar(byte[] opus);

        byte[] codificar(short[] pcm);

        /** Vuelve a empezar (decodificador y codificador), como recién creado. */
        void reiniciar();

        void cerrar();
    }

    /** Paquetes del principio de cada uno que no cuentan para los lentos. */
    public static final int CALENTAR = 5;
    /** Castigo por lentitud si {@code LENTOS} de los últimos {@code HISTORIAL} paquetes pasan del tope. */
    public static final int LENTOS = 3, HISTORIAL = 10;
    public static final long SEGUNDO_NS = 1_000_000_000L, CASTIGO_NS = 10 * SEGUNDO_NS, PAUSA_NS = 3 * SEGUNDO_NS;
    /** Quien lleva este rato sin hablar se olvida (y se cierran sus códecs). */
    public static final long OLVIDO_NS = 5 * SEGUNDO_NS;
    /** Callado más de esto, deja su plaza si otro la necesita. */
    public static final long PLAZA_NS = SEGUNDO_NS;
    /** Callado más de esto, al volver a hablar se empieza de cero (un paquete cada 20 ms; esto son unos 7 perdidos). */
    public static final long SILENCIO_NS = 150_000_000L;

    public volatile int maxHablantes = 8;
    public volatile long nsPorSegundo = 250_000_000L, nsPorPaquete = 8_000_000L;

    private final Supplier<Codec> fabrica;
    /** Con qué se mide el trabajo (las pruebas ponen uno de mentira). */
    private final LongSupplier reloj;
    private final Map<UUID, Hablante> hablantes = new HashMap<>();
    private long ventana, gastado, ultimaLimpieza;
    private int cuota = Integer.MAX_VALUE;
    private boolean empezado, sacadoEnVentana, cerrado;
    /** Cuentas: paquetes procesados, los que salieron sin efecto por un tope y el trabajo total (ns). */
    private long procesados, porTope, nsTotal, nsMax, sacados, castigos, fallos;

    public Hablantes(Supplier<Codec> fabrica) {
        this(fabrica, System::nanoTime);
    }

    public Hablantes(Supplier<Codec> fabrica, LongSupplier reloj) {
        this.fabrica = fabrica;
        this.reloj = reloj;
    }

    private static final class Hablante {
        /** Null: sin plaza (sacado, castigado o tras un fallo: una lápida). */
        Codec codec;
        CadenaVoz cadena;
        final Random azar = new Random();
        long ultimo, castigoHasta = Long.MIN_VALUE, nsVentana;
        int paquetes, historial;
    }

    /**
     * Un paquete del micro de {@code quien}, que lleva las voces de {@code clave} (0: ninguna). Devuelve el paquete nuevo,
     * o null si hay que dejarlo como estaba.
     */
    public synchronized byte[] procesar(UUID quien, int clave, byte[] opus, long ahora) {
        if (cerrado) return null;
        if (!empezado) {
            empezado = true;
            ventana = ultimaLimpieza = ahora;
        }
        if (ahora - ultimaLimpieza >= SEGUNDO_NS) limpiar(ahora);
        if (clave == 0) {
            Hablante h = hablantes.remove(quien);
            if (h != null) cerrar(h);
            return null;
        }
        if (opus == null || opus.length == 0) return null;
        if (ahora - ventana >= SEGUNDO_NS) nuevaVentana(ahora);
        Hablante h = hablantes.get(quien);
        if (h != null && h.castigoHasta > ahora) {
            h.ultimo = ahora;
            porTope++;
            return null;
        }
        if (h == null || h.codec == null) {
            if (gastado >= nsPorSegundo || !hayPlaza(ahora)) {
                if (h != null) h.ultimo = ahora;
                porTope++;
                return null;
            }
            if (h == null) {
                h = new Hablante();
                hablantes.put(quien, h);
            }
        }
        long t0 = reloj.getAsLong();
        byte[] sale = null;
        boolean bien = false;
        try {
            if (h.codec == null) {
                h.codec = fabrica.get();
                if (h.codec == null) throw new IllegalStateException("sin códec");
                h.cadena = new CadenaVoz(h.azar);
                h.paquetes = h.historial = 0;
            } else if (ahora - h.ultimo > SILENCIO_NS) {
                // vuelve a hablar tras un silencio: ni el Opus ni los efectos arrastran nada de la frase anterior
                h.codec.reiniciar();
                h.cadena = new CadenaVoz(h.azar);
            }
            h.ultimo = ahora;
            short[] pcm = h.codec.decodificar(opus);
            if (pcm != null && pcm.length > 0) {
                h.cadena.ajustar(clave);
                sale = h.codec.codificar(h.cadena.procesar(pcm));
            }
            bien = true;
        } catch (RuntimeException e) {
            // una lápida: sin códec y castigado; no se crea otro hasta que se acabe
            h.ultimo = ahora;
            castigar(h, ahora + CASTIGO_NS);
            fallos++;
        } finally {
            long dt = Math.max(0L, reloj.getAsLong() - t0);
            gastado += dt;
            h.nsVentana += dt;
            nsTotal += dt;
            nsMax = Math.max(nsMax, dt);
            procesados++;
            if (bien) lento(h, dt, ahora);
        }
        if (gastado > nsPorSegundo && !sacadoEnVentana) sacarAlQueMasGasta(ahora);
        return sale == null || sale.length == 0 ? null : sale;
    }

    /** Lleva la cuenta de sus paquetes lentos; castiga si se repite. */
    private void lento(Hablante h, long dt, long ahora) {
        if (h.codec == null || ++h.paquetes <= CALENTAR) return;
        h.historial = ((h.historial << 1) | (dt > nsPorPaquete ? 1 : 0)) & ((1 << HISTORIAL) - 1);
        if (Integer.bitCount(h.historial) >= LENTOS) {
            castigar(h, ahora + CASTIGO_NS);
            castigos++;
        }
    }

    /** Se ha pasado el trabajo de este segundo: fuera el que más gasta, y la cuota a los que quedan. */
    private void sacarAlQueMasGasta(long ahora) {
        sacadoEnVentana = true;
        Hablante peor = null;
        for (Hablante h : hablantes.values())
            if (h.codec != null && (peor == null || h.nsVentana > peor.nsVentana)) peor = h;
        if (peor == null) return;
        castigar(peor, ahora + PAUSA_NS);
        sacados++;
        cuota = Math.max(1, plazas());
    }

    private void nuevaVentana(long ahora) {
        boolean tranquilo = gastado < nsPorSegundo / 2;
        ventana = ahora;
        gastado = 0;
        sacadoEnVentana = false;
        for (Hablante h : hablantes.values()) h.nsVentana = 0;
        if (tranquilo && cuota < maxHablantes) cuota++;
    }

    /** Cuántas plazas hay ahora (la cuota, sin pasar del tope de la configuración). */
    public synchronized int cuota() {
        return Math.min(cuota, maxHablantes);
    }

    /** Si cabe uno más; si no, se libera la plaza de alguien que lleve un rato callado. */
    private boolean hayPlaza(long ahora) {
        int max = Math.min(cuota, maxHablantes);
        if (plazas() < max) return true;
        Hablante callado = null;
        UUID suyo = null;
        for (Map.Entry<UUID, Hablante> e : hablantes.entrySet()) {
            Hablante h = e.getValue();
            if (h.codec != null && ahora - h.ultimo >= PLAZA_NS && (callado == null || h.ultimo < callado.ultimo)) {
                callado = h;
                suyo = e.getKey();
            }
        }
        if (callado == null || plazas() > max) return false;
        hablantes.remove(suyo);
        cerrar(callado);
        return true;
    }

    private int plazas() {
        int n = 0;
        for (Hablante h : hablantes.values())
            if (h.codec != null) n++;
        return n;
    }

    /** Sin efecto hasta {@code hasta}: se cierra su códec (no ocupa plaza) y al volver empieza de cero. */
    private static void castigar(Hablante h, long hasta) {
        cerrar(h);
        h.castigoHasta = hasta;
        h.paquetes = h.historial = 0;
    }

    private void limpiar(long ahora) {
        ultimaLimpieza = ahora;
        Iterator<Hablante> it = hablantes.values().iterator();
        while (it.hasNext()) {
            Hablante h = it.next();
            if (ahora - h.ultimo >= OLVIDO_NS && h.castigoHasta <= ahora) {
                it.remove();
                cerrar(h);
            }
        }
        // si han bajado el tope en la configuración, fuera los que sobran (los que llevan más rato callados)
        while (plazas() > maxHablantes) {
            Hablante viejo = null;
            for (Hablante h : hablantes.values())
                if (h.codec != null && (viejo == null || h.ultimo < viejo.ultimo)) viejo = h;
            if (viejo == null) break;
            castigar(viejo, ahora);
        }
    }

    private static void cerrar(Hablante h) {
        Codec c = h.codec;
        h.codec = null;
        h.cadena = null;
        if (c == null) return;
        try {
            c.cerrar();
        } catch (RuntimeException ignorar) {
            // ya estaba cerrado
        }
    }

    /** Cierra todo (al pararse el chat de voz). Después ya no se procesa ni se crea nada. */
    public synchronized void cerrarTodo() {
        cerrado = true;
        for (Hablante h : hablantes.values()) cerrar(h);
        hablantes.clear();
    }

    /** Cuántos tienen ahora una plaza (con sus códecs abiertos). */
    public synchronized int cuantos() {
        return plazas();
    }

    /** Cuántos se recuerdan (con plaza o sin ella: castigados y lápidas). */
    public synchronized int recordados() {
        return hablantes.size();
    }

    /** Las cuentas: {procesados, sin efecto por tope, ns de media por paquete, ns del más lento, sacados, castigados por lentos, fallos}. */
    public synchronized long[] cuentas() {
        return new long[]{procesados, porTope, procesados == 0 ? 0 : nsTotal / procesados, nsMax, sacados, castigos, fallos};
    }
}
