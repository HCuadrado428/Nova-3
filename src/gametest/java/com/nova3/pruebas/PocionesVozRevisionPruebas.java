package com.nova3.pruebas;

import com.mojang.authlib.GameProfile;
import com.nova3.Nova3;
import com.nova3.pociones.Pociones;
import com.nova3.pociones.PocionNova;
import com.nova3.pociones.PocionesRed;
import com.nova3.pociones.TicPociones;
import com.nova3.pociones.VocesPociones;
import com.nova3.pociones.voz.ChatVoz;
import com.nova3.pociones.voz.EfectosVoz;
import com.nova3.pociones.voz.Hablantes;
import com.nova3.pociones.voz.TipoVoz;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FilterMask;
import net.minecraft.network.chat.MessageSignature;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.network.chat.SignedMessageBody;
import net.minecraft.network.chat.SignedMessageLink;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * La revisión de las pociones de voz: el presupuesto decide a quién se admite (nunca se trocea la voz de nadie), los
 * castigos solo si el problema se repite, los fallos dejan una lápida, todo el trabajo se cuenta, el silencio y los
 * castigos empiezan de cero, nada se crea tras cerrar; el Opus de verdad (si el chat de voz está en las pruebas); el chat
 * con estilos, solo el público y {@code /me}, y el original en el registro; y el hipo por paquete al cliente.
 */
public class PocionesVozRevisionPruebas implements FabricGameTest {

    private static final long MS = 1_000_000L, S = Hablantes.SEGUNDO_NS, PAQ = 20 * MS;
    private static final int ROBOT = TipoVoz.ROBOT.clave(false);

    private static void comprobar(boolean condicion, String mensaje) {
        if (!condicion) throw new GameTestAssertException(mensaje);
    }

    // ------------------------------------------------------------------ códec de mentira con reloj de mentira

    /** El reloj con el que {@link Hablantes} mide el trabajo: solo avanza cuando el códec «trabaja». */
    private static final class Reloj implements LongSupplier {
        long t;

        @Override
        public long getAsLong() {
            return t;
        }
    }

    /** Crea códecs de mentira («Opus» = las muestras tal cual) y cuenta lo que pasa. */
    private static final class Fabrica implements Supplier<Hablantes.Codec> {
        final Reloj reloj = new Reloj();
        final AtomicInteger creados = new AtomicInteger(), cerrados = new AtomicInteger(), reinicios = new AtomicInteger(),
                intentos = new AtomicInteger();
        /** Lo que tarda cada paquete y crear un códec (ns del reloj de mentira). */
        volatile long coste, costeCrear;
        volatile boolean fallaCrear, fallaDecodificar;

        @Override
        public Hablantes.Codec get() {
            intentos.incrementAndGet();
            reloj.t += costeCrear;
            if (fallaCrear) throw new IllegalStateException("sin Opus");
            creados.incrementAndGet();
            return new Falso();
        }

        int abiertos() {
            return creados.get() - cerrados.get();
        }

        final class Falso implements Hablantes.Codec {
            boolean cerrado;

            @Override
            public short[] decodificar(byte[] opus) {
                comprobar(!cerrado, "se usa un códec cerrado");
                reloj.t += coste;
                if (fallaDecodificar) throw new IllegalArgumentException("paquete roto");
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
            public void reiniciar() {
                reinicios.incrementAndGet();
            }

            @Override
            public void cerrar() {
                comprobar(!cerrado, "se cierra dos veces el mismo códec");
                cerrado = true;
                cerrados.incrementAndGet();
            }
        }
    }

    private static byte[] paquete(short[] pcm) {
        byte[] b = new byte[pcm.length * 2];
        for (int i = 0; i < pcm.length; i++) {
            b[2 * i] = (byte) pcm[i];
            b[2 * i + 1] = (byte) (pcm[i] >> 8);
        }
        return b;
    }

    private static short[] muestras(byte[] b) {
        short[] s = new short[b.length / 2];
        for (int i = 0; i < s.length; i++) s[i] = (short) ((b[2 * i] & 0xFF) | b[2 * i + 1] << 8);
        return s;
    }

    private static byte[] voz() {
        short[] s = new short[960];
        for (int i = 0; i < 960; i++) s[i] = (short) (8000 * Math.sin(i * 0.1D));
        return paquete(s);
    }

    /** Cuántas veces cambia entre «con efecto» y «sin efecto» una tira de resultados (0 = siempre igual). */
    private static int cambios(List<Boolean> tira) {
        int n = 0;
        for (int i = 1; i < tira.size(); i++)
            if (!tira.get(i).equals(tira.get(i - 1))) n++;
        return n;
    }

    // ------------------------------------------------------------------ presupuesto por hablante

    @GameTest(template = EMPTY_STRUCTURE)
    public void elPresupuestoSacaAUnHablanteEnteroSinTrocear(GameTestHelper h) {
        Fabrica f = new Fabrica();
        Hablantes hs = new Hablantes(f, f.reloj);
        hs.nsPorSegundo = 100 * MS;
        hs.nsPorPaquete = 50 * MS;
        UUID ana = UUID.randomUUID(), beto = UUID.randomUUID();
        byte[] p = voz();
        List<Boolean> deAna = new ArrayList<>(), deBeto = new ArrayList<>();
        // 8 segundos los dos hablando sin parar: Ana cuesta 3 ms por paquete (150 ms/s) y Beto 0,4 ms (20 ms/s)
        for (long t = 0; t < 8 * S; t += PAQ) {
            f.coste = 3 * MS;
            deAna.add(hs.procesar(ana, ROBOT, p, t) != null);
            f.coste = 400_000L;
            deBeto.add(hs.procesar(beto, ROBOT, p, t + MS) != null);
            comprobar(f.abiertos() <= hs.maxHablantes, "más códecs abiertos que plazas: " + f.abiertos());
        }
        long[] c = hs.cuentas();
        comprobar(!deBeto.contains(false), "a Beto, que cabe, se le trocea la voz: " + deBeto);
        comprobar(deAna.get(0) && deAna.contains(false), "a Ana, que se pasa, no se la saca nunca");
        // sacada una vez entera (unos segundos seguidos sin efecto) y de vuelta entera: como mucho 2 cambios por cada vez
        comprobar(cambios(deAna) <= 2 * c[4] && c[4] >= 1, "la voz de Ana va a trozos: " + cambios(deAna) + " cambios, " + c[4] + " sacadas");
        int primeraSinEfecto = deAna.indexOf(false), vuelta = deAna.subList(primeraSinEfecto, deAna.size()).indexOf(true);
        comprobar(vuelta < 0 || vuelta >= Hablantes.PAUSA_NS / PAQ - 1, "Ana vuelve antes de su pausa: " + vuelta + " paquetes");
        if (vuelta > 0) comprobar(f.creados.get() >= 3, "al volver Ana no empieza con un códec nuevo: " + f.creados.get());
        hs.cerrarTodo();
        comprobar(f.abiertos() == 0, "quedan códecs abiertos: " + f.abiertos());
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void laCuotaBajaConLaCargaYVuelveASubir(GameTestHelper h) {
        Fabrica f = new Fabrica();
        Hablantes hs = new Hablantes(f, f.reloj);
        hs.nsPorSegundo = 100 * MS;
        hs.nsPorPaquete = 50 * MS;
        UUID[] gente = new UUID[4];
        for (int i = 0; i < gente.length; i++) gente[i] = UUID.randomUUID();
        byte[] p = voz();
        // cuatro a 1,5 ms por paquete: 300 ms/s, el triple del presupuesto
        f.coste = 1_500_000L;
        int menor = Integer.MAX_VALUE;
        for (long t = 0; t < 6 * S; t += PAQ) {
            for (int i = 0; i < gente.length; i++) hs.procesar(gente[i], ROBOT, p, t + i);
            menor = Math.min(menor, hs.cuota());
        }
        comprobar(menor < gente.length, "con carga no baja la cuota: " + menor);
        comprobar(hs.cuantos() <= hs.cuota(), "más plazas ocupadas que la cuota: " + hs.cuantos() + " / " + hs.cuota());
        // ya sin carga (callados), la cuota vuelve poco a poco
        f.coste = 0;
        for (long t = 6 * S; t < 20 * S; t += S / 2) hs.procesar(gente[0], ROBOT, p, t);
        comprobar(hs.cuota() == hs.maxHablantes, "sin carga la cuota no vuelve: " + hs.cuota());
        hs.cerrarTodo();
        comprobar(f.abiertos() == 0, "quedan códecs abiertos");
        h.succeed();
    }

    // ------------------------------------------------------------------ lentos: solo si se repite

    @GameTest(template = EMPTY_STRUCTURE)
    public void unPicoSueltoNoCastigaYTresDeDiezSi(GameTestHelper h) {
        Fabrica f = new Fabrica();
        Hablantes hs = new Hablantes(f, f.reloj);
        hs.nsPorSegundo = 900 * MS;
        hs.nsPorPaquete = 8 * MS;
        UUID ana = UUID.randomUUID(), beto = UUID.randomUUID();
        byte[] p = voz();
        long t = 0;
        for (int k = 0; k < Hablantes.CALENTAR; k++, t += PAQ) hs.procesar(ana, ROBOT, p, t);
        // un pico (como una pausa del recolector de basura) entre paquetes normales
        f.coste = 30 * MS;
        comprobar(hs.procesar(ana, ROBOT, p, t) != null, "el paquete lento no sale");
        t += PAQ;
        f.coste = MS;
        for (int k = 0; k < 20; k++, t += PAQ) comprobar(hs.procesar(ana, ROBOT, p, t) != null, "un pico suelto castiga");
        // tres lentos de diez: castigo
        for (int k = 0; k < 3; k++, t += PAQ) {
            f.coste = 30 * MS;
            hs.procesar(ana, ROBOT, p, t);
            f.coste = MS;
            t += PAQ;
            hs.procesar(ana, ROBOT, p, t);
        }
        comprobar(hs.procesar(ana, ROBOT, p, t) == null, "tres lentos de diez no castigan");
        comprobar(hs.cuentas()[5] == 1, "no se cuenta el castigo: " + Arrays.toString(hs.cuentas()));
        // un castigado no ocupa plaza: con una sola, cabe otro
        hs.maxHablantes = 1;
        comprobar(hs.cuantos() == 0 && hs.recordados() == 1, "el castigado ocupa plaza: " + hs.cuantos());
        comprobar(f.abiertos() == 0, "el castigado sigue con su códec abierto");
        comprobar(hs.procesar(beto, ROBOT, p, t + MS) != null, "con el otro castigado no cabe nadie");
        // pasado el castigo vuelve con un códec nuevo (si hay sitio)
        hs.maxHablantes = 8;
        int creados = f.creados.get();
        long fin = t + Hablantes.CASTIGO_NS + PAQ;
        comprobar(hs.procesar(ana, ROBOT, p, fin) != null, "pasado el castigo no vuelve");
        comprobar(f.creados.get() == creados + 1, "al volver no empieza con un códec nuevo");
        hs.cerrarTodo();
        comprobar(f.abiertos() == 0, "quedan códecs abiertos");
        h.succeed();
    }

    // ------------------------------------------------------------------ fallos y trabajo contado

    @GameTest(template = EMPTY_STRUCTURE)
    public void unCodecQueFallaDejaUnaLapida(GameTestHelper h) {
        Fabrica f = new Fabrica();
        Hablantes hs = new Hablantes(f, f.reloj);
        UUID ana = UUID.randomUUID();
        byte[] p = voz();
        f.fallaDecodificar = true;
        f.coste = 4 * MS;
        long t = 0;
        // un segundo entero de paquetes rotos: un solo códec, cerrado, y nada más
        for (int k = 0; k < 50; k++, t += PAQ) comprobar(hs.procesar(ana, ROBOT, p, t) == null, "un paquete roto sale cambiado");
        comprobar(f.creados.get() == 1, "se crean códecs sin freno: " + f.creados.get());
        comprobar(f.abiertos() == 0, "el códec que falla se queda abierto");
        comprobar(hs.recordados() == 1 && hs.cuantos() == 0, "no queda la lápida (o queda con plaza)");
        long[] c = hs.cuentas();
        comprobar(c[6] == 1 && c[3] >= 4 * MS, "el trabajo del paquete que falla no se cuenta: " + Arrays.toString(c));
        // pasado el castigo se prueba otra vez: uno más, no uno por paquete
        for (long fin = t + Hablantes.CASTIGO_NS; t < fin + S; t += PAQ) hs.procesar(ana, ROBOT, p, t);
        comprobar(f.creados.get() == 2 && f.abiertos() == 0, "tras el castigo, códecs: " + f.creados.get() + ", abiertos " + f.abiertos());
        // ya bien, funciona
        f.fallaDecodificar = false;
        t += Hablantes.CASTIGO_NS;
        comprobar(hs.procesar(ana, ROBOT, p, t) != null, "arreglado, no vuelve");
        hs.cerrarTodo();
        comprobar(f.abiertos() == 0, "quedan códecs abiertos");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void crearElCodecCuentaYSiFallaTambienHayLapida(GameTestHelper h) {
        Fabrica f = new Fabrica();
        Hablantes hs = new Hablantes(f, f.reloj);
        UUID ana = UUID.randomUUID();
        byte[] p = voz();
        f.costeCrear = 7 * MS;
        hs.procesar(ana, ROBOT, p, 0);
        comprobar(hs.cuentas()[3] >= 7 * MS, "crear el códec no cuenta como trabajo: " + Arrays.toString(hs.cuentas()));
        hs.cerrarTodo();
        // si crear falla: una lápida, no un intento por paquete
        Fabrica g = new Fabrica();
        g.fallaCrear = true;
        g.costeCrear = 2 * MS;
        Hablantes rota = new Hablantes(g, g.reloj);
        for (long t = 0; t < 2 * S; t += PAQ) comprobar(rota.procesar(ana, ROBOT, p, t) == null, "sin códec sale cambiado");
        comprobar(g.intentos.get() == 1, "se intenta crear el códec en cada paquete: " + g.intentos.get());
        comprobar(rota.cuentas()[3] >= 2 * MS && rota.cuentas()[6] == 1, "el intento fallido no cuenta: " + Arrays.toString(rota.cuentas()));
        rota.cerrarTodo();
        h.succeed();
    }

    // ------------------------------------------------------------------ silencio, cierre y carrera

    @GameTest(template = EMPTY_STRUCTURE)
    public void trasUnSilencioLaCadenaEmpiezaDeCero(GameTestHelper h) {
        int eco = TipoVoz.ECO.clave(false);
        short[] golpe = new short[960];
        golpe[0] = 20000;
        byte[] silencio = paquete(new short[960]);
        int paquetesHastaEco = EfectosVoz.Eco.RETRASO / 960 + 2;
        // sin pausa: el eco del golpe sale unos paquetes después
        Fabrica f = new Fabrica();
        Hablantes seguido = new Hablantes(f, f.reloj);
        UUID ana = UUID.randomUUID();
        seguido.procesar(ana, eco, paquete(golpe), 0);
        boolean oye = false;
        for (int k = 1; k <= paquetesHastaEco; k++) {
            byte[] r = seguido.procesar(ana, eco, silencio, k * PAQ);
            for (short v : muestras(r)) oye |= Math.abs(v) > 1000;
        }
        comprobar(oye, "sin pausa no hay eco (la prueba no vale)");
        seguido.cerrarTodo();
        // con más de 150 ms callado entre medias: nada de la frase anterior
        Fabrica g = new Fabrica();
        Hablantes pausa = new Hablantes(g, g.reloj);
        pausa.procesar(ana, eco, paquete(golpe), 0);
        long t = Hablantes.SILENCIO_NS + PAQ;
        boolean resto = false;
        for (int k = 0; k <= paquetesHastaEco; k++, t += PAQ) {
            byte[] r = pausa.procesar(ana, eco, silencio, t);
            if (r != null) for (short v : muestras(r)) resto |= Math.abs(v) > 0;
        }
        comprobar(!resto, "tras el silencio se oye el eco de la frase anterior");
        comprobar(g.reinicios.get() == 1, "tras el silencio no se reinicia el Opus: " + g.reinicios.get());
        pausa.cerrarTodo();
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void trasCerrarNoSeCreaNadaNiConPrisas(GameTestHelper h) throws InterruptedException {
        Fabrica f = new Fabrica();
        Hablantes hs = new Hablantes(f);
        byte[] p = voz();
        hs.procesar(UUID.randomUUID(), ROBOT, p, 0);
        hs.cerrarTodo();
        comprobar(hs.procesar(UUID.randomUUID(), ROBOT, p, PAQ) == null && f.creados.get() == 1, "tras cerrar se crea otro códec");
        // la carrera: varios hilos hablando mientras se cierra
        Fabrica g = new Fabrica();
        Hablantes carrera = new Hablantes(g);
        carrera.maxHablantes = 100;
        CountDownLatch salida = new CountDownLatch(1);
        AtomicBoolean roto = new AtomicBoolean();
        List<Thread> hilos = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            Thread hilo = new Thread(() -> {
                try {
                    salida.await();
                    long t = 0;
                    for (int k = 0; k < 400; k++, t += PAQ) carrera.procesar(UUID.randomUUID(), ROBOT, p, t);
                } catch (Throwable e) {
                    roto.set(true);
                }
            }, "nova3-prueba-voz-" + i);
            hilos.add(hilo);
            hilo.start();
        }
        salida.countDown();
        Thread.sleep(2);
        carrera.cerrarTodo();
        for (Thread hilo : hilos) hilo.join(10_000);
        comprobar(!roto.get(), "un hilo ha reventado");
        comprobar(g.abiertos() == 0 && carrera.cuantos() == 0, "tras cerrar con prisas quedan códecs abiertos: " + g.abiertos());
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void bajarElTopeCierraLosQueSobran(GameTestHelper h) {
        Fabrica f = new Fabrica();
        Hablantes hs = new Hablantes(f, f.reloj);
        byte[] p = voz();
        for (int i = 0; i < 5; i++) hs.procesar(UUID.randomUUID(), ROBOT, p, i);
        comprobar(hs.cuantos() == 5, "no caben cinco: " + hs.cuantos());
        hs.maxHablantes = 2;
        hs.procesar(UUID.randomUUID(), ROBOT, p, S + 10);
        comprobar(f.abiertos() <= 2 && hs.cuantos() <= 2, "bajado el tope siguen abiertos " + f.abiertos());
        hs.cerrarTodo();
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void unPaqueteCanceladoNoSeToca(GameTestHelper h) {
        UUID ana = UUID.randomUUID();
        byte[] p = voz();
        AtomicInteger leidos = new AtomicInteger(), puestos = new AtomicInteger();
        Supplier<byte[]> leer = () -> {
            leidos.incrementAndGet();
            return p;
        };
        Consumer<byte[]> poner = b -> puestos.incrementAndGet();
        Fabrica f = new Fabrica();
        try {
            VocesPociones.conectar(f);
            VocesPociones.fijarPublicadas(Map.of(ana, ROBOT));
            comprobar(!VocesPociones.alMicro(ana, true, leer, poner) && leidos.get() == 0 && puestos.get() == 0 && f.creados.get() == 0,
                    "un paquete cancelado (silenciado por otro plugin) se toca");
            comprobar(VocesPociones.alMicro(ana, false, leer, poner) && puestos.get() == 1, "sin cancelar, no se cambia");
        } finally {
            VocesPociones.desconectar();
            VocesPociones.fijarPublicadas(Map.of());
        }
        comprobar(f.abiertos() == 0, "al desconectar quedan códecs abiertos");
        comprobar(!VocesPociones.alMicro(ana, false, leer, poner), "sin chat de voz se toca");
        h.succeed();
    }

    // ------------------------------------------------------------------ el Opus de verdad

    @GameTest(template = EMPTY_STRUCTURE)
    public void opusDeVerdadIdaYVuelta(GameTestHelper h) {
        if (!FabricLoader.getInstance().isModLoaded("voicechat")) {
            Nova3.LOG.warn("Pociones de voz: Simple Voice Chat no está en las pruebas; sin la prueba con Opus de verdad");
            h.succeed();
            return;
        }
        Supplier<Hablantes.Codec> opus = VocesPociones.fabricaOpus;
        comprobar(opus != null, "con el chat de voz cargado, su plugin no da el Opus");
        // contar lo que se abre y se cierra
        AtomicInteger abiertos = new AtomicInteger();
        Supplier<Hablantes.Codec> contado = () -> {
            Hablantes.Codec c = opus.get();
            abiertos.incrementAndGet();
            return new Hablantes.Codec() {
                public short[] decodificar(byte[] b) {
                    return c.decodificar(b);
                }

                public byte[] codificar(short[] pcm) {
                    return c.codificar(pcm);
                }

                public void reiniciar() {
                    c.reiniciar();
                }

                public void cerrar() {
                    abiertos.decrementAndGet();
                    c.cerrar();
                }
            };
        };
        Hablantes.Codec cliente = opus.get(), oyente = opus.get();
        try {
            // como el cliente: 20 ms de voz codificados de verdad
            short[] pcm = new short[960];
            byte[][] paquetes = new byte[25][];
            for (int k = 0; k < paquetes.length; k++) {
                for (int i = 0; i < 960; i++) pcm[i] = (short) (9000 * Math.sin(2 * Math.PI * 220 * (k * 960 + i) / 48000.0D));
                paquetes[k] = cliente.codificar(pcm);
                comprobar(paquetes[k] != null && paquetes[k].length > 0 && paquetes[k].length < 1920, "el Opus no comprime: " + (paquetes[k] == null ? -1 : paquetes[k].length));
            }
            Hablantes hs = new Hablantes(contado);
            UUID ana = UUID.randomUUID();
            int cambiados = 0;
            for (int k = 0; k < paquetes.length; k++) {
                byte[] r = hs.procesar(ana, TipoVoz.HELIO.clave(false), paquetes[k], k * PAQ);
                if (r == null) continue;
                cambiados++;
                short[] oido = oyente.decodificar(r);
                comprobar(oido != null && oido.length == 960, "lo cambiado no se decodifica en 20 ms: " + (oido == null ? -1 : oido.length));
            }
            comprobar(cambiados == paquetes.length, "con Opus de verdad no se cambian todos: " + cambiados);
            // basura: ni revienta ni deja nada abierto (si el Opus la rechaza, lápida)
            byte[] basura = new byte[200];
            new Random(7).nextBytes(basura);
            UUID beto = UUID.randomUUID();
            for (int k = 0; k < 10; k++) {
                byte[] r = hs.procesar(beto, ROBOT, basura, (30 + k) * PAQ);
                if (r != null) comprobar(oyente.decodificar(r) != null, "de la basura sale algo que no se decodifica");
            }
            comprobar(abiertos.get() <= 2, "la basura abre códecs sin freno: " + abiertos.get());
            Nova3.LOG.info("Pociones de voz: Opus de verdad, cuentas {}", Arrays.toString(hs.cuentas()));
            hs.cerrarTodo();
            comprobar(abiertos.get() == 0, "tras cerrar quedan códecs Opus abiertos: " + abiertos.get());
        } finally {
            cliente.cerrar();
            oyente.cerrar();
        }
        h.succeed();
    }

    // ------------------------------------------------------------------ chat

    private static ServerPlayer jugador(GameTestHelper h, String nombre) {
        ServerPlayer j = FakePlayer.get(h.getLevel(), new GameProfile(UUID.nameUUIDFromBytes(("vozrev_" + nombre).getBytes()), nombre));
        j.removeAllEffects();
        TicPociones.tic(j);
        Vec3 c = h.absoluteVec(new Vec3(1.5D, 2.0D, 1.5D));
        j.setPos(c.x, c.y, c.z);
        return j;
    }

    private static void dar(ServerPlayer j, PocionNova p, int nivel) {
        comprobar(j.addEffect(new MobEffectInstance(p.efecto, 2000, nivel)), "no se le puede poner " + p);
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void elChatConservaEstilosYSoloCambiaLosLiterales(GameTestHelper h) {
        ServerPlayer ana = jugador(h, "estilo_ana");
        dar(ana, Pociones.ROBOT, 0);
        ClickEvent clic = new ClickEvent(ClickEvent.Action.OPEN_URL, "https://example.com");
        MutableComponent m = Component.literal("hola ").withStyle(ChatFormatting.RED);
        m.append(Component.literal("amigo").withStyle(Style.EMPTY.withClickEvent(clic)));
        m.append(Component.translatable("block.minecraft.stone"));
        Component sale = VocesPociones.decorar(ana, m);
        comprobar(sale != m, "no se cambia");
        comprobar(sale.getStyle().getColor() != null && sale.getStyle().getColor().equals(m.getStyle().getColor()), "se pierde el color");
        comprobar(sale.getSiblings().size() == 2, "cambia la forma del componente: " + sale.getSiblings().size());
        Component amigo = sale.getSiblings().get(0), piedra = sale.getSiblings().get(1);
        comprobar(clic.equals(amigo.getStyle().getClickEvent()), "se pierde el clic");
        comprobar(amigo.getString().startsWith("AMIGO"), "el trozo con clic no cambia: " + amigo.getString());
        comprobar(piedra.getContents() instanceof TranslatableContents, "se aplana un texto traducible");
        comprobar(sale.getString().contains("*BIP*"), "no se le añade el final: " + sale.getString());
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void soloElChatPublicoYMe(GameTestHelper h) {
        ServerPlayer ana = jugador(h, "msg_ana");
        dar(ana, Pociones.ROBOT, 0);
        Component hola = Component.literal("hola que tal");
        comprobar(!VocesPociones.decorar(ana, hola).getString().equals("hola que tal"), "el chat público no cambia");
        for (String argumento : List.of("message", "")) {
            String antes = VocesPociones.entrarComando(argumento);
            try {
                comprobar(VocesPociones.decorar(ana, hola) == hola, "se cambia un comando que no es /me (argumento «" + argumento + "»)");
            } finally {
                VocesPociones.salirComando(antes);
            }
        }
        String antes = VocesPociones.entrarComando(VocesPociones.ARGUMENTO_ME);
        try {
            comprobar(VocesPociones.decorar(ana, hola).getString().contains("*BIP*"), "/me no cambia");
            // anidado (un comando dentro de otro): al salir se deja lo de antes
            String dentro = VocesPociones.entrarComando("message");
            VocesPociones.salirComando(dentro);
            comprobar(VocesPociones.decorar(ana, hola).getString().contains("*BIP*"), "al salir de un comando dentro de /me se pierde");
        } finally {
            VocesPociones.salirComando(antes);
        }
        comprobar(!VocesPociones.decorar(ana, hola).getString().equals("hola que tal"), "tras un comando, el chat público deja de cambiar");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void alRecortarNoSePartenLosEmojis(GameTestHelper h) {
        String risa = "😀";
        String largo = "a".repeat(ChatVoz.MAX_LARGO - 1) + risa.repeat(10);
        int ventilador = TipoVoz.VENTILADOR.clave(false);
        String sale = ChatVoz.transformar(largo, ventilador, new Random(1));
        comprobar(sale.length() <= ChatVoz.MAX_LARGO, "se pasa de largo");
        comprobar(!Character.isHighSurrogate(sale.charAt(sale.length() - 1)), "se parte un emoji al recortar");
        // en trozos, también
        List<String> trozos = ChatVoz.transformar(List.of("a".repeat(300), "b".repeat(211) + risa + "cc"), ventilador, new Random(1));
        int total = 0;
        for (String t : trozos) total += t.length();
        String ultimo = trozos.get(1);
        comprobar(total <= ChatVoz.MAX_LARGO, "en trozos se pasa de largo: " + total);
        comprobar(ultimo.isEmpty() || !Character.isHighSurrogate(ultimo.charAt(ultimo.length() - 1)), "en trozos se parte un emoji");
        // los trozos son los mismos que el texto entero
        String entero = ChatVoz.transformar("hola amigo mío", TipoVoz.ECO.poner(TipoVoz.HELIO.clave(true), false), new Random(3));
        List<String> partido = ChatVoz.transformar(List.of("hola ", "amigo mío"), TipoVoz.ECO.poner(TipoVoz.HELIO.clave(true), false), new Random(3));
        comprobar(String.join("", partido).equals(entero), "en trozos sale otra cosa: " + partido + " / " + entero);
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void elOriginalQuedaEnElRegistro(GameTestHelper h) {
        MinecraftServer s = h.getLevel().getServer();
        ServerPlayer ana = jugador(h, "registro_ana"), beto = jugador(h, "registro_beto");
        dar(ana, Pociones.ROBOT, 0);
        List<String> lineas = new ArrayList<>();
        Consumer<String> antes = VocesPociones.registro;
        VocesPociones.registro = lineas::add;
        try {
            byte[] firma = new byte[256];
            MessageSignature sello = new MessageSignature(firma);
            PlayerChatMessage original = new PlayerChatMessage(SignedMessageLink.unsigned(ana.getUUID()), sello,
                    SignedMessageBody.unsigned("hola que tal"), null, FilterMask.PASS_THROUGH);
            Component decorado = s.getChatDecorator().decorate(ana, original.decoratedContent()).join();
            s.getPlayerList().broadcastChatMessage(original.withUnsignedContent(decorado), ana, ChatType.bind(ChatType.CHAT, ana));
            comprobar(lineas.equals(List.of("[Voz] registro_ana: hola que tal")), "no queda el original en el registro: " + lineas);
            // /me también
            String a = VocesPociones.entrarComando(VocesPociones.ARGUMENTO_ME);
            Component me;
            try {
                me = s.getChatDecorator().decorate(ana, original.decoratedContent()).join();
            } finally {
                VocesPociones.salirComando(a);
            }
            s.getPlayerList().broadcastChatMessage(original.withUnsignedContent(me), ana.createCommandSourceStack(),
                    ChatType.bind(ChatType.EMOTE_COMMAND, ana));
            comprobar(lineas.size() == 2 && lineas.get(1).equals("[Voz] registro_ana: hola que tal"), "con /me no queda el original: " + lineas);
            // sin voz, nada
            PlayerChatMessage deBeto = new PlayerChatMessage(SignedMessageLink.unsigned(beto.getUUID()), sello,
                    SignedMessageBody.unsigned("hola"), null, FilterMask.PASS_THROUGH);
            Component igual = s.getChatDecorator().decorate(beto, deBeto.decoratedContent()).join();
            s.getPlayerList().broadcastChatMessage(deBeto.withUnsignedContent(igual), beto, ChatType.bind(ChatType.CHAT, beto));
            comprobar(lineas.size() == 2, "se apunta un mensaje sin cambiar: " + lineas);
        } finally {
            VocesPociones.registro = antes;
        }
        h.succeed();
    }

    // ------------------------------------------------------------------ hipo

    @GameTest(template = EMPTY_STRUCTURE)
    public void elHipoVaPorPaqueteYNoEnEspectadorNiDurmiendo(GameTestHelper h) {
        ServerPlayer ana = jugador(h, "hipo2_ana");
        dar(ana, Pociones.BORRACHERA, 1);
        List<UUID> saltos = new ArrayList<>();
        Consumer<ServerPlayer> antes = PocionesRed.salidaHipo;
        PocionesRed.salidaHipo = j -> saltos.add(j.getUUID());
        try {
            ana.setOnGround(true);
            Vec3 v0 = ana.getDeltaMovement();
            int hipos = VocesPociones.hipos;
            for (int k = 0; k < 400; k++) {
                ana.setOnGround(true);
                ana.hurtMarked = false;
                TicPociones.tic(ana);
                comprobar(!ana.hurtMarked, "el hipo pisa la velocidad del cliente (hurtMarked)");
            }
            comprobar(VocesPociones.hipos > hipos && saltos.size() == VocesPociones.hipos - hipos && saltos.stream().allMatch(ana.getUUID()::equals),
                    "el saltito no va por paquete a su cliente: " + saltos.size() + " de " + (VocesPociones.hipos - hipos));
            comprobar(ana.getDeltaMovement().y <= v0.y + 1e-6D, "el servidor le mueve");
            // en espectador, nada
            saltos.clear();
            hipos = VocesPociones.hipos;
            ana.setGameMode(GameType.SPECTATOR);
            for (int k = 0; k < 400; k++) TicPociones.tic(ana);
            comprobar(VocesPociones.hipos == hipos && saltos.isEmpty(), "hipo en espectador");
            ana.setGameMode(GameType.SURVIVAL);
            // durmiendo, nada
            BlockPos cama = h.absolutePos(new BlockPos(1, 2, 1));
            ana.startSleeping(cama);
            comprobar(ana.isSleeping(), "no se duerme (la prueba no vale)");
            for (int k = 0; k < 400; k++) TicPociones.tic(ana);
            comprobar(VocesPociones.hipos == hipos && saltos.isEmpty(), "hipo durmiendo");
            ana.stopSleeping();
            // un mob: saltito, sin paquete
            Pig cerdo = h.spawn(EntityType.PIG, new Vec3(3.5D, 2.0D, 3.5D));
            cerdo.addEffect(new MobEffectInstance(Pociones.BORRACHERA.efecto, 2000, 1));
            boolean salta = false;
            for (int k = 0; k < 400 && !salta; k++) {
                cerdo.setOnGround(true);
                cerdo.setDeltaMovement(Vec3.ZERO);
                TicPociones.tic(cerdo);
                salta = cerdo.getDeltaMovement().y >= VocesPociones.HIPO_SALTO - 1e-6D;
            }
            comprobar(salta && saltos.isEmpty(), "el cerdo borracho no da su saltito (o manda paquetes)");
        } finally {
            PocionesRed.salidaHipo = antes;
            ana.setGameMode(GameType.SURVIVAL);
            if (ana.isSleeping()) ana.stopSleeping();
        }
        h.succeed();
    }
}
