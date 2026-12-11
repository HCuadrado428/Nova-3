package com.nova3.pociones.voz;

import java.util.Random;

/**
 * Lo que cada poción de voz le hace al sonido: procesadores de audio en Java puro (sin el juego ni el chat de voz), con
 * su estado entre un paquete y el siguiente. Trabajan sobre muestras en coma flotante entre -1 y 1 a
 * {@link #FRECUENCIA} Hz, una sola voz (mono), como las del chat de voz; no cambian cuántas muestras hay (un trozo de
 * 20 ms entra y sale con 20 ms), porque el chat de voz manda un paquete cada 20 ms y no se puede adelantar ni retrasar.
 * Por eso no se puede hablar «más deprisa» de verdad: la ardilla es el tono de una cinta acelerada.
 *
 * <p>Ninguno reserva memoria al procesar: todo se crea al empezar.
 */
public final class EfectosVoz {

    private EfectosVoz() {}

    public static final int FRECUENCIA = 48000;

    /** Un efecto con su estado: cambia las muestras en su sitio. */
    public interface Proceso {
        void procesar(float[] x, int n);
    }

    /** El que corresponde a cada voz (fuerte o no). {@code azar} solo lo usan los que hacen cosas de vez en cuando. */
    public static Proceso crear(TipoVoz tipo, boolean fuerte, Random azar) {
        return switch (tipo) {
            case HELIO -> new Helio(fuerte ? 1.8D : 1.5D);
            case ARDILLA -> new Ardilla();
            case ROBOT -> new Robot();
            case ECO -> new Eco();
            case VENTILADOR -> new Ventilador();
            case TARTAMUDEO -> new Tartamudeo(fuerte, azar);
            case BORRACHERA -> new Borrachera(fuerte);
            case RISA -> new Risa(fuerte, azar);
        };
    }

    /** El volumen medio (RMS) de un trozo. */
    public static float volumen(float[] x, int n) {
        if (n <= 0) return 0.0F;
        double s = 0.0D;
        for (int i = 0; i < n; i++) s += x[i] * x[i];
        return (float) Math.sqrt(s / n);
    }

    /** A partir de este volumen se considera que alguien está hablando (unos -36 dB). */
    public static final float HABLA = 0.016F;

    // ------------------------------------------------------------------ cambio de tono

    /**
     * Cambio de tono sin cambiar la duración: dos lecturas de un búfer circular que se van retrasando (o adelantando) poco
     * a poco y se cruzan con una ventana seno², que suma siempre 1. Si el retraso crece {@code 1 - r} muestras por
     * muestra, lo que se lee suena {@code r} veces más agudo. Cambia también los formantes (suena a cinta acelerada),
     * que es justo lo que se busca con el helio y la ardilla.
     */
    public static final class Tono {
        private static final int N = 8192, M = N - 1;
        private final float[] bufer = new float[N];
        private final int ventana;
        private int w;
        private double fase;

        public Tono(int ventana) {
            this.ventana = ventana;
        }

        public float muestra(float x, double r) {
            bufer[w] = x;
            fase += (1.0D - r) / ventana;
            fase -= Math.floor(fase);
            double f2 = fase + 0.5D;
            if (f2 >= 1.0D) f2 -= 1.0D;
            float y = leer(fase * ventana + 2.0D) * ventanaSeno(fase) + leer(f2 * ventana + 2.0D) * ventanaSeno(f2);
            w = (w + 1) & M;
            return y;
        }

        /** Tabla de seno² (más barata que calcularlo en cada muestra). */
        private static final float[] SENO2 = new float[1025];

        static {
            for (int i = 0; i < SENO2.length; i++) {
                double s = Math.sin(Math.PI * i / (SENO2.length - 1));
                SENO2[i] = (float) (s * s);
            }
        }

        private static float ventanaSeno(double p) {
            double q = p * (SENO2.length - 1);
            int i = (int) q;
            float fr = (float) (q - i);
            return i >= SENO2.length - 1 ? SENO2[SENO2.length - 1] : SENO2[i] + (SENO2[i + 1] - SENO2[i]) * fr;
        }

        private float leer(double retraso) {
            double pos = w - retraso;
            int i = (int) Math.floor(pos);
            float fr = (float) (pos - i);
            return bufer[i & M] * (1.0F - fr) + bufer[(i + 1) & M] * fr;
        }
    }

    /** Helio: más agudo (×1,5; la fuerte, ×1,8). */
    public static final class Helio implements Proceso {
        private final Tono tono = new Tono(1200);
        private final double r;

        public Helio(double r) {
            this.r = r;
        }

        @Override
        public void procesar(float[] x, int n) {
            for (int i = 0; i < n; i++) x[i] = tono.muestra(x[i], r);
        }
    }

    /** Ardilla: una octava más aguda y con un temblor rápido, como una cinta acelerada. */
    public static final class Ardilla implements Proceso {
        private final Tono tono = new Tono(960);
        private double t;

        @Override
        public void procesar(float[] x, int n) {
            double r = 2.0D;
            for (int i = 0; i < n; i++) {
                // el temblor cambia despacio: basta con calcularlo cada 32 muestras
                if ((i & 31) == 0) r = 2.0D * (1.0D + 0.025D * Math.sin(2.0D * Math.PI * 7.0D * t));
                t += 1.0D / FRECUENCIA;
                x[i] = tono.muestra(x[i], r);
            }
            if (t > 1000.0D) t -= 1000.0D;
        }
    }

    /**
     * Borrachera: arrastrada (un poco más grave y apagada) y desafinada (el tono sube y baja despacio, sin ritmo fijo).
     * La fuerte, más.
     */
    public static final class Borrachera implements Proceso {
        private final Tono tono = new Tono(1440);
        private final double base, vaiven;
        private double t, apagado;

        public Borrachera(boolean fuerte) {
            this.base = fuerte ? 0.88D : 0.93D;
            this.vaiven = fuerte ? 0.07D : 0.045D;
        }

        @Override
        public void procesar(float[] x, int n) {
            double r = base;
            for (int i = 0; i < n; i++) {
                if ((i & 31) == 0)
                    r = base * (1.0D + vaiven * Math.sin(2.0D * Math.PI * 0.45D * t) + vaiven * 0.45D * Math.sin(2.0D * Math.PI * 1.3D * t + 1.0D));
                t += 1.0D / FRECUENCIA;
                // apagada: un filtro de paso bajo suave (unos 2,5 kHz)
                apagado += 0.28D * (tono.muestra(x[i], r) - apagado);
                x[i] = (float) apagado;
            }
            if (t > 1000.0D) t -= 1000.0D;
        }
    }

    // ------------------------------------------------------------------ timbre

    /** Robot: modulación en anillo (70 Hz) y un peine con realimentación, que le da el zumbido metálico. */
    public static final class Robot implements Proceso {
        public static final double PORTADORA = 70.0D;
        private static final int PEINE = 192, N = 256;
        private final float[] linea = new float[N];
        private int w;
        private double fase;

        @Override
        public void procesar(float[] x, int n) {
            double paso = 2.0D * Math.PI * PORTADORA / FRECUENCIA;
            double s = Math.sin(fase), c = Math.cos(fase), ps = Math.sin(paso), pc = Math.cos(paso);
            fase = (fase + paso * n) % (2.0D * Math.PI);
            for (int i = 0; i < n; i++) {
                // la portadora, girando un vector (sin calcular un seno en cada muestra)
                double s2 = s * pc + c * ps;
                c = c * pc - s * ps;
                s = s2;
                float m = (float) (x[i] * (0.3D + 0.7D * s));
                float y = m + 0.45F * linea[(w - PEINE) & (N - 1)];
                linea[w] = y;
                w = (w + 1) & (N - 1);
                x[i] = y * 0.6F;
            }
        }
    }

    /** Ventilador: el volumen se corta y vuelve unas 13 veces por segundo, como al hablar delante de un ventilador. */
    public static final class Ventilador implements Proceso {
        public static final double PASADAS = 13.0D;
        private double fase, g = 1.0D;

        @Override
        public void procesar(float[] x, int n) {
            double paso = PASADAS / FRECUENCIA;
            for (int i = 0; i < n; i++) {
                fase += paso;
                if (fase >= 1.0D) fase -= 1.0D;
                double objetivo = fase < 0.5D ? 1.0D : 0.12D;
                // suavizado (~1,5 ms) para que no chasquee
                g += (objetivo - g) * 0.015D;
                x[i] = (float) (x[i] * g);
            }
        }
    }

    /** Eco: repeticiones cada {@link #RETRASO} muestras (260 ms), cada una más flojita. */
    public static final class Eco implements Proceso {
        public static final int RETRASO = 12480;
        public static final float MEZCLA = 0.55F, REALIMENTA = 0.45F;
        private static final int N = 16384, M = N - 1;
        private final float[] linea = new float[N];
        private int w;

        @Override
        public void procesar(float[] x, int n) {
            for (int i = 0; i < n; i++) {
                float d = linea[(w - RETRASO) & M];
                linea[w] = x[i] + REALIMENTA * d;
                w = (w + 1) & M;
                x[i] = x[i] + MEZCLA * d;
            }
        }
    }

    // ------------------------------------------------------------------ cosas de vez en cuando

    /**
     * Tartamudeo: mientras habla, de vez en cuando repite el trozo que acaba de decir (una sílaba, 80–140 ms) una o dos
     * veces (la fuerte, dos o tres), con un corte breve entre repeticiones. Lo que dice mientras tanto se pierde (se
     * corta): así no se acumula retraso.
     */
    public static final class Tartamudeo implements Proceso {
        /** La historia (680 ms): cabe la repetición más larga sin que se pise lo que se repite. */
        private static final int N = 32768, M = N - 1;
        /** Fundidos en los bordes de cada repetición (5 ms) y el corte entre repeticiones. */
        private static final int FUNDIDO = 240, CORTE = 1440;
        /** Tras una, al menos 300 ms antes de la siguiente. */
        private static final int ESPERA = 14400;
        private final float[] historia = new float[N];
        private final boolean fuerte;
        private final Random azar;
        private int w, espera;
        private boolean forzar;
        /** La repetición en curso: dónde empieza el trozo, cuánto mide, cuántas quedan y por dónde va (-1: ninguna). */
        private int inicio, largo, quedan, pos = -1, tras;
        /** Cuántas repeticiones ha hecho (para las pruebas). */
        public int hechas;

        public Tartamudeo(boolean fuerte, Random azar) {
            this.fuerte = fuerte;
            this.azar = azar;
        }

        /** Que la próxima vez que hable tartamudee seguro (pruebas). */
        public void forzar() {
            forzar = true;
            espera = 0;
        }

        @Override
        public void procesar(float[] x, int n) {
            boolean habla = volumen(x, n) > HABLA;
            if (pos < 0 && espera <= 0 && habla && (forzar || azar.nextFloat() < (fuerte ? 0.09F : 0.05F))) {
                forzar = false;
                largo = 3840 + azar.nextInt(2880);
                inicio = w - largo;
                quedan = fuerte ? 2 + azar.nextInt(2) : 1 + azar.nextInt(2);
                pos = 0;
                hechas++;
            }
            for (int i = 0; i < n; i++) {
                float entra = x[i];
                historia[w] = entra;
                w = (w + 1) & M;
                if (pos >= 0) {
                    int total = largo + CORTE;
                    float y = 0.0F;
                    if (pos < largo) {
                        float g = Math.min(1.0F, Math.min(pos, largo - pos) / (float) FUNDIDO);
                        y = historia[(inicio + pos) & M] * g;
                    }
                    x[i] = y;
                    if (++pos >= total) {
                        pos = --quedan > 0 ? 0 : -1;
                        if (pos < 0) {
                            espera = ESPERA;
                            tras = FUNDIDO;
                        }
                    }
                } else {
                    if (tras > 0) x[i] = entra * (1.0F - tras-- / (float) FUNDIDO);
                    if (espera > 0) espera--;
                }
            }
        }

        public boolean repitiendo() {
            return pos >= 0;
        }

        /** Lo que mide el trozo que repite (o repitió por última vez), en muestras. */
        public int largo() {
            return largo;
        }
    }

    /**
     * Risa: mientras habla, cada pocos segundos se le escapa un «ja ja ja» (sintetizado: un pulso con el tono de una voz
     * y las resonancias de la «a», con el soplido de la jota al principio de cada «ja»), y su voz baja un poco mientras.
     */
    public static final class Risa implements Proceso {
        private static final int SILABA = 5280, HUECO = 2880;
        private final boolean fuerte;
        private final Random azar;
        /** Lo que falta de habla para la próxima risa (muestras). */
        private int falta;
        private int silabas, pos = -1;
        private double f0, faseGlotis;
        private final Resonador f1 = new Resonador(800.0D, 90.0D), f2 = new Resonador(1250.0D, 110.0D), jota = new Resonador(1600.0D, 400.0D);
        private boolean forzar;
        /** Cuántas risas lleva (para las pruebas). */
        public int risas;

        public Risa(boolean fuerte, Random azar) {
            this.fuerte = fuerte;
            this.azar = azar;
            this.falta = espera();
        }

        private int espera() {
            return fuerte ? FRECUENCIA * 3 / 2 + azar.nextInt(FRECUENCIA * 5 / 2) : FRECUENCIA * 3 + azar.nextInt(FRECUENCIA * 4);
        }

        public void forzar() {
            forzar = true;
        }

        @Override
        public void procesar(float[] x, int n) {
            if (pos < 0) {
                if (volumen(x, n) > HABLA) falta -= n;
                if (forzar || falta <= 0) {
                    forzar = false;
                    falta = espera();
                    silabas = 3 + azar.nextInt(fuerte ? 4 : 3);
                    f0 = 250.0D + azar.nextInt(60);
                    pos = 0;
                    risas++;
                } else return;
            }
            for (int i = 0; i < n && pos >= 0; i++) {
                int enSilaba = pos % (SILABA + HUECO);
                float r = 0.0F;
                if (enSilaba < SILABA) {
                    float env = Math.min(1.0F, enSilaba / 480.0F) * Math.min(1.0F, (SILABA - enSilaba) / 1440.0F);
                    // la jota: soplido los primeros 25 ms
                    float soplido = enSilaba < 1200 ? (float) jota.paso(azar.nextFloat() * 2.0F - 1.0F) * 0.5F * (1.0F - enSilaba / 1200.0F) : 0.0F;
                    faseGlotis += f0 / FRECUENCIA;
                    if (faseGlotis >= 1.0D) faseGlotis -= 1.0D;
                    double pulso = 1.0D - 2.0D * faseGlotis;
                    double vocal = f1.paso(pulso) * 0.6D + f2.paso(pulso) * 0.4D;
                    r = (float) (vocal * 0.25D * env) + soplido * 0.3F;
                } else if (enSilaba == SILABA) f0 *= 0.96D;
                x[i] = x[i] * 0.5F + r;
                if (++pos >= silabas * (SILABA + HUECO)) pos = -1;
            }
        }

        public boolean riendo() {
            return pos >= 0;
        }
    }

    /** Un resonador de dos polos (una formante): realza las frecuencias cerca de {@code centro}. */
    static final class Resonador {
        private final double a1, a2, g;
        private double y1, y2;

        Resonador(double centro, double ancho) {
            double r = Math.exp(-Math.PI * ancho / FRECUENCIA);
            a1 = 2.0D * r * Math.cos(2.0D * Math.PI * centro / FRECUENCIA);
            a2 = -r * r;
            g = 1.0D - r;
        }

        double paso(double x) {
            double y = g * x + a1 * y1 + a2 * y2;
            y2 = y1;
            y1 = y;
            return y;
        }
    }
}
