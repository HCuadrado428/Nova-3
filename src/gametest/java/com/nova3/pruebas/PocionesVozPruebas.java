package com.nova3.pruebas;

import com.mojang.authlib.GameProfile;
import com.nova3.Nova3;
import com.nova3.config.Config;
import com.nova3.pociones.Pociones;
import com.nova3.pociones.PocionNova;
import com.nova3.pociones.TicPociones;
import com.nova3.pociones.VocesPociones;
import com.nova3.pociones.voz.CadenaVoz;
import com.nova3.pociones.voz.ChatVoz;
import com.nova3.pociones.voz.EfectosVoz;
import com.nova3.pociones.voz.Hablantes;
import com.nova3.pociones.voz.TipoVoz;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FilterMask;
import net.minecraft.network.chat.MessageSignature;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.network.chat.SignedMessageBody;
import net.minecraft.network.chat.SignedMessageLink;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionBrewing;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Las pociones de voz (tanda 2). El procesado del audio se prueba en Java puro: entra PCM y sale PCM con la propiedad
 * esperada (tono, eco, cortes, repeticiones, risas...), del mismo largo y sin desbordarse; los topes del servidor, con un
 * códec de mentira (el Opus de verdad es del chat de voz, que en las pruebas no está). El chat transformado, también por
 * el decorador del servidor y con un mensaje firmado (que no se toca). Y lo de siempre: recetas, interruptores, PvP,
 * leche, muerte y el hipo de la borrachera.
 */
public class PocionesVozPruebas implements FabricGameTest {

    private static final int F = EfectosVoz.FRECUENCIA;

    private static void comprobar(boolean condicion, String mensaje) {
        if (!condicion) throw new GameTestAssertException(mensaje);
    }

    private static ServerPlayer jugador(GameTestHelper h, String nombre) {
        ServerPlayer j = FakePlayer.get(h.getLevel(), new GameProfile(UUID.nameUUIDFromBytes(("voz_" + nombre).getBytes()), nombre));
        j.removeAllEffects();
        TicPociones.tic(j);
        Vec3 c = h.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        j.setPos(c.x, c.y, c.z);
        return j;
    }

    private static void dar(ServerPlayer j, PocionNova p, int nivel) {
        comprobar(j.addEffect(new MobEffectInstance(p.efecto, 2000, nivel)), "no se le puede poner " + p);
    }

    // ------------------------------------------------------------------ utilidades de audio

    private static float[] seno(double hz, int n, double amp) {
        float[] x = new float[n];
        for (int i = 0; i < n; i++) x[i] = (float) (amp * Math.sin(2.0D * Math.PI * hz * i / F));
        return x;
    }

    /** Pasa la señal por una cadena en trozos de 20 ms, como llegan los paquetes. */
    private static float[] pasar(CadenaVoz c, float[] entrada) {
        float[] x = entrada.clone();
        float[] b = new float[960];
        for (int o = 0; o + 960 <= x.length; o += 960) {
            System.arraycopy(x, o, b, 0, 960);
            c.procesar(b, 960);
            System.arraycopy(b, 0, x, o, 960);
        }
        return x;
    }

    private static float[] pasar(TipoVoz t, boolean fuerte, float[] entrada) {
        return pasar(new CadenaVoz(t.clave(fuerte), new Random(1)), entrada);
    }

    /** La frecuencia entre a y b, por los cruces por cero de subida (interpolados). */
    private static double frecuencia(float[] x, int a, int b) {
        double primero = -1, ultimo = -1;
        int cruces = 0;
        for (int i = a + 1; i < b; i++)
            if (x[i - 1] < 0 && x[i] >= 0) {
                double t = i - 1 + (-x[i - 1]) / (x[i] - x[i - 1]);
                if (primero < 0) primero = t;
                ultimo = t;
                cruces++;
            }
        return cruces < 2 ? 0 : (cruces - 1) * (double) F / (ultimo - primero);
    }

    /** La amplitud de una frecuencia (Goertzel) entre a y b. */
    private static double amplitud(float[] x, int a, int b, double hz) {
        double w = 2.0D * Math.PI * hz / F, c = 2.0D * Math.cos(w), s1 = 0, s2 = 0;
        for (int i = a; i < b; i++) {
            double s = x[i] + c * s1 - s2;
            s2 = s1;
            s1 = s;
        }
        return 2.0D * Math.sqrt(Math.max(0, s1 * s1 + s2 * s2 - c * s1 * s2)) / (b - a);
    }

    private static float rms(float[] x, int a, int b) {
        return EfectosVoz.volumen(Arrays.copyOfRange(x, a, b), b - a);
    }

    // ------------------------------------------------------------------ audio puro

    @GameTest(template = EMPTY_STRUCTURE)
    public void helioYArdillaSubenElTono(GameTestHelper h) {
        float[] s = seno(200.0D, F * 2, 0.5D);
        double helio = frecuencia(pasar(TipoVoz.HELIO, false, s), F / 2, F * 2);
        double fuerte = frecuencia(pasar(TipoVoz.HELIO, true, s), F / 2, F * 2);
        double ardilla = frecuencia(pasar(TipoVoz.ARDILLA, false, s), F / 2, F * 2);
        comprobar(Math.abs(helio - 300.0D) < 300.0D * 0.15D, "el helio no sube el tono a ×1,5: " + helio + " Hz");
        comprobar(Math.abs(fuerte - 360.0D) < 360.0D * 0.15D, "el helio fuerte no sube el tono a ×1,8: " + fuerte + " Hz");
        comprobar(Math.abs(ardilla - 400.0D) < 400.0D * 0.15D, "la ardilla no sube una octava: " + ardilla + " Hz");
        comprobar(rms(pasar(TipoVoz.HELIO, false, s), F / 2, F * 2) > 0.15F, "el helio deja la voz demasiado baja");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void borracheraArrastraYDesafina(GameTestHelper h) {
        float[] y = pasar(TipoVoz.BORRACHERA, false, seno(300.0D, F * 4, 0.5D));
        double min = Double.MAX_VALUE, max = 0, suma = 0;
        int n = 0;
        for (int a = F / 2; a + F / 10 <= y.length; a += F / 10) {
            double f = frecuencia(y, a, a + F / 10);
            min = Math.min(min, f);
            max = Math.max(max, f);
            suma += f;
            n++;
        }
        double media = suma / n;
        comprobar(media < 300.0D * 0.97D && media > 300.0D * 0.85D, "la borrachera no arrastra (un poco más grave): " + media + " Hz");
        comprobar(max - min > 10.0D, "la borrachera no desafina (el tono no se mueve): " + min + "–" + max + " Hz");
        // apagada: los agudos bajan
        float[] agudo = pasar(TipoVoz.BORRACHERA, false, seno(6000.0D, F, 0.5D));
        comprobar(rms(agudo, F / 2, F) < 0.2F, "la borrachera no apaga los agudos: " + rms(agudo, F / 2, F));
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void robotModulaEnAnillo(GameTestHelper h) {
        float[] y = pasar(TipoVoz.ROBOT, false, seno(500.0D, F, 0.5D));
        double centro = amplitud(y, F / 5, F, 500.0D), abajo = amplitud(y, F / 5, F, 500.0D - EfectosVoz.Robot.PORTADORA),
                arriba = amplitud(y, F / 5, F, 500.0D + EfectosVoz.Robot.PORTADORA), lejos = amplitud(y, F / 5, F, 300.0D);
        comprobar(abajo > centro * 0.3D && arriba > centro * 0.3D, "el robot no modula: " + centro + " / " + abajo + " / " + arriba);
        comprobar(lejos < centro * 0.05D, "el robot mete ruido donde no toca: " + lejos);
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void ecoRepiteCadaVezMasFlojo(GameTestHelper h) {
        float[] impulso = new float[F];
        impulso[0] = 1.0F;
        float[] y = pasar(TipoVoz.ECO, false, impulso);
        int d = EfectosVoz.Eco.RETRASO;
        float m = EfectosVoz.Eco.MEZCLA, r = EfectosVoz.Eco.REALIMENTA;
        comprobar(y[0] == 1.0F, "el eco cambia lo que se dice: " + y[0]);
        comprobar(Math.abs(y[d] - m) < 1e-4F && Math.abs(y[2 * d] - m * r) < 1e-4F && Math.abs(y[3 * d] - m * r * r) < 1e-4F,
                "los ecos no están donde tocan: " + y[d] + " " + y[2 * d] + " " + y[3 * d]);
        double resto = 0;
        for (int i = 1; i < y.length; i++)
            if (i % d != 0) resto += Math.abs(y[i]);
        comprobar(resto < 1e-3D, "el eco mete sonido entre repeticiones: " + resto);
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void ventiladorEntrecorta(GameTestHelper h) {
        float[] y = pasar(TipoVoz.VENTILADOR, false, seno(500.0D, F * 2, 0.5D));
        int bloque = F / 200;
        float max = 0, min = 1;
        int cambios = 0;
        boolean alto = true;
        for (int a = 0; a + bloque <= y.length; a += bloque) {
            float v = rms(y, a, a + bloque);
            max = Math.max(max, v);
            min = Math.min(min, v);
            boolean ahora = v > 0.2F;
            if (ahora && !alto) cambios++;
            alto = ahora;
        }
        comprobar(max > min * 4.0F, "el ventilador no corta la voz: " + min + "–" + max);
        double porSegundo = cambios / 2.0D;
        comprobar(Math.abs(porSegundo - EfectosVoz.Ventilador.PASADAS) <= 2.0D, "el ventilador no corta unas 13 veces por segundo: " + porSegundo);
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void tartamudeoRepiteSilabas(GameTestHelper h) {
        // una señal que nunca se repite sola: un barrido de tono
        float[] x = new float[F * 2];
        for (int i = 0; i < x.length; i++) x[i] = (float) (0.4D * Math.sin(2.0D * Math.PI * (150.0D + i * 0.01D) * i / F));
        CadenaVoz c = new CadenaVoz(TipoVoz.TARTAMUDEO.clave(false), new Random(9));
        EfectosVoz.Tartamudeo t = (EfectosVoz.Tartamudeo) c.proceso(TipoVoz.TARTAMUDEO);
        float[] y = x.clone(), b = new float[960];
        int o = 9600, hechasAntes = -1, largo = 0;
        for (int p = 0; p + 960 <= y.length; p += 960) {
            if (p == o) {
                hechasAntes = t.hechas;
                t.forzar();
            }
            System.arraycopy(y, p, b, 0, 960);
            c.procesar(b, 960);
            System.arraycopy(b, 0, y, p, 960);
            if (p == o) largo = t.largo();
        }
        comprobar(t.hechas > hechasAntes, "forzado, no tartamudea");
        comprobar(largo >= 3840 && largo <= 6720, "la sílaba repetida no mide 80–140 ms: " + largo);
        // lo que sale al empezar es lo que acababa de decir (la sílaba de antes), no lo que dice ahora
        double error = 0, distinto = 0;
        for (int k = 300; k < largo - 300; k++) {
            error += Math.abs(y[o + k] - x[o - largo + k]);
            distinto += Math.abs(x[o + k] - x[o - largo + k]);
        }
        comprobar(error < distinto * 0.05D, "no repite la sílaba: " + error + " (si no repitiera, " + distinto + ")");
        // y un corte después
        int corte = o + largo + 200;
        comprobar(rms(y, corte, corte + 1000) < 0.01F, "no hay corte entre repeticiones: " + rms(y, corte, corte + 1000));
        comprobar(y.length == x.length, "cambia la duración");
        // en silencio no tartamudea
        CadenaVoz callado = new CadenaVoz(TipoVoz.TARTAMUDEO.clave(true), new Random(3));
        EfectosVoz.Tartamudeo tc = (EfectosVoz.Tartamudeo) callado.proceso(TipoVoz.TARTAMUDEO);
        pasar(callado, new float[F * 5]);
        comprobar(tc.hechas == 0, "tartamudea en silencio");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void risaMeteJajasAlHablar(GameTestHelper h) {
        CadenaVoz c = new CadenaVoz(TipoVoz.RISA.clave(false), new Random(4));
        EfectosVoz.Risa r = (EfectosVoz.Risa) c.proceso(TipoVoz.RISA);
        float[] silencio = pasar(c, new float[F * 10]);
        comprobar(r.risas == 0 && rms(silencio, 0, silencio.length) == 0.0F, "se ríe sin hablar");
        r.forzar();
        float[] risa = pasar(c, new float[F]);
        comprobar(r.risas == 1 && rms(risa, 0, F / 2) > 0.03F, "forzada, no se oye la risa: " + rms(risa, 0, F / 2));
        // con su tono: el pulso de la voz (250–310 Hz) se ve en los cruces por cero de la vocal filtrada... basta con que tenga
        // cortes entre «ja» y «ja»
        float minimo = 1;
        for (int a = 0; a + 480 <= F / 2; a += 480) minimo = Math.min(minimo, rms(risa, a, a + 480));
        comprobar(minimo < 0.01F, "la risa no tiene «ja» separados");
        // hablando un rato, se ríe sola
        CadenaVoz otra = new CadenaVoz(TipoVoz.RISA.clave(false), new Random(5));
        pasar(otra, seno(220.0D, F * 12, 0.3D));
        comprobar(((EfectosVoz.Risa) otra.proceso(TipoVoz.RISA)).risas >= 1, "hablando 12 segundos no se ríe nunca");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void sinDesbordarseNiCambiarElLargo(GameTestHelper h) {
        int todas = 0;
        for (TipoVoz t : TipoVoz.values()) todas = t.poner(todas, true);
        comprobar(TipoVoz.cuantas(CadenaVoz.recortar(todas)) == CadenaVoz.MAX_EFECTOS, "no se recortan las voces a " + CadenaVoz.MAX_EFECTOS);
        // fuerte y positivo por el eco (que suma) y la risa: nunca da la vuelta a negativo
        int suma = TipoVoz.ECO.poner(TipoVoz.RISA.clave(true), false);
        CadenaVoz c = new CadenaVoz(suma, new Random(2));
        ((EfectosVoz.Risa) c.proceso(TipoVoz.RISA)).forzar();
        short[] dc = new short[960];
        Arrays.fill(dc, (short) 30000);
        for (int k = 0; k < 100; k++) {
            short[] s = c.procesar(dc);
            comprobar(s.length == 960, "cambia el largo del paquete");
            for (short v : s) comprobar(v >= 0, "se desborda y da la vuelta: " + v);
        }
        // todas a la vez con lo más fuerte posible: del mismo largo y sin romperse
        CadenaVoz todo = new CadenaVoz(todas, new Random(1));
        short[] cuadrada = new short[960];
        for (int i = 0; i < 960; i++) cuadrada[i] = (i / 40) % 2 == 0 ? Short.MAX_VALUE : Short.MIN_VALUE;
        for (int k = 0; k < 200; k++) comprobar(todo.procesar(cuadrada).length == 960, "cambia el largo");
        comprobar(CadenaVoz.aCorto(5.0F) == Short.MAX_VALUE && CadenaVoz.aCorto(-5.0F) == Short.MIN_VALUE, "no se recorta");
        // un trozo enorme sale tal cual (tope de trabajo)
        short[] enorme = new short[CadenaVoz.MAX_MUESTRAS + 1];
        comprobar(todo.procesar(enorme) == enorme, "un trozo enorme se procesa");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void cuestaPocoPorPaquete(GameTestHelper h) {
        int todas = 0;
        for (TipoVoz t : TipoVoz.values()) todas = t.poner(todas, true);
        CadenaVoz c = new CadenaVoz(todas, new Random(1));
        short[] p = new short[960];
        for (int i = 0; i < 960; i++) p[i] = (short) (12000 * Math.sin(i * 0.05D));
        for (int k = 0; k < 2000; k++) c.procesar(p);
        long t0 = System.nanoTime();
        int n = 3000;
        for (int k = 0; k < n; k++) c.procesar(p);
        double us = (System.nanoTime() - t0) / 1000.0D / n;
        Nova3.LOG.info("Pociones de voz: {} µs por paquete de 20 ms con {} efectos (sin contar Opus)", String.format("%.1f", us), CadenaVoz.MAX_EFECTOS);
        comprobar(us < 2000.0D, "procesar un paquete cuesta demasiado: " + us + " µs");
        h.succeed();
    }

    // ------------------------------------------------------------------ topes del servidor (códec de mentira)

    /** «Opus» de mentira: los bytes son las muestras tal cual. Cuenta cuántos se crean y se cierran. */
    private static final class CodecFalso implements Hablantes.Codec {
        static final AtomicInteger creados = new AtomicInteger(), cerrados = new AtomicInteger();
        final long dormir;

        CodecFalso(long dormirMs) {
            this.dormir = dormirMs;
            creados.incrementAndGet();
        }

        @Override
        public short[] decodificar(byte[] opus) {
            if (dormir > 0) try {
                Thread.sleep(dormir);
            } catch (InterruptedException ignorar) {
                Thread.currentThread().interrupt();
            }
            short[] s = new short[opus.length / 2];
            for (int i = 0; i < s.length; i++) s[i] = (short) ((opus[2 * i] & 0xFF) | opus[2 * i + 1] << 8);
            return s;
        }

        @Override
        public byte[] codificar(short[] pcm) {
            byte[] b = new byte[pcm.length * 2];
            for (int i = 0; i < pcm.length; i++) {
                b[2 * i] = (byte) pcm[i];
                b[2 * i + 1] = (byte) (pcm[i] >> 8);
            }
            return b;
        }

        @Override
        public void cerrar() {
            cerrados.incrementAndGet();
        }
    }

    private static byte[] paquete() {
        byte[] b = new byte[1920];
        for (int i = 0; i < 960; i++) {
            short v = (short) (8000 * Math.sin(i * 0.1D));
            b[2 * i] = (byte) v;
            b[2 * i + 1] = (byte) (v >> 8);
        }
        return b;
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void topesDelAudioEnElServidor(GameTestHelper h) {
        UUID ana = UUID.randomUUID(), beto = UUID.randomUUID(), caro = UUID.randomUUID();
        int robot = TipoVoz.ROBOT.clave(false);
        long s = Hablantes.SEGUNDO_NS;
        // sin voz: ni se decodifica ni se crea nada
        int antes = CodecFalso.creados.get();
        Hablantes hs = new Hablantes(() -> new CodecFalso(0));
        byte[] p = paquete();
        comprobar(hs.procesar(ana, 0, p, 0) == null && CodecFalso.creados.get() == antes, "se toca el audio de quien no lleva voz");
        byte[] r = hs.procesar(ana, robot, p, 0);
        comprobar(r != null && r.length == p.length && !Arrays.equals(r, p), "con voz no se cambia el audio");
        comprobar(hs.procesar(ana, robot, new byte[0], 10) == null, "un paquete vacío se toca");
        // tope de gente a la vez
        hs.maxHablantes = 1;
        comprobar(hs.procesar(beto, robot, p, 20) == null, "pasa del tope de gente a la vez");
        comprobar(hs.procesar(ana, robot, p, 20) != null, "el que ya estaba deja de oírse cambiado");
        comprobar(hs.procesar(beto, robot, p, 2 * s) != null, "callado el otro, sigue sin caber");
        // al acabarse la poción se cierra su códec
        int cerradosAntes = CodecFalso.cerrados.get();
        hs.procesar(beto, 0, p, 2 * s + 10);
        comprobar(CodecFalso.cerrados.get() == cerradosAntes + 1, "al acabarse la voz no se cierra su códec");
        // quien deja de hablar se olvida
        hs.procesar(caro, 0, p, 20 * s);
        comprobar(hs.cuantos() == 0, "no se olvida a quien deja de hablar: " + hs.cuantos());
        // tope por segundo entre todos
        hs.maxHablantes = 8;
        hs.nsPorSegundo = 1;
        comprobar(hs.procesar(ana, robot, p, 30 * s) != null, "el primero del segundo no pasa");
        comprobar(hs.procesar(ana, robot, p, 30 * s + 20_000_000L) == null, "pasa del trabajo por segundo");
        comprobar(hs.procesar(ana, robot, p, 31 * s + 20_000_000L) != null, "al segundo siguiente no vuelve");
        // tope por paquete: uno lento se queda sin efecto un rato (los primeros no cuentan)
        Hablantes lento = new Hablantes(() -> new CodecFalso(12));
        lento.nsPorPaquete = 5_000_000L;
        long t = 0;
        for (int k = 0; k <= Hablantes.CALENTAR; k++, t += 20_000_000L)
            comprobar(lento.procesar(ana, robot, p, t) != null, "un paquete lento del principio ya cuenta");
        comprobar(lento.procesar(ana, robot, p, t) == null, "tras uno lento sigue procesándose");
        comprobar(lento.procesar(ana, robot, p, t + Hablantes.CASTIGO_NS + 1) != null, "pasado el castigo no vuelve");
        long[] cuentas = lento.cuentas();
        comprobar(cuentas[0] > 0 && cuentas[1] > 0 && cuentas[3] >= 10_000_000L, "las cuentas no cuadran: " + Arrays.toString(cuentas));
        lento.cerrarTodo();
        hs.cerrarTodo();
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void elPluginSoloCambiaALosQueLlevanVoz(GameTestHelper h) {
        UUID con = UUID.randomUUID(), sin = UUID.randomUUID();
        byte[] p = paquete();
        try {
            comprobar(VocesPociones.alHablar(con, p) == null, "sin chat de voz se toca el audio");
            VocesPociones.conectar(() -> new CodecFalso(0));
            VocesPociones.fijarPublicadas(Map.of(con, TipoVoz.ECO.poner(TipoVoz.HELIO.clave(false), false)));
            byte[] r = VocesPociones.alHablar(con, p);
            comprobar(r != null && r.length == p.length && !Arrays.equals(r, p), "a quien lleva voz no se le cambia");
            comprobar(VocesPociones.alHablar(sin, p) == null, "se toca el audio de quien no lleva voz");
        } finally {
            VocesPociones.desconectar();
            VocesPociones.fijarPublicadas(Map.of());
        }
        h.succeed();
    }

    // ------------------------------------------------------------------ chat

    @GameTest(template = EMPTY_STRUCTURE)
    public void chatTransformadoPorCadaVoz(GameTestHelper h) {
        String m = "Hola, qué tal estás hoy";
        for (int semilla = 0; semilla < 20; semilla++) {
            Random r = new Random(semilla);
            String t = ChatVoz.transformar(m, TipoVoz.TARTAMUDEO.clave(true), r);
            comprobar(t.replaceAll("\\p{L}+-", "").equals(m), "el tartamudeo cambia algo más que repetir: " + t);
            comprobar(ChatVoz.transformar(m, TipoVoz.BORRACHERA.clave(false), r).contains("*hic*"), "la borrachera no tiene hipo");
            comprobar(ChatVoz.transformar(m, TipoVoz.HELIO.clave(false), r).endsWith("~"), "el helio no estira");
            String risa = ChatVoz.transformar(m, TipoVoz.RISA.clave(false), r);
            comprobar(risa.startsWith("Hola") && risa.matches("(?s).* (ja){3,}"), "la risa no se ríe: " + risa);
        }
        // el tartamudeo, alguna vez, repite
        boolean repite = false;
        for (int semilla = 0; semilla < 20 && !repite; semilla++)
            repite = ChatVoz.transformar(m, TipoVoz.TARTAMUDEO.clave(false), new Random(semilla)).matches(".*(\\p{L}+)-\\1.*");
        comprobar(repite, "el tartamudeo nunca repite");
        comprobar(ChatVoz.transformar(m, TipoVoz.ROBOT.clave(false), new Random(1)).equals("HOLA. QUÉ. TAL. ESTÁS. HOY. *BIP*"),
                "el robot: " + ChatVoz.transformar(m, TipoVoz.ROBOT.clave(false), new Random(1)));
        comprobar(ChatVoz.transformar(m, TipoVoz.ECO.clave(false), new Random(1)).equals(m + "... hoy... hoy"), "el eco no repite la última palabra");
        comprobar(ChatVoz.transformar(m, TipoVoz.ARDILLA.clave(false), new Random(1)).equals("Hola,QuéTalEstásHoy!!"), "la ardilla no va deprisa");
        comprobar(ChatVoz.transformar(m, TipoVoz.VENTILADOR.clave(false), new Random(1)).equals("hOlA, qUé TaL eStÁs HoY"), "el ventilador no entrecorta");
        comprobar(ChatVoz.transformar(m, 0, new Random(1)).equals(m), "sin voz cambia el texto");
        // nunca se pasa de largo
        int todas = 0;
        for (TipoVoz t : TipoVoz.values()) todas = t.poner(todas, true);
        String largo = "palabra ".repeat(60);
        comprobar(ChatVoz.transformar(largo, todas, new Random(1)).length() <= ChatVoz.MAX_LARGO, "el chat transformado se pasa de largo");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void chatFirmadoSeRespeta(GameTestHelper h) {
        MinecraftServer s = h.getLevel().getServer();
        ServerPlayer ana = jugador(h, "firma_ana"), beto = jugador(h, "firma_beto");
        dar(ana, Pociones.ROBOT, 0);
        // un mensaje firmado como el que manda el cliente (la firma es de mentira: solo importa que no se toque)
        byte[] firma = new byte[256];
        for (int i = 0; i < firma.length; i++) firma[i] = (byte) i;
        MessageSignature sello = new MessageSignature(firma);
        PlayerChatMessage original = new PlayerChatMessage(SignedMessageLink.unsigned(ana.getUUID()), sello,
                SignedMessageBody.unsigned("hola que tal"), null, FilterMask.PASS_THROUGH);
        // lo mismo que hace el juego al recibirlo: decorar y ponerlo aparte, sin firmar
        Component decorado = s.getChatDecorator().decorate(ana, original.decoratedContent()).join();
        PlayerChatMessage sale = original.withUnsignedContent(decorado);
        comprobar(sale.decoratedContent().getString().equals("HOLA. QUE. TAL. *BIP*"), "el chat del robot no cambia: " + sale.decoratedContent().getString());
        comprobar(sale.signedContent().equals("hola que tal") && sale.signedBody().equals(original.signedBody()), "se toca el texto firmado");
        comprobar(sello.equals(sale.signature()), "se toca la firma");
        comprobar(sale.unsignedContent() != null, "lo cambiado no va aparte");
        // sin voz, nada (ni la marca de «modificado»)
        PlayerChatMessage deBeto = new PlayerChatMessage(SignedMessageLink.unsigned(beto.getUUID()), sello,
                SignedMessageBody.unsigned("hola"), null, FilterMask.PASS_THROUGH);
        Component igual = s.getChatDecorator().decorate(beto, deBeto.decoratedContent()).join();
        comprobar(deBeto.withUnsignedContent(igual).unsignedContent() == null, "el chat de quien no lleva voz sale como modificado");
        // con el chat de las voces apagado, o la poción apagada, tampoco
        try {
            Config.SERVIDOR.fijar(VocesPociones.CHAT, "false");
            comprobar(s.getChatDecorator().decorate(ana, Component.literal("hola")).join().getString().equals("hola"), "apagado, cambia el chat");
            Config.SERVIDOR.fijar(VocesPociones.CHAT, "true");
            Config.SERVIDOR.fijar(Pociones.ROBOT.clave(), "false");
            comprobar(s.getChatDecorator().decorate(ana, Component.literal("hola")).join().getString().equals("hola"), "con la poción apagada, cambia el chat");
        } finally {
            Config.SERVIDOR.fijar(VocesPociones.CHAT, "true");
            Config.SERVIDOR.fijar(Pociones.ROBOT.clave(), "true");
        }
        h.succeed();
    }

    // ------------------------------------------------------------------ recetas, interruptores, PvP, leche y muerte

    private static final List<PocionNova> VOZ = List.of(Pociones.HELIO, Pociones.ARDILLA, Pociones.TARTAMUDEO, Pociones.VENTILADOR,
            Pociones.BORRACHERA, Pociones.ROBOT, Pociones.ECO, Pociones.RISA);

    private static ItemStack botella(Item tipo, Potion p) {
        return PotionUtils.setPotion(new ItemStack(tipo), p);
    }

    private static Potion destilar(Potion de, Item ingrediente, Item tipo) {
        ItemStack r = PotionBrewing.mix(new ItemStack(ingrediente), botella(tipo, de));
        comprobar(r.is(tipo), "al destilar cambia el tipo de botella: " + r);
        return PotionUtils.getPotion(r);
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void recetasDeLaTanda2(GameTestHelper h) {
        Object[][] tabla = {{Pociones.HELIO, Items.WHITE_WOOL}, {Pociones.ARDILLA, Items.SWEET_BERRIES}, {Pociones.TARTAMUDEO, Items.REPEATER},
                {Pociones.VENTILADOR, Items.IRON_BARS}, {Pociones.BORRACHERA, Items.WHEAT}, {Pociones.ROBOT, Items.COPPER_INGOT},
                {Pociones.ECO, Items.AMETHYST_SHARD}, {Pociones.RISA, Items.FEATHER}};
        List<Item> usados = new ArrayList<>();
        for (Object[] f : tabla) {
            PocionNova p = (PocionNova) f[0];
            Item ing = (Item) f[1];
            comprobar(!p.esSoloAdmin(), p + " es de admin");
            comprobar(!usados.contains(ing), "dos pociones con el mismo ingrediente: " + ing);
            usados.add(ing);
            comprobar(destilar(Potions.AWKWARD, ing, Items.POTION) == p.normal(), "rara + " + ing + " no da " + p);
            comprobar(destilar(Potions.AWKWARD, ing, Items.SPLASH_POTION) == p.normal(), "en arrojadiza, rara + " + ing + " no da " + p);
            comprobar(destilar(p.normal(), Items.REDSTONE, Items.POTION) == p.larga(), p + " + redstone no da la larga");
            if (p.fuerte() != null) comprobar(destilar(p.normal(), Items.GLOWSTONE_DUST, Items.POTION) == p.fuerte(), p + " + piedra luminosa no da la fuerte");
            comprobar(!PotionBrewing.hasMix(botella(Items.POTION, Potions.WATER), new ItemStack(ing)), "agua + " + ing + " hace algo");
            for (Potion vanilla : List.of(Potions.MUNDANE, Potions.THICK))
                comprobar(!PotionBrewing.hasMix(botella(Items.POTION, vanilla), new ItemStack(ing)), vanilla + " + " + ing + " hace algo");
            comprobar(PotionUtils.getColor(botella(Items.POTION, p.normal())) == p.efecto.getColor(), p + " no tiene el color de su efecto");
        }
        // ningún ingrediente choca con las otras pociones de Nova 3
        for (PocionNova otra : Pociones.todas())
            if (!VOZ.contains(otra) && otra.normal() != null)
                for (Item ing : usados)
                    comprobar(destilar(Potions.AWKWARD, ing, Items.POTION) != otra.normal(), ing + " también hace " + otra);
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void pvpLeLecheMuerteEInterruptores(GameTestHelper h) {
        MinecraftServer s = h.getLevel().getServer();
        ServerPlayer ana = jugador(h, "reglas_ana"), beto = jugador(h, "reglas_beto");
        boolean pvp = s.isPvpAllowed();
        try {
            s.setPvpAllowed(false);
            for (PocionNova p : VOZ) {
                comprobar(p.efecto.getCategory() != MobEffectCategory.BENEFICIAL, p + " cuenta como buena (se tiraría sin PvP)");
                comprobar(Pociones.vetadaPorPvp(ana, new MobEffectInstance(p.efecto, 200), beto), "sin PvP, " + p + " de otro jugador vale");
                comprobar(!Pociones.vetadaPorPvp(ana, new MobEffectInstance(p.efecto, 200), ana), "la tuya propia de " + p + " no vale");
            }
        } finally {
            s.setPvpAllowed(pvp);
        }
        for (PocionNova p : VOZ) dar(ana, p, 0);
        comprobar(TipoVoz.cuantas(VocesPociones.clave(ana)) == 8, "no se ven todas sus voces: " + VocesPociones.clave(ana));
        dar(ana, Pociones.HELIO, 1);
        comprobar(TipoVoz.HELIO.fuerteEn(VocesPociones.clave(ana)), "la fuerte no se nota");
        // la leche
        ana.removeAllEffects();
        comprobar(VocesPociones.clave(ana) == 0, "tras la leche sigue con voz");
        comprobar(VocesPociones.decorar(ana, Component.literal("hola")).getString().equals("hola"), "tras la leche sigue cambiando el chat");
        // la muerte
        Pig cerdo = h.spawn(EntityType.PIG, new Vec3(3.5D, 2.0D, 3.5D));
        cerdo.addEffect(new MobEffectInstance(Pociones.BORRACHERA.efecto, 2000));
        comprobar(VocesPociones.clave(cerdo) != 0, "el cerdo no está borracho");
        cerdo.kill();
        comprobar(VocesPociones.clave(cerdo) == 0, "al morir sigue borracho");
        // el interruptor
        dar(ana, Pociones.ECO, 0);
        try {
            Config.SERVIDOR.fijar(Pociones.ECO.clave(), "false");
            comprobar(VocesPociones.clave(ana) == 0, "apagada, el eco sigue en la voz");
            TicPociones.tic(ana);
            comprobar(!ana.hasEffect(Pociones.ECO.efecto), "apagada, no se le quita");
        } finally {
            Config.SERVIDOR.fijar(Pociones.ECO.clave(), "true");
        }
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void borracheraDaHipo(GameTestHelper h) {
        ServerPlayer ana = jugador(h, "hipo_ana");
        int antes = VocesPociones.hipos;
        for (int k = 0; k < 400; k++) TicPociones.tic(ana);
        comprobar(VocesPociones.hipos == antes, "sin borrachera hay hipo");
        dar(ana, Pociones.BORRACHERA, 0);
        for (int k = 0; k < 400; k++) TicPociones.tic(ana);
        int con = VocesPociones.hipos - antes;
        comprobar(con >= 1 && con <= 400 / VocesPociones.HIPO_MIN + 1, "en 20 segundos de borrachera, hipos raros: " + con);
        ana.removeAllEffects();
        int fin = VocesPociones.hipos;
        for (int k = 0; k < 400; k++) TicPociones.tic(ana);
        comprobar(VocesPociones.hipos == fin, "acabada la borrachera sigue el hipo");
        h.succeed();
    }
}
