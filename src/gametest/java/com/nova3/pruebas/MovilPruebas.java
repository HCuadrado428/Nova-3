package com.nova3.pruebas;

import com.nova3.config.Config;
import com.nova3.movil.AppMovil;
import com.nova3.movil.Apps;
import com.nova3.movil.Movil;
import com.nova3.movil.MovilItem;
import com.nova3.movil.datos.ArchivoSeguro;
import com.nova3.movil.datos.DatosMovil;
import com.nova3.movil.red.MovilRed;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;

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

    // ---- el objeto ----

    /** Una mesa de crafteo de mentira con esas cosas dentro. */
    private static CraftingContainer mesa(ItemStack... cosas) {
        AbstractContainerMenu menu = new AbstractContainerMenu(null, -1) {
            @Override
            public ItemStack quickMoveStack(Player jugador, int ranura) {
                return ItemStack.EMPTY;
            }

            @Override
            public boolean stillValid(Player jugador) {
                return true;
            }
        };
        CraftingContainer mesa = new TransientCraftingContainer(menu, 3, 3);
        for (int i = 0; i < cosas.length; i++) mesa.setItem(i, cosas[i]);
        return mesa;
    }

    private static ItemStack fabricar(GameTestHelper h, ItemStack... cosas) {
        CraftingContainer mesa = mesa(cosas);
        return h.getLevel().getRecipeManager().getRecipeFor(RecipeType.CRAFTING, mesa, h.getLevel())
                .map(r -> r.assemble(mesa, h.getLevel().registryAccess())).orElse(ItemStack.EMPTY);
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void movilSeFabrica(GameTestHelper h) {
        ItemStack c = new ItemStack(Items.COPPER_INGOT);
        ItemStack r = fabricar(h, c.copy(), new ItemStack(Items.GLASS_PANE), c.copy(),
                c.copy(), new ItemStack(Items.REDSTONE), c.copy(),
                c.copy(), new ItemStack(Items.AMETHYST_SHARD), c.copy());
        comprobar(r.is(Movil.MOVIL), "la receta del móvil da " + r);
        comprobar(MovilItem.color(r) == MovilItem.COLOR_BASE, "el móvil recién hecho no es de color grafito");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void tinteCambiaElColor(GameTestHelper h) {
        ItemStack r = fabricar(h, new ItemStack(Movil.MOVIL), new ItemStack(Items.RED_DYE));
        comprobar(r.is(Movil.MOVIL), "móvil + tinte da " + r);
        comprobar(MovilItem.color(r) == 0xC8363A, "móvil + tinte rojo sale de color " + Integer.toHexString(MovilItem.color(r)));

        ItemStack otra = fabricar(h, r.copy(), new ItemStack(Items.BLUE_DYE));
        comprobar(MovilItem.color(otra) == 0x3B5BC4, "un móvil ya teñido no se puede volver a teñir");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void tinteNoAdmiteCosasRaras(GameTestHelper h) {
        ItemStack movil = new ItemStack(Movil.MOVIL);
        comprobar(fabricar(h, movil.copy(), new ItemStack(Items.RED_DYE), new ItemStack(Items.BLUE_DYE)).isEmpty(), "admite dos tintes");
        comprobar(fabricar(h, movil.copy(), movil.copy(), new ItemStack(Items.RED_DYE)).isEmpty(), "admite dos móviles");
        comprobar(fabricar(h, movil.copy()).isEmpty(), "un móvil solo da algo");
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void tieneMovilMiraInventarioYManos(GameTestHelper h) {
        ItemStack movil = new ItemStack(Movil.MOVIL);
        Player vacio = h.makeMockPlayer();
        comprobar(!Movil.tieneMovil(vacio), "sin nada dice que lleva móvil");
        Player enInventario = h.makeMockPlayer();
        enInventario.getInventory().setItem(17, movil.copy());
        comprobar(Movil.tieneMovil(enInventario), "no lo ve en el inventario");
        Player enOtraMano = h.makeMockPlayer();
        enOtraMano.setItemInHand(InteractionHand.OFF_HAND, movil.copy());
        comprobar(Movil.tieneMovil(enOtraMano), "no lo ve en la mano secundaria");
        h.succeed();
    }

    // ---- archivos de datos ----

    /** Un archivo de datos que no se puede leer no se pierde: se guarda una copia antes de que el juego lo pise. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void archivoRotoSeGuardaAparte(GameTestHelper h) throws IOException {
        Path carpeta = Files.createTempDirectory("nova3-datos");
        Path bueno = carpeta.resolve("bueno.dat"), roto = carpeta.resolve("roto.dat"), falta = carpeta.resolve("no_esta.dat");
        CompoundTag tag = new CompoundTag();
        tag.putInt("x", 1);
        NbtIo.writeCompressed(tag, bueno.toFile());
        Files.write(roto, new byte[]{1, 2, 3, 4, 5});

        comprobar(ArchivoSeguro.respaldarSiEstaRoto(bueno) == null, "hace copia de un archivo que está bien");
        comprobar(ArchivoSeguro.respaldarSiEstaRoto(falta) == null, "hace copia de un archivo que no existe");
        Path copia = ArchivoSeguro.respaldarSiEstaRoto(roto);
        comprobar(copia != null && Files.exists(copia), "no hace copia del archivo roto");
        comprobar(Files.size(copia) == 5 && copia.getFileName().toString().startsWith("roto.dat.roto-"), "la copia no es la que toca: " + copia);
        h.succeed();
    }

    /** Una app puede decidir qué manda a un jugador al entrar, en vez de todos sus datos guardados. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void alEntrarCadaAppMandaLoSuyo(GameTestHelper h) {
        ServerPlayer j = FakePlayer.get(h.getLevel());
        List<String> enviado = new java.util.ArrayList<>();
        java.util.function.BiConsumer<ServerPlayer, FriendlyByteBuf> antes = MovilRed.salida;
        MovilRed.salida = (quien, b) -> enviado.add(b.readUtf() + "/" + b.readUtf());
        Movil.alEntrar("prueba", quien -> MovilRed.enviar(quien, "prueba", "resumen", b -> b.writeVarInt(7)));
        try {
            Movil.sincronizar(j);
        } finally {
            MovilRed.salida = antes;
            Movil.alEntrar("prueba", null);
        }
        comprobar(enviado.contains("prueba/resumen"), "no usa lo que la app dice que hay que mandar: " + enviado);
        comprobar(enviado.contains("base/datos"), "las apps sin nada especial ya no mandan sus datos: " + enviado);
        h.succeed();
    }


    private static Config configConTexto() {
        Config c = configDePrueba();
        c.definirTexto("cosa.lista", "minecraft:cookie*10, minecraft:cake", "La lista de la cosa.");
        c.definirTexto("cosa.frase", "dice \"hola\" con \\ barra", "Una frase con comillas dentro.");
        return c;
    }

    /** Las opciones de texto se escriben entre comillas, para que el archivo sea TOML válido, y se leen con o sin ellas. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void configTextoEntreComillas(GameTestHelper h) throws IOException {
        Path f = archivoTemporal();
        Config c = configConTexto();
        c.cargar(f);
        List<String> lineas = Files.readAllLines(f);
        comprobar(lineas.contains("cosa.lista = \"minecraft:cookie*10, minecraft:cake\""), "el texto no se escribe entre comillas: " + lineas);
        comprobar(lineas.contains("cosa.frase = \"dice \\\"hola\\\" con \\\\ barra\""), "las comillas y barras de dentro no se escapan: " + lineas);
        comprobar(lineas.contains("cosa.activa = true") && lineas.contains("cosa.alcance = 12"), "los números y los sí/no cambian de forma: " + lineas);
        comprobar(c.texto("cosa.lista").equals("minecraft:cookie*10, minecraft:cake"), "el valor se queda con las comillas: " + c.texto("cosa.lista"));

        // se vuelve a leer igual, y como está bien escrito no se toca
        Config d = configConTexto();
        d.cargar(f);
        comprobar(d.texto("cosa.lista").equals("minecraft:cookie*10, minecraft:cake") && d.texto("cosa.frase").equals("dice \"hola\" con \\ barra"),
                "no vuelve igual del archivo: " + d.texto("cosa.lista") + " / " + d.texto("cosa.frase"));
        comprobar(Files.readAllLines(f).equals(lineas), "reescribe un archivo que estaba bien");

        // un archivo de antes, sin comillas: vale igual, y se deja ya con comillas
        Files.write(f, List.of("cosa.activa = false", "cosa.alcance = 20", "cosa.lista = minecraft:apple*2, minecraft:bread", "cosa.frase = \"corta\""));
        Config e = configConTexto();
        e.cargar(f);
        comprobar(e.texto("cosa.lista").equals("minecraft:apple*2, minecraft:bread") && e.texto("cosa.frase").equals("corta") && !e.bool("cosa.activa")
                && e.entero("cosa.alcance") == 20, "no lee un texto sin comillas: " + e.texto("cosa.lista"));
        lineas = Files.readAllLines(f);
        comprobar(lineas.contains("cosa.lista = \"minecraft:apple*2, minecraft:bread\"") && lineas.contains("cosa.alcance = 20"),
                "un texto sin comillas no se deja con comillas: " + lineas);

        // con comillas simples también
        Files.write(f, List.of("cosa.activa = true", "cosa.alcance = 12", "cosa.lista = 'minecraft:melon_slice'", "cosa.frase = \"\""));
        Config g = configConTexto();
        g.cargar(f);
        comprobar(g.texto("cosa.lista").equals("minecraft:melon_slice") && g.texto("cosa.frase").isEmpty(), "no lee comillas simples o un texto vacío: " + g.texto("cosa.lista"));
        h.succeed();
    }
}
