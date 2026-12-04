package com.nova3.pruebas;

import com.mojang.authlib.GameProfile;
import com.nova3.admin.DatosAdmin;
import com.nova3.admin.Etiquetas;
import com.nova3.admin.Panel;
import com.nova3.admin.PanelRed;
import com.nova3.admin.Rango;
import com.nova3.admin.Rangos;
import com.nova3.admin.Seccion;
import com.nova3.admin.Secciones;
import com.nova3.admin.Vanish;
import com.nova3.config.Config;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** El panel de admins: permisos, rangos, vanish y mundo (la parte del servidor). */
public class AdminPruebas implements FabricGameTest {

    /** Dos secciones solo para las pruebas: una que un rango puede dar y otra apagada en la configuración. */
    private static final Seccion PRUEBA = Secciones.registrar(new Seccion("prueba", 900, false));
    private static final Seccion APAGADA = Secciones.registrar(new Seccion("prueba_apagada", 901, false));

    private static void comprobar(boolean condicion, String mensaje) {
        if (!condicion) throw new GameTestAssertException(mensaje);
    }

    private static FriendlyByteBuf buf() {
        return new FriendlyByteBuf(Unpooled.buffer());
    }

    private static FriendlyByteBuf buf(Consumer<FriendlyByteBuf> escribir) {
        FriendlyByteBuf b = buf();
        escribir.accept(b);
        return b;
    }

    /** Un jugador de mentira distinto para cada prueba. No es op ni tiene rango. */
    private static ServerPlayer jugador(GameTestHelper h, String nombre) {
        return FakePlayer.get(h.getLevel(), new GameProfile(UUID.nameUUIDFromBytes(("admin_" + nombre).getBytes()), nombre));
    }

    /**
     * Hace la prueba con esos jugadores como op (los jugadores de mentira nunca lo son de verdad) y lo deja todo
     * como estaba: quién es op, por dónde salen los paquetes y los rangos que se hayan creado por el camino.
     */
    private static void conOps(GameTestHelper h, Set<ServerPlayer> ops, Runnable prueba) {
        Predicate<ServerPlayer> antes = Panel.esOp;
        BiConsumer<ServerPlayer, FriendlyByteBuf> salida = PanelRed.salida;
        Vanish.Listado listado = Vanish.salidaListado;
        Consumer<ServerPlayer> tab = Etiquetas.salidaTab;
        DatosAdmin datos = DatosAdmin.de(h.getLevel().getServer());
        Set<String> habia = new HashSet<>();
        datos.rangos().forEach(r -> habia.add(r.id()));
        Panel.esOp = ops::contains;
        PanelRed.salida = (j, b) -> {};
        Vanish.salidaListado = (aQuien, de, visible) -> {};
        Etiquetas.salidaTab = j -> {};
        Config.SERVIDOR.fijar("panel.prueba_apagada.activa", "false");
        try {
            prueba.run();
        } finally {
            Panel.esOp = antes;
            PanelRed.salida = salida;
            Vanish.salidaListado = listado;
            Etiquetas.salidaTab = tab;
            for (Rango r : new ArrayList<>(datos.rangos()))
                if (!habia.contains(r.id())) datos.borrar(r.id());
        }
    }

    private static FriendlyByteBuf editar(String id, String nombre, String etiqueta, int color, String... secciones) {
        return buf(b -> {
            b.writeUtf(id);
            b.writeUtf(nombre);
            b.writeUtf(etiqueta);
            b.writeVarInt(color);
            b.writeCollection(List.of(secciones), FriendlyByteBuf::writeUtf);
        });
    }

    private static FriendlyByteBuf asignar(ServerPlayer aQuien, String rango) {
        return buf(b -> {
            b.writeUUID(aQuien.getUUID());
            b.writeUtf(rango);
        });
    }

    /** Crea un rango directamente en los datos, con esas secciones. */
    private static Rango rango(GameTestHelper h, String nombre, String etiqueta, String... secciones) {
        DatosAdmin d = DatosAdmin.de(h.getLevel().getServer());
        Rango r = d.crear(nombre);
        comprobar(r != null, "no se puede crear el rango " + nombre);
        comprobar(d.editar(r.id(), nombre, etiqueta, 12, List.of(secciones)), "no se puede editar el rango " + nombre);
        return d.rango(r.id());
    }

    // ---- permisos ----

    /** Sin ser op ni tener rango, ninguna acción del panel hace nada: ni rangos, ni vanish, ni hora, ni clima. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void sinPermisoNoSeHaceNada(GameTestHelper h) {
        ServerPlayer op = jugador(h, "jefe"), j = jugador(h, "curioso");
        ServerLevel l = h.getLevel();
        DatosAdmin d = DatosAdmin.de(l.getServer());
        conOps(h, Set.of(op), () -> {
            Rango r = rango(h, "Admin", "[A]", Panel.VANISH, Panel.MUNDO);
            int cuantos = d.rangos().size();
            long hora = l.getDayTime();
            boolean llovia = l.getLevelData().isRaining();

            comprobar(Panel.secciones(j).isEmpty(), "alguien sin permiso tiene secciones: " + Panel.secciones(j));
            comprobar(!PanelRed.despachar(j, Panel.RANGOS, "crear", buf(b -> b.writeUtf("Mío"))), "deja crear un rango");
            comprobar(!PanelRed.despachar(j, Panel.RANGOS, "editar", editar(r.id(), "Mío", "[Yo]", 4, Panel.MUNDO)), "deja editar un rango");
            comprobar(!PanelRed.despachar(j, Panel.RANGOS, "borrar", buf(b -> b.writeUtf(r.id()))), "deja borrar un rango");
            comprobar(!PanelRed.despachar(j, Panel.JUGADORES, "rango", asignar(j, r.id())), "deja darse un rango");
            comprobar(!PanelRed.despachar(j, Panel.JUGADORES, "rango", asignar(op, "")), "deja quitar un rango a otro");
            comprobar(!PanelRed.despachar(j, Panel.VANISH, "poner", buf(b -> b.writeBoolean(true))), "deja entrar en vanish");
            comprobar(!PanelRed.despachar(j, Panel.MUNDO, "hora", buf(b -> b.writeVarInt(3))), "deja cambiar la hora");
            comprobar(!PanelRed.despachar(j, Panel.MUNDO, "clima", buf(b -> b.writeVarInt(llovia ? 0 : 1))), "deja cambiar el clima");

            comprobar(d.rangos().size() == cuantos && d.rango(r.id()).nombre().equals("Admin"), "los rangos han cambiado");
            comprobar(d.rangoDe(j.getUUID()) == null, "se ha dado un rango");
            comprobar(!Vanish.esta(j) && !Vanish.esta(j.getUUID()), "ha entrado en vanish");
            comprobar(l.getDayTime() == hora && l.getLevelData().isRaining() == llovia, "ha cambiado la hora o el clima");
        });
        h.succeed();
    }

    /** Un op puede usar todas las secciones activas; una sección apagada en la configuración, nadie. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void opPuedeTodoLoActivo(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_todo");
        conOps(h, Set.of(op), () -> {
            List<String> s = Panel.secciones(op);
            for (String id : new String[]{Panel.JUGADORES, Panel.RANGOS, Panel.VANISH, Panel.MUNDO, "prueba"})
                comprobar(s.contains(id) && Panel.puede(op, id), "un op no tiene la sección " + id);
            comprobar(!s.contains("prueba_apagada") && !Panel.puede(op, "prueba_apagada"), "una sección apagada sigue saliendo");
            comprobar(!Panel.puede(op, "no_existe"), "vale una sección que no existe");
            comprobar(s.indexOf(Panel.JUGADORES) < s.indexOf(Panel.RANGOS) && s.indexOf(Panel.RANGOS) < s.indexOf(Panel.VANISH)
                    && s.indexOf(Panel.VANISH) < s.indexOf(Panel.MUNDO), "las secciones no salen en su orden: " + s);
        });
        h.succeed();
    }

    /** Un rango da exactamente las secciones que tiene marcadas, y nunca las que son solo de op. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void rangoDaSoloSusSecciones(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_da"), j = jugador(h, "ayudante");
        DatosAdmin d = DatosAdmin.de(h.getLevel().getServer());
        conOps(h, Set.of(op), () -> {
            Rango r = rango(h, "Ayudante", "[Ayu]", Panel.MUNDO);
            comprobar(PanelRed.despachar(op, Panel.JUGADORES, "rango", asignar(j, r.id())), "un op no puede dar un rango");
            comprobar(Panel.secciones(j).equals(List.of(Panel.MUNDO)), "el rango da " + Panel.secciones(j));
            comprobar(PanelRed.despachar(j, Panel.MUNDO, "hora", buf(b -> b.writeVarInt(1))), "con el rango no puede cambiar la hora");
            comprobar(!PanelRed.despachar(j, Panel.VANISH, "poner", buf(b -> b.writeBoolean(true))) && !Vanish.esta(j),
                    "puede usar una sección que su rango no da");
            comprobar(!PanelRed.despachar(j, Panel.RANGOS, "editar", editar(r.id(), "Ayudante", "[Ayu]", 12, Panel.MUNDO, Panel.VANISH)),
                    "puede ampliarse el rango");
            comprobar(!PanelRed.despachar(j, Panel.JUGADORES, "rango", asignar(op, r.id())), "puede dar rangos sin ser op");

            // las secciones de solo op no se pueden meter en un rango, ni las que no existen
            comprobar(!d.editar(r.id(), "Ayudante", "[Ayu]", 12, List.of(Panel.MUNDO, Panel.RANGOS)), "un rango admite la sección Rangos");
            comprobar(!d.editar(r.id(), "Ayudante", "[Ayu]", 12, List.of(Panel.JUGADORES)), "un rango admite la sección Jugadores");
            comprobar(!d.editar(r.id(), "Ayudante", "[Ayu]", 12, List.of("no_existe")), "un rango admite una sección que no existe");
            comprobar(d.rango(r.id()).secciones().equals(Set.of(Panel.MUNDO)), "el rango ha cambiado: " + d.rango(r.id()).secciones());

            // un rango con una sección apagada no la da
            comprobar(d.editar(r.id(), "Ayudante", "[Ayu]", 12, List.of("prueba", "prueba_apagada")), "no admite secciones buenas");
            comprobar(Panel.secciones(j).equals(List.of("prueba")), "da una sección apagada: " + Panel.secciones(j));

            comprobar(PanelRed.despachar(op, Panel.JUGADORES, "rango", asignar(j, "")), "un op no puede quitar un rango");
            comprobar(d.rangoDe(j.getUUID()) == null && Panel.secciones(j).isEmpty(), "sin rango sigue teniendo secciones");
        });
        h.succeed();
    }

    /** Una acción que falla o que no existe no tumba nada, y a quien manda demasiadas por segundo no se le atiende. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void redAguantaYTieneTope(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_red");
        boolean[] llamado = {false};
        PanelRed.alRecibir("prueba", "leer_de_mas", (j, datos) -> datos.readLong());
        PanelRed.alRecibir("prueba_apagada", "tocar", (j, datos) -> llamado[0] = true);
        conOps(h, Set.of(op), () -> {
            comprobar(!PanelRed.despachar(op, "prueba", "leer_de_mas", buf()), "da por buena una acción que ha fallado");
            comprobar(!PanelRed.despachar(op, "prueba", "no_existe", buf()), "acepta una acción que no existe");
            comprobar(!PanelRed.despachar(op, "no_existe", "tocar", buf()), "acepta una sección que no existe");
            comprobar(!PanelRed.despachar(op, "prueba_apagada", "tocar", buf()) && !llamado[0], "acepta una sección apagada");
            FriendlyByteBuf enorme = buf();
            enorme.writeBytes(new byte[PanelRed.MAX_BYTES + 1]);
            comprobar(!PanelRed.despachar(op, "prueba", "leer_de_mas", enorme), "acepta un paquete enorme");
            comprobar(!PanelRed.despachar(op, Panel.RANGOS, "crear", buf()), "acepta crear un rango sin datos");

            UUID pesado = UUID.randomUUID();
            PanelRed.nuevoSegundo();
            for (int i = 0; i < PanelRed.MAX_POR_SEGUNDO; i++)
                comprobar(PanelRed.dentroDelTope(pesado), "corta antes de llegar al tope");
            comprobar(!PanelRed.dentroDelTope(pesado), "no corta al pasar del tope");
            PanelRed.nuevoSegundo();
            comprobar(PanelRed.dentroDelTope(pesado), "el tope no vuelve a cero en el segundo siguiente");
        });
        h.succeed();
    }

    // ---- rangos ----

    @GameTest(template = EMPTY_STRUCTURE)
    public void rangosSeCreanEditanYBorran(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_rangos"), ana = jugador(h, "ana"), luis = jugador(h, "luis");
        DatosAdmin d = DatosAdmin.de(h.getLevel().getServer());
        conOps(h, Set.of(op), () -> {
            Set<String> antes = new HashSet<>();
            d.rangos().forEach(r -> antes.add(r.id()));
            comprobar(PanelRed.despachar(op, Panel.RANGOS, "crear", buf(b -> b.writeUtf("  Moderador  "))), "un op no puede crear un rango");
            Rango r = d.rangos().stream().filter(x -> !antes.contains(x.id())).findFirst().orElse(null);
            comprobar(r != null && r.nombre().equals("Moderador"), "el rango creado es " + r);
            comprobar(r.etiqueta().isEmpty() && r.secciones().isEmpty(), "un rango nuevo ya trae etiqueta o secciones");

            comprobar(PanelRed.despachar(op, Panel.RANGOS, "editar", editar(r.id(), "Mod", "[Mod]", 9, Panel.VANISH, Panel.MUNDO)), "no deja editar");
            Rango e = d.rango(r.id());
            comprobar(e.nombre().equals("Mod") && e.etiqueta().equals("[Mod]") && e.color() == 9
                    && e.secciones().equals(Set.of(Panel.VANISH, Panel.MUNDO)), "tras editar queda " + e);

            comprobar(PanelRed.despachar(op, Panel.JUGADORES, "rango", asignar(ana, r.id())), "no deja dar el rango");
            comprobar(PanelRed.despachar(op, Panel.JUGADORES, "rango", asignar(luis, r.id())), "no deja dar el rango a otro");
            comprobar(d.rangoDe(ana.getUUID()).id().equals(r.id()), "Ana no tiene el rango");
            comprobar(!PanelRed.despachar(op, Panel.JUGADORES, "rango", asignar(ana, "no_existe")), "deja dar un rango que no existe");
            comprobar(d.rangoDe(ana.getUUID()).id().equals(r.id()), "un rango que no existe le quita el que tenía");

            // borrar el rango deja a los suyos sin rango (y sin lo que les daba)
            comprobar(PanelRed.despachar(op, Panel.RANGOS, "borrar", buf(b -> b.writeUtf(r.id()))), "no deja borrar");
            comprobar(d.rango(r.id()) == null, "el rango sigue ahí");
            comprobar(d.rangoDe(ana.getUUID()) == null && d.rangoDe(luis.getUUID()) == null, "los que lo tenían siguen con rango");
            comprobar(Panel.secciones(ana).isEmpty(), "Ana conserva secciones de un rango borrado");
            comprobar(!PanelRed.despachar(op, Panel.RANGOS, "borrar", buf(b -> b.writeUtf(r.id()))), "borra dos veces el mismo");
        });
        h.succeed();
    }

    @GameTest(template = EMPTY_STRUCTURE)
    public void rangosValidanLoQueLlega(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_valida");
        DatosAdmin d = DatosAdmin.de(h.getLevel().getServer());
        conOps(h, Set.of(op), () -> {
            int cuantos = d.rangos().size();
            for (String malo : new String[]{"", "   ", "x".repeat(Rangos.MAX_NOMBRE + 1), "con\nsalto", "con§color", "tab\traro"})
                comprobar(!PanelRed.despachar(op, Panel.RANGOS, "crear", buf(b -> b.writeUtf(malo))) && d.rangos().size() == cuantos,
                        "crea un rango con el nombre «" + malo + "»");

            Rango r = rango(h, "Bueno", "[B]");
            String id = r.id();
            comprobar(!d.editar(id, "", "[B]", 12, List.of()), "admite un nombre vacío");
            comprobar(!d.editar(id, "Bueno", "x".repeat(Rangos.MAX_ETIQUETA + 1), 12, List.of()), "admite una etiqueta larguísima");
            comprobar(!d.editar(id, "Bueno", "§4[B]", 12, List.of()), "admite códigos de color en la etiqueta");
            comprobar(!d.editar(id, "Bueno", "[B]", -1, List.of()) && !d.editar(id, "Bueno", "[B]", Rangos.COLORES, List.of()),
                    "admite un color fuera de la paleta");
            comprobar(!d.editar("no_existe", "Bueno", "[B]", 12, List.of()), "edita un rango que no existe");
            comprobar(!PanelRed.despachar(op, Panel.RANGOS, "editar", editar(id, "Bueno", "[B]", 99)), "la red admite un color malo");
            comprobar(d.rango(id).equals(r), "un intento fallido ha cambiado el rango: " + d.rango(id));

            comprobar(d.editar(id, "  Bueno 2 ", "", 0, List.of()), "no admite quitar la etiqueta");
            comprobar(d.rango(id).nombre().equals("Bueno 2") && d.rango(id).etiqueta().isEmpty() && d.rango(id).color() == 0, "no recorta el nombre");

            // tope de rangos
            while (d.rangos().size() < Rangos.MAX_RANGOS) comprobar(d.crear("Relleno") != null, "no deja llegar al tope");
            comprobar(d.crear("Uno más") == null, "deja pasar del tope de rangos");
            comprobar(!PanelRed.despachar(op, Panel.RANGOS, "crear", buf(b -> b.writeUtf("Otro"))), "la red deja pasar del tope");
            comprobar(d.rangos().size() == Rangos.MAX_RANGOS, "hay " + d.rangos().size() + " rangos");
        });
        h.succeed();
    }

    // ---- datos guardados ----

    @GameTest(template = EMPTY_STRUCTURE)
    public void datosVanYVuelven(GameTestHelper h) {
        UUID ana = UUID.randomUUID(), luis = UUID.randomUUID();
        DatosAdmin d = new DatosAdmin();
        Rango a = d.crear("Admin"), c = d.crear("Constructor");
        comprobar(d.editar(a.id(), "Admin", "[Admin]", 12, List.of(Panel.VANISH, Panel.MUNDO)), "no edita");
        comprobar(d.asignar(ana, a.id()) && d.asignar(luis, c.id()), "no asigna");
        comprobar(d.vanish(ana, true), "no apunta el vanish");
        CompoundTag guardado = d.save(new CompoundTag());

        DatosAdmin e = DatosAdmin.cargar(guardado);
        comprobar(guardado.getInt("version") == DatosAdmin.VERSION, "no apunta la versión");
        comprobar(e.rangos().size() == 2 && e.rango(a.id()).equals(d.rango(a.id())) && e.rango(c.id()).equals(d.rango(c.id())),
                "los rangos no vuelven igual: " + e.rangos());
        comprobar(e.rangoDe(ana).id().equals(a.id()) && e.rangoDe(luis).id().equals(c.id()), "se pierde quién tiene cada rango");
        comprobar(e.enVanish(ana) && !e.enVanish(luis), "se pierde quién está en vanish");
        // un rango creado después no repite el id de uno que ya existía
        Rango nuevo = e.crear("Otro");
        comprobar(nuevo != null && !nuevo.id().equals(a.id()) && !nuevo.id().equals(c.id()), "repite un id: " + nuevo);
        h.succeed();
    }

    /** Datos de una versión más nueva (o con cosas que no conocemos): lo desconocido se conserva al guardar. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void datosDeVersionFuturaNoSePierden(GameTestHelper h) {
        UUID ana = UUID.randomUUID();
        DatosAdmin d = new DatosAdmin();
        Rango a = d.crear("Admin");
        d.editar(a.id(), "Admin", "[A]", 4, List.of(Panel.MUNDO));
        d.asignar(ana, a.id());
        CompoundTag futuro = d.save(new CompoundTag());
        futuro.putInt("version", DatosAdmin.VERSION + 3);
        futuro.putString("cosa_nueva", "no me borres");
        ListTag rangos = futuro.getList("rangos", CompoundTag.TAG_COMPOUND);
        rangos.getCompound(0).putString("creativo", "pestañas");
        // un rango con una sección que esta versión no tiene
        ListTag secciones = rangos.getCompound(0).getList("secciones", CompoundTag.TAG_STRING);
        secciones.add(net.minecraft.nbt.StringTag.valueOf("del_futuro"));
        futuro.getCompound("jugadores").putString("esto-no-es-un-uuid", "x");

        DatosAdmin e = DatosAdmin.cargar(futuro);
        comprobar(e.rango(a.id()) != null && e.rango(a.id()).etiqueta().equals("[A]"), "no lee lo que sí entiende");
        comprobar(e.rangoDe(ana) != null, "no lee quién tiene el rango");
        comprobar(e.editar(a.id(), "Jefe", "[J]", 4, List.of(Panel.MUNDO)), "no deja editar un rango con cosas de más");
        CompoundTag otraVez = e.save(new CompoundTag());
        comprobar(otraVez.getInt("version") == DatosAdmin.VERSION + 3, "rebaja la versión de unos datos más nuevos");
        comprobar(otraVez.getString("cosa_nueva").equals("no me borres"), "pierde lo que no conoce");
        comprobar(otraVez.getCompound("jugadores").contains("esto-no-es-un-uuid"), "pierde una entrada que no entiende");
        CompoundTag r = otraVez.getList("rangos", CompoundTag.TAG_COMPOUND).getCompound(0);
        comprobar(r.getString("nombre").equals("Jefe"), "no guarda lo editado: " + r);
        comprobar(r.getString("creativo").equals("pestañas"), "pierde un dato del rango que no conoce: " + r);
        comprobar(r.getList("secciones", CompoundTag.TAG_STRING).toString().contains("del_futuro"), "pierde una sección que no conoce: " + r);
        h.succeed();
    }

    // ---- lo que se manda a cada cliente ----

    /** Lee de lo capturado el último envío de ese tipo a ese jugador. */
    private record Envio(ServerPlayer aQuien, String tipo, FriendlyByteBuf datos) {}

    private static List<Envio> capturar(List<ServerPlayer> conectados) {
        List<Envio> l = new ArrayList<>();
        BiConsumer<ServerPlayer, FriendlyByteBuf> antes = PanelRed.salida;
        PanelRed.salida = (j, b) -> {
            comprobar(b.readUtf().equals(Panel.BASE), "un estado que no es de la base");
            l.add(new Envio(j, b.readUtf(), b));
        };
        try {
            Panel.sincronizar(conectados);
        } finally {
            PanelRed.salida = antes;
        }
        return l;
    }

    private static List<String> seccionesEnviadas(List<Envio> envios, ServerPlayer aQuien) {
        for (Envio e : envios)
            if (e.aQuien() == aQuien && e.tipo().equals("secciones")) return e.datos().readList(FriendlyByteBuf::readUtf);
        return null;
    }

    /** El servidor dice a cada uno sus secciones al entrar y cuando cambian; si no cambia nada, no repite. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void elServidorDiceLasSecciones(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_sinc"), j = jugador(h, "sinc");
        DatosAdmin d = DatosAdmin.de(h.getLevel().getServer());
        List<ServerPlayer> todos = List.of(op, j);
        Set<ServerPlayer> ops = new HashSet<>(Set.of(op));
        conOps(h, ops, () -> {
            Panel.alEntrar(op);
            Panel.alEntrar(j);
            List<Envio> primero = capturar(todos);
            comprobar(seccionesEnviadas(primero, op).contains(Panel.RANGOS), "al op no le llegan sus secciones");
            List<String> suyas = seccionesEnviadas(primero, j);
            comprobar(suyas != null && suyas.isEmpty(), "a quien no puede nada no le llega la lista vacía: " + suyas);
            comprobar(capturar(todos).isEmpty(), "repite lo que ya ha mandado");

            Rango r = rango(h, "Clima", "", Panel.MUNDO);
            d.asignar(j.getUUID(), r.id());
            comprobar(List.of(Panel.MUNDO).equals(seccionesEnviadas(capturar(todos), j)), "al recibir un rango no le llegan sus secciones");

            // deja de ser op: se entera
            ops.clear();
            comprobar(seccionesEnviadas(capturar(todos), op).isEmpty(), "al dejar de ser op no se le avisa");
            // y al volver a entrar se le manda todo otra vez
            Panel.alEntrar(j);
            comprobar(List.of(Panel.MUNDO).equals(seccionesEnviadas(capturar(todos), j)), "al volver a entrar no se le mandan sus secciones");
        });
        h.succeed();
    }

    /** Los datos de la sección de rangos (qué rangos hay y quién tiene cuál) solo le llegan a quien puede gestionarlos. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void losRangosSoloLeLleganAlOp(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_datos"), j = jugador(h, "mirona");
        DatosAdmin d = DatosAdmin.de(h.getLevel().getServer());
        conOps(h, Set.of(op), () -> {
            Rango r = rango(h, "Secreto", "[S]", Panel.MUNDO);
            d.asignar(j.getUUID(), r.id());
            Panel.alEntrar(op);
            Panel.alEntrar(j);
            boolean alOp = false;
            for (Envio e : capturar(List.of(op, j))) {
                if (!e.tipo().equals("datos")) continue;
                int rangos = e.datos().readVarInt();
                if (e.aQuien() == op) alOp = rangos > 0;
                else comprobar(rangos == 0, "a quien no es op le llegan los rangos");
            }
            comprobar(alOp, "al op no le llegan los rangos");
        });
        h.succeed();
    }

    // ---- etiquetas ----

    @GameTest(template = EMPTY_STRUCTURE)
    public void laEtiquetaSaleEnElNombre(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_etiq"), j = jugador(h, "Etiquetada");
        DatosAdmin d = DatosAdmin.de(h.getLevel().getServer());
        conOps(h, Set.of(op), () -> {
            List<ServerPlayer> avisados = new ArrayList<>();
            Etiquetas.salidaTab = avisados::add;
            Etiquetas.olvidar(j.getUUID());
            comprobar(j.getDisplayName().getString().equals("Etiquetada"), "sin rango el nombre sale como " + j.getDisplayName().getString());
            comprobar(j.getTabListDisplayName() == null, "sin rango ya tiene nombre propio en el tabulador");
            Etiquetas.refrescarTab(List.of(j));
            comprobar(avisados.isEmpty(), "refresca el tabulador sin que haya cambiado nada");

            Rango r = rango(h, "Staff", "[Staff]");
            d.asignar(j.getUUID(), r.id());
            comprobar(j.getDisplayName().getString().equals("[Staff] Etiquetada"), "en el chat sale como " + j.getDisplayName().getString());
            Component tab = j.getTabListDisplayName();
            comprobar(tab != null && tab.getString().equals("[Staff] Etiquetada"), "en el tabulador sale como " + (tab == null ? null : tab.getString()));
            Etiquetas.refrescarTab(List.of(j));
            comprobar(avisados.equals(List.of(j)), "no refresca el tabulador al cambiar la etiqueta");
            Etiquetas.refrescarTab(List.of(j));
            comprobar(avisados.size() == 1, "refresca el tabulador dos veces por el mismo cambio");

            // un rango sin etiqueta no toca el nombre
            d.editar(r.id(), "Staff", "", 12, List.of());
            comprobar(j.getDisplayName().getString().equals("Etiquetada") && j.getTabListDisplayName() == null, "un rango sin etiqueta cambia el nombre");
            Etiquetas.refrescarTab(List.of(j));
            comprobar(avisados.size() == 2, "no refresca el tabulador al quitar la etiqueta");
        });
        h.succeed();
    }

    // ---- vanish ----

    /** Lo que se le ha dicho a cada cliente sobre a quién enseñar en el tabulador. */
    private record Aviso(ServerPlayer aQuien, UUID de, boolean visible) {}

    @GameTest(template = EMPTY_STRUCTURE)
    public void vanishQuienVeAQuien(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_vanish"), fantasma = jugador(h, "fantasma"), normal = jugador(h, "normal");
        DatosAdmin d = DatosAdmin.de(h.getLevel().getServer());
        List<ServerPlayer> todos = List.of(op, fantasma, normal);
        conOps(h, Set.of(op), () -> {
            List<Aviso> avisos = new ArrayList<>();
            Vanish.salidaListado = (aQuien, de, visible) -> avisos.add(new Aviso(aQuien, de, visible));
            Rango r = rango(h, "Vigilante", "[V]", Panel.VANISH);
            d.asignar(fantasma.getUUID(), r.id());
            for (ServerPlayer j : todos) Vanish.alEntrar(j);
            Vanish.actualizar(todos);
            comprobar(avisos.isEmpty(), "sin nadie en vanish ya se oculta a alguien: " + avisos);

            comprobar(PanelRed.despachar(fantasma, Panel.VANISH, "poner", buf(b -> b.writeBoolean(true))), "con la sección no puede entrar en vanish");
            comprobar(Vanish.esta(fantasma) && Vanish.esta(fantasma.getUUID()), "no queda en vanish");
            comprobar(d.enVanish(fantasma.getUUID()), "el vanish no está en los datos guardados");
            Vanish.actualizar(todos);
            comprobar(avisos.equals(List.of(new Aviso(normal, fantasma.getUUID(), false))), "al entrar en vanish se avisa así: " + avisos);
            comprobar(Vanish.ve(op, fantasma) && Vanish.ve(fantasma, fantasma) && !Vanish.ve(normal, fantasma), "quién ve a quién no cuadra");
            comprobar(Vanish.ve(normal, op) && Vanish.ve(fantasma, normal), "se oculta a quien no está en vanish");
            comprobar(fantasma.getTabListDisplayName() != null && fantasma.getTabListDisplayName().getString().startsWith("[V] fantasma "),
                    "en el tabulador de los admins no sale marcado");
            comprobar(fantasma.getDisplayName().getString().equals("[V] fantasma"), "el vanish se nota en el chat: " + fantasma.getDisplayName().getString());
            avisos.clear();
            Vanish.actualizar(todos);
            comprobar(avisos.isEmpty(), "repite avisos sin que cambie nada: " + avisos);

            // alguien nuevo entra con uno en vanish: el juego se lo acaba de enseñar, hay que ocultárselo
            ServerPlayer nueva = jugador(h, "nueva");
            List<ServerPlayer> conNueva = List.of(op, fantasma, normal, nueva);
            Vanish.alEntrar(nueva);
            Vanish.actualizar(conNueva);
            comprobar(avisos.equals(List.of(new Aviso(nueva, fantasma.getUUID(), false))), "a quien entra se le avisa así: " + avisos);
            avisos.clear();

            // el que está en vanish sale y vuelve a entrar: sigue en vanish y se vuelve a ocultar a todos los que no deben verlo
            Vanish.alSalir(fantasma);
            comprobar(Vanish.esta(fantasma.getUUID()), "al salir se pierde el vanish");
            comprobar(Vanish.entraCallado(fantasma), "al volver en vanish se anunciaría su entrada");
            Vanish.alEntrar(fantasma);
            Vanish.actualizar(conNueva);
            comprobar(avisos.size() == 2 && avisos.contains(new Aviso(normal, fantasma.getUUID(), false))
                    && avisos.contains(new Aviso(nueva, fantasma.getUUID(), false)), "al volver a entrar se avisa así: " + avisos);
            avisos.clear();

            // alguien gana el derecho a ver a los que están en vanish, y luego lo pierde
            d.asignar(normal.getUUID(), r.id());
            Vanish.actualizar(conNueva);
            comprobar(avisos.equals(List.of(new Aviso(normal, fantasma.getUUID(), true))), "al ganar el permiso se avisa así: " + avisos);
            avisos.clear();
            d.asignar(normal.getUUID(), "");
            Vanish.actualizar(conNueva);
            comprobar(avisos.equals(List.of(new Aviso(normal, fantasma.getUUID(), false))), "al perder el permiso se avisa así: " + avisos);
            avisos.clear();

            // sale del vanish: vuelve al tabulador de los que no lo veían
            comprobar(PanelRed.despachar(fantasma, Panel.VANISH, "poner", buf(b -> b.writeBoolean(false))), "no puede salir del vanish");
            comprobar(!Vanish.esta(fantasma) && !d.enVanish(fantasma.getUUID()), "sigue en vanish");
            Vanish.actualizar(conNueva);
            comprobar(avisos.size() == 2 && avisos.contains(new Aviso(normal, fantasma.getUUID(), true))
                    && avisos.contains(new Aviso(nueva, fantasma.getUUID(), true)), "al salir del vanish se avisa así: " + avisos);
            comprobar(!Vanish.entraCallado(fantasma), "sin vanish entraría callado");
        });
        h.succeed();
    }

    /** Quien pierde el permiso estando en vanish (le quitan el rango o se borra) deja de estar en vanish. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void vanishSeAcabaAlPerderElPermiso(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_vanish2"), j = jugador(h, "degradado"), otro = jugador(h, "testigo");
        DatosAdmin d = DatosAdmin.de(h.getLevel().getServer());
        conOps(h, Set.of(op), () -> {
            Rango r = rango(h, "Temporal", "", Panel.VANISH);
            d.asignar(j.getUUID(), r.id());
            comprobar(Vanish.poner(j, true) && Vanish.esta(j), "no entra en vanish");
            comprobar(!Vanish.poner(otro, true) && !Vanish.esta(otro), "entra en vanish quien no puede");
            d.borrar(r.id());
            Vanish.actualizar(List.of(op, j, otro));
            comprobar(!Vanish.esta(j) && !d.enVanish(j.getUUID()), "sigue en vanish sin permiso");

            // y quien se fue en vanish y vuelve sin permiso entra como cualquiera
            d.vanish(j.getUUID(), true);
            comprobar(!Vanish.entraCallado(j) && !d.enVanish(j.getUUID()), "entra callado sin permiso");
        });
        h.succeed();
    }

    /** Lo que ve cada cliente: a quién no dibujarle el nombre (los que no pueden verlo) o a quién marcar (los admins). */
    @GameTest(template = EMPTY_STRUCTURE)
    public void vanishLoQueSabeCadaCliente(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_vanish3"), normal = jugador(h, "normal3");
        conOps(h, Set.of(op), () -> {
            List<ServerPlayer> todos = List.of(op, normal);
            Panel.alEntrar(op);
            Panel.alEntrar(normal);
            comprobar(Vanish.poner(op, true), "un op no puede entrar en vanish");
            try {
                int vistos = 0;
                for (Envio e : capturar(todos)) {
                    if (!e.tipo().equals("vanish")) continue;
                    boolean puedeVer = e.datos().readBoolean();
                    List<UUID> quienes = e.datos().readList(FriendlyByteBuf::readUUID);
                    comprobar(puedeVer == (e.aQuien() == op), "a " + e.aQuien().getGameProfile().getName() + " se le dice que puede ver: " + puedeVer);
                    comprobar(quienes.equals(List.of(op.getUUID())), "la lista de vanish que llega es " + quienes);
                    vistos++;
                }
                comprobar(vistos == 2, "el estado del vanish ha llegado a " + vistos + " clientes");
            } finally {
                Vanish.poner(op, false);
            }
        });
        h.succeed();
    }

    /** El paquete con el que se quita a alguien del tabulador sin quitarle la piel. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void vanishPaqueteDelTabulador(GameTestHelper h) {
        UUID id = UUID.randomUUID();
        for (boolean visible : new boolean[]{false, true}) {
            ClientboundPlayerInfoUpdatePacket p = Vanish.paqueteListado(id, visible);
            comprobar(p.actions().size() == 1 && p.actions().contains(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LISTED),
                    "el paquete hace " + p.actions());
            comprobar(p.entries().size() == 1 && p.entries().get(0).profileId().equals(id) && p.entries().get(0).listed() == visible,
                    "el paquete dice " + p.entries());
        }
        h.succeed();
    }

    // ---- mundo ----

    @GameTest(template = EMPTY_STRUCTURE)
    public void horaYClima(GameTestHelper h) {
        ServerPlayer op = jugador(h, "op_mundo");
        ServerLevel l = h.getLevel();
        long horaAntes = l.getDayTime();
        conOps(h, Set.of(op), () -> {
            try {
                long[] horas = {0L, 6000L, 12000L, 18000L};
                for (int i = 0; i < horas.length; i++) {
                    final int cual = i;
                    long antes = l.getDayTime();
                    comprobar(PanelRed.despachar(op, Panel.MUNDO, "hora", buf(b -> b.writeVarInt(cual))), "no acepta la hora " + i);
                    comprobar(l.getDayTime() % 24000L == horas[i], "la hora " + i + " deja el día en " + l.getDayTime() % 24000L);
                    comprobar(l.getDayTime() >= antes && l.getDayTime() - antes <= 24000L, "la hora no va hacia delante: de " + antes + " a " + l.getDayTime());
                }
                long hora = l.getDayTime();
                for (int malo : new int[]{-1, 4, 999}) {
                    PanelRed.despachar(op, Panel.MUNDO, "hora", buf(b -> b.writeVarInt(malo)));
                    comprobar(l.getDayTime() == hora, "acepta la hora " + malo);
                }

                comprobar(PanelRed.despachar(op, Panel.MUNDO, "clima", buf(b -> b.writeVarInt(1))), "no acepta lluvia");
                comprobar(l.getLevelData().isRaining() && !l.getLevelData().isThundering(), "no llueve");
                comprobar(PanelRed.despachar(op, Panel.MUNDO, "clima", buf(b -> b.writeVarInt(2))), "no acepta tormenta");
                comprobar(l.getLevelData().isRaining() && l.getLevelData().isThundering(), "no hay tormenta");
                for (int malo : new int[]{-1, 3, 999}) {
                    PanelRed.despachar(op, Panel.MUNDO, "clima", buf(b -> b.writeVarInt(malo)));
                    comprobar(l.getLevelData().isThundering(), "acepta el clima " + malo);
                }
                comprobar(PanelRed.despachar(op, Panel.MUNDO, "clima", buf(b -> b.writeVarInt(0))), "no acepta despejado");
                comprobar(!l.getLevelData().isRaining() && !l.getLevelData().isThundering(), "no despeja");
            } finally {
                l.setDayTime(horaAntes);
                l.setWeatherParameters(100000, 0, false, false);
            }
        });
        h.succeed();
    }

    // ---- donde se juntan el vanish y los chats del móvil ----

    /** A un admin en vanish nadie le abre un chat nuevo, salvo otro admin; él sí puede abrirlos. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void enVanishNadieTeAbreUnChat(GameTestHelper h) {
        ServerPlayer admin = jugador(h, "chat_admin"), otroAdmin = jugador(h, "chat_otro_admin"), vecino = jugador(h, "chat_vecino");
        conOps(h, Set.of(admin, otroAdmin), () -> {
            try {
                comprobar(com.nova3.movil.chats.Chats.permisoAbrir.test(vecino, admin.getUUID()), "sin vanish ya no se le puede abrir chat");
                comprobar(Vanish.poner(admin, true), "el admin no entra en vanish");
                comprobar(!com.nova3.movil.chats.Chats.permisoAbrir.test(vecino, admin.getUUID()), "un jugador abre chat con un admin en vanish");
                comprobar(com.nova3.movil.chats.Chats.permisoAbrir.test(otroAdmin, admin.getUUID()), "otro admin no puede abrirle chat");
                comprobar(com.nova3.movil.chats.Chats.permisoAbrir.test(admin, vecino.getUUID()), "el admin en vanish no puede abrir chats");
            } finally {
                Vanish.poner(admin, false);
            }
        });
        h.succeed();
    }

    /** Un jugador de estas pruebas con móvil y ya conocido por la agenda. */
    private static ServerPlayer conMovil(GameTestHelper h, String nombre) {
        ServerPlayer j = jugador(h, nombre);
        j.getInventory().clearContent();
        j.getInventory().setItem(0, new net.minecraft.world.item.ItemStack(com.nova3.movil.Movil.MOVIL));
        com.nova3.movil.chats.Agenda.revisar(j);
        return j;
    }

    private static boolean saleConectado(ServerPlayer para, ServerPlayer quien) {
        for (com.nova3.movil.chats.Contacto c : com.nova3.movil.chats.Agenda.lista(para))
            if (c.id().equals(quien.getUUID())) return c.conectado();
        throw new GameTestAssertException(quien.getGameProfile().getName() + " no sale en la agenda");
    }

    /** El móvil no delata a quien está en vanish: en la agenda de los demás sale como desconectado. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void enVanishLaAgendaNoTeDelata(GameTestHelper h) {
        ServerPlayer admin = conMovil(h, "agenda_admin"), otroAdmin = conMovil(h, "agenda_otro_admin"), vecino = conMovil(h, "agenda_vecino");
        conOps(h, Set.of(admin, otroAdmin), () -> {
            try {
                comprobar(saleConectado(vecino, admin), "sin vanish no sale como conectado");
                Vanish.poner(admin, true);
                comprobar(!saleConectado(vecino, admin), "la agenda enseña como conectado a un admin en vanish");
                comprobar(saleConectado(otroAdmin, admin), "otro admin no le ve conectado");
                comprobar(saleConectado(admin, vecino), "el admin en vanish no ve conectados a los demás");
            } finally {
                Vanish.poner(admin, false);
            }
        });
        h.succeed();
    }

    /** Escribir sin parar no inunda a nadie: pasado el tope de mensajes por segundo, se ignoran. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void mensajesTienenTope(GameTestHelper h) {
        ServerPlayer a = conMovil(h, "tope_a"), b = conMovil(h, "tope_b");
        com.nova3.movil.chats.Chat c = com.nova3.movil.chats.Chats.abrirPrivado(a, b.getUUID());
        comprobar(c != null, "no se abre el chat");
        for (int i = 0; i < com.nova3.movil.chats.Chats.MENSAJES_POR_SEGUNDO; i++)
            comprobar(com.nova3.movil.chats.Chats.enviar(a, c.id, "hola " + i), "corta antes del tope (mensaje " + i + ")");
        comprobar(!com.nova3.movil.chats.Chats.enviar(a, c.id, "uno más"), "no corta al pasar del tope");
        comprobar(com.nova3.movil.chats.Chats.enviar(b, c.id, "yo sí"), "el tope de uno le cuenta a otro");
        h.succeed();
    }

    /** Que te hayan tocado en la agenda no se puede averiguar: un chat vacío no existe para el otro hasta el primer mensaje. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void chatVacioNoSeDescubre(GameTestHelper h) {
        ServerPlayer a = conMovil(h, "vacio_a"), b = conMovil(h, "vacio_b");
        com.nova3.movil.chats.Chat c = com.nova3.movil.chats.Chats.abrirPrivado(a, b.getUUID());
        comprobar(c != null, "no se abre el chat");
        comprobar(!com.nova3.movil.chats.Chats.enviarMiembros(b, c.id) && !com.nova3.movil.chats.Chats.enviarPagina(b, c.id, Long.MAX_VALUE) && !com.nova3.movil.chats.Chats.marcarLeido(b, c.id),
                "el otro puede mirar un chat vacío que le han abierto");
        comprobar(com.nova3.movil.chats.Chats.enviarMiembros(a, c.id), "quien lo abrió no puede mirarlo");
        comprobar(com.nova3.movil.chats.Chats.enviar(a, c.id, "hola"), "no se puede escribir");
        comprobar(com.nova3.movil.chats.Chats.enviarMiembros(b, c.id), "con un mensaje ya, el otro sigue sin verlo");
        h.succeed();
    }

    /** En vanish, coger o soltar el móvil no cambia nada para los demás: sería una forma de notar que está conectado. */
    @GameTest(template = EMPTY_STRUCTURE)
    public void enVanishElMovilNoTeDelata(GameTestHelper h) {
        ServerPlayer admin = conMovil(h, "movil_admin");
        conOps(h, Set.of(admin), () -> {
            try {
                Vanish.poner(admin, true);
                admin.getInventory().clearContent();
                com.nova3.movil.chats.Agenda.revisar(admin);
                comprobar(com.nova3.movil.chats.Agenda.conMovil(admin.server, admin.getUUID()), "al soltar el móvil en vanish, desaparece para los demás");
                Vanish.poner(admin, false);
                com.nova3.movil.chats.Agenda.revisar(admin);
                comprobar(!com.nova3.movil.chats.Agenda.conMovil(admin.server, admin.getUUID()), "fuera del vanish no se entera de que ya no lleva móvil");
            } finally {
                Vanish.poner(admin, false);
            }
        });
        h.succeed();
    }
}
