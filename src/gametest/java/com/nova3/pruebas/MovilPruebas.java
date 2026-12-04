package com.nova3.pruebas;

import com.nova3.config.Config;
import com.nova3.movil.AppMovil;
import com.nova3.movil.Apps;
import com.nova3.movil.datos.DatosMovil;
import com.nova3.movil.red.MovilRed;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/** La base del móvil: configuración, red y datos guardados. */
public class MovilPruebas implements FabricGameTest {

    /** Dos apps solo para las pruebas: una normal y otra que se apaga en la configuración. */
    private static final AppMovil APP = Apps.registrar(new AppMovil("prueba", 900));
    private static final AppMovil APAGADA = Apps.registrar(new AppMovil("prueba_apagada", 901));

    private static void comprobar(boolean condicion, String mensaje) {
        if (!condicion) throw new GameTestAssertException(mensaje);
    }

    private static FriendlyByteBuf buf() {
        return new FriendlyByteBuf(Unpooled.buffer());
    }

    // ---- configuración ----

    private static Config configDePrueba() {
        Config c = new Config();
        c.definirBool("cosa.activa", true, "Activa la cosa.");
        c.definirEntero("cosa.alcance", 12, 2, 32, "Hasta dónde llega la cosa, en bloques.");
        return c;
    }

    private static Path archivoTemporal() throws IOException {
        return Files.createTempDirectory("nova3-prueba").resolve("config.toml");
    }

    /** Sin archivo se crea uno con los valores por defecto y sus comentarios, y se vuelve a leer igual. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void configEscribeYLee(GameTestHelper h) throws IOException {
        Path f = archivoTemporal();
        Config c = configDePrueba();
        c.cargar(f);
        comprobar(c.bool("cosa.activa") && c.entero("cosa.alcance") == 12, "los valores por defecto no salen");
        List<String> lineas = Files.readAllLines(f);
        comprobar(lineas.contains("cosa.activa = true") && lineas.contains("cosa.alcance = 12"), "no escribe las claves: " + lineas);
        comprobar(lineas.contains("# Activa la cosa."), "no escribe los comentarios: " + lineas);

        Files.write(f, List.of("cosa.activa = false", "cosa.alcance = 20"));
        Config d = configDePrueba();
        d.cargar(f);
        comprobar(!d.bool("cosa.activa") && d.entero("cosa.alcance") == 20, "no lee lo que hay en el archivo");
        h.succeed();
    }

    /** Un valor fuera de rango o una línea ilegible no rompen nada: valor por defecto y archivo reparado. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void configReparaLoRoto(GameTestHelper h) throws IOException {
        Path f = archivoTemporal();
        Files.write(f, List.of("cosa.activa = quizas", "cosa.alcance = 9999", "esto no es una linea valida", "=", ""));
        Config c = configDePrueba();
        c.cargar(f);
        comprobar(c.bool("cosa.activa"), "un sí/no ilegible tiene que quedar por defecto");
        comprobar(c.entero("cosa.alcance") == 12, "un número fuera de rango tiene que quedar por defecto, sale " + c.entero("cosa.alcance"));
        List<String> lineas = Files.readAllLines(f);
        comprobar(lineas.contains("cosa.activa = true") && lineas.contains("cosa.alcance = 12"), "no repara el archivo: " + lineas);
        h.succeed();
    }

    /** Si falta una clave se añade, pero lo que el dueño ya había puesto se queda como estaba. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void configNoPisaLoDelDueno(GameTestHelper h) throws IOException {
        Path f = archivoTemporal();
        Files.write(f, List.of("cosa.alcance = 7", "otra.cosa = hola"));
        Config c = configDePrueba();
        c.cargar(f);
        comprobar(c.entero("cosa.alcance") == 7, "pisa el valor del dueño");
        List<String> lineas = Files.readAllLines(f);
        comprobar(lineas.contains("cosa.alcance = 7") && lineas.contains("cosa.activa = true"), "no añade lo que falta: " + lineas);
        comprobar(lineas.contains("otra.cosa = hola"), "borra una clave que no conoce: " + lineas);
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void configFijarValida(GameTestHelper h) {
        Config c = configDePrueba();
        comprobar(c.fijar("cosa.alcance", "5") && c.entero("cosa.alcance") == 5, "no deja fijar un valor bueno");
        comprobar(!c.fijar("cosa.alcance", "1") && c.entero("cosa.alcance") == 5, "deja fijar un valor fuera de rango");
        comprobar(!c.fijar("no.existe", "1"), "deja fijar una clave que no existe");
        h.succeed();
    }

    // ---- red ----

    /** Deja la red lista para una prueba y la devuelve a como estaba al acabar. */
    private static void conRed(boolean llevaMovil, Runnable prueba) {
        Predicate<ServerPlayer> antes = MovilRed.llevaMovil;
        MovilRed.llevaMovil = j -> llevaMovil;
        Config.SERVIDOR.fijar("movil.prueba_apagada.activa", "false");
        try {
            prueba.run();
        } finally {
            MovilRed.llevaMovil = antes;
        }
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void redEntregaLoBueno(GameTestHelper h) {
        ServerPlayer j = FakePlayer.get(h.getLevel());
        int[] recibido = {0};
        MovilRed.alRecibir("prueba", "sumar", (quien, datos) -> recibido[0] += datos.readVarInt());
        conRed(true, () -> {
            FriendlyByteBuf b = buf();
            b.writeVarInt(41);
            comprobar(MovilRed.despachar(j, "prueba", "sumar", b), "no entrega una acción buena");
            comprobar(recibido[0] == 41, "al manejador le llega " + recibido[0]);
        });
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void redRechazaLoQueNoToca(GameTestHelper h) {
        ServerPlayer j = FakePlayer.get(h.getLevel());
        boolean[] llamado = {false};
        MovilRed.alRecibir("prueba", "tocar", (quien, datos) -> llamado[0] = true);
        MovilRed.alRecibir("prueba_apagada", "tocar", (quien, datos) -> llamado[0] = true);
        conRed(true, () -> {
            comprobar(!MovilRed.despachar(j, "no_existe", "tocar", buf()), "acepta una app que no existe");
            comprobar(!MovilRed.despachar(j, "prueba", "no_existe", buf()), "acepta una acción que no existe");
            comprobar(!MovilRed.despachar(j, "prueba_apagada", "tocar", buf()), "acepta una app apagada en la configuración");
            FriendlyByteBuf enorme = buf();
            enorme.writeBytes(new byte[MovilRed.MAX_BYTES + 1]);
            comprobar(!MovilRed.despachar(j, "prueba", "tocar", enorme), "acepta un paquete enorme");
        });
        conRed(false, () -> comprobar(!MovilRed.despachar(j, "prueba", "tocar", buf()), "acepta a un jugador sin móvil"));
        comprobar(!llamado[0], "ha llegado a llamar a un manejador");
        h.succeed();
    }

    /** Un manejador que falla (datos cortos, lo que sea) no tumba nada: se ignora y se apunta en el registro. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void redAguantaUnManejadorQueFalla(GameTestHelper h) {
        ServerPlayer j = FakePlayer.get(h.getLevel());
        MovilRed.alRecibir("prueba", "leer_de_mas", (quien, datos) -> datos.readLong());
        conRed(true, () -> comprobar(!MovilRed.despachar(j, "prueba", "leer_de_mas", buf()), "da por buena una acción que ha fallado"));
        h.succeed();
    }

    // ---- datos ----

    @GameTest(template = EMPTY_STRUCTURE)
    public void datosVanYVuelven(GameTestHelper h) {
        UUID ana = UUID.randomUUID(), luis = UUID.randomUUID();
        DatosMovil d = new DatosMovil();
        d.app(ana, "reloj").putInt("alarma", 420);
        d.app(luis, "ajustes").putInt("fondo", 3);
        CompoundTag guardado = d.save(new CompoundTag());

        DatosMovil e = DatosMovil.cargar(guardado);
        comprobar(e.app(ana, "reloj").getInt("alarma") == 420, "se pierde la alarma de Ana");
        comprobar(e.app(luis, "ajustes").getInt("fondo") == 3, "se pierde el fondo de Luis");
        comprobar(e.app(ana, "ajustes").isEmpty(), "Ana tiene datos que no son suyos");
        comprobar(guardado.getInt("version") == DatosMovil.VERSION, "no apunta la versión");
        h.succeed();
    }

    /** Datos de una versión más nueva del mod (o con cosas que no conocemos): lo desconocido se conserva al guardar. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void datosDeVersionFuturaNoSePierden(GameTestHelper h) {
        UUID ana = UUID.randomUUID();
        DatosMovil d = new DatosMovil();
        d.app(ana, "reloj").putInt("alarma", 60);
        CompoundTag futuro = d.save(new CompoundTag());
        futuro.putInt("version", DatosMovil.VERSION + 5);
        futuro.putString("cosa_nueva", "no me borres");
        futuro.getCompound("jugadores").put("esto-no-es-un-uuid", new CompoundTag());

        DatosMovil e = DatosMovil.cargar(futuro);
        comprobar(e.app(ana, "reloj").getInt("alarma") == 60, "no lee lo que sí entiende");
        CompoundTag otraVez = e.save(new CompoundTag());
        comprobar(otraVez.getInt("version") == DatosMovil.VERSION + 5, "rebaja la versión de unos datos más nuevos");
        comprobar(otraVez.getString("cosa_nueva").equals("no me borres"), "pierde lo que no conoce");
        comprobar(otraVez.getCompound("jugadores").contains("esto-no-es-un-uuid"), "pierde una entrada que no entiende");
        comprobar(otraVez.getCompound("jugadores").getCompound(ana.toString()).getCompound("reloj").getInt("alarma") == 60,
                "pierde los datos de Ana al volver a guardar");
        h.succeed();
    }
}
