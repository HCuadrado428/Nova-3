package com.nova3.admin.moderar;

import com.nova3.admin.Panel;
import com.nova3.admin.PanelRed;
import com.nova3.admin.Rangos;
import com.nova3.admin.Vanish;
import com.nova3.movil.chats.Agenda;
import com.nova3.movil.chats.DatosChats;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * La sección «Moderar» del panel (un rango puede darla). De un jugador elegido: congelarlo, silenciarlo, ver su
 * inventario y su cofre de ender (y, si quien mira es op, quitarle objetos), ir a él, traerlo y su historial de
 * moderación.
 *
 * <p>Lo que se puede pedir: {@code pedir_jugadores} (buscar, por páginas), {@code pedir_estado}, {@code congelar},
 * {@code silenciar}, {@code ver}, {@code pedir_inventario}, {@code quitar} (solo op), {@code ir}, {@code traer} y
 * {@code pedir_historial}. Las dos primeras valen también en la sección Móvil, que elige jugador igual.
 */
public final class Moderar {

    private Moderar() {}

    /** Cuántos jugadores van en cada página de la búsqueda y cuántas líneas en cada página del historial. */
    public static final int JUGADORES_POR_PAGINA = 30, HISTORIAL_POR_PAGINA = 15;
    /** Las zonas de las que se puede quitar un objeto: el inventario (huecos 0 a 40) y el cofre de ender (0 a 26). */
    public static final int INVENTARIO = 0, ENDER = 1;

    static void registrar() {
        for (String s : new String[]{Moderacion.MODERAR, Moderacion.MOVILES}) {
            PanelRed.alRecibir(s, "pedir_jugadores", (j, b) -> enviarJugadores(j, s, b.readUtf(Moderacion.MAX_BUSCAR * 4), b.readVarInt()));
            PanelRed.alRecibir(s, "pedir_estado", (j, b) -> enviarEstado(j, s, b.readUUID()));
        }
        String m = Moderacion.MODERAR;
        PanelRed.alRecibir(m, "congelar", (j, b) -> congelar(j, b.readUUID(), b.readBoolean()));
        PanelRed.alRecibir(m, "silenciar", (j, b) -> silenciar(j, b.readUUID(), b.readVarInt()));
        PanelRed.alRecibir(m, "ver", (j, b) -> ver(j, b.readUUID(), b.readBoolean()));
        PanelRed.alRecibir(m, "pedir_inventario", (j, b) -> enviarInventario(j, b.readUUID()));
        PanelRed.alRecibir(m, "quitar", (j, b) -> quitar(j, b.readUUID(), b.readVarInt(), b.readVarInt(), b.readUtf(256), b.readVarInt()));
        PanelRed.alRecibir(m, "ir", (j, b) -> ir(j, b.readUUID(), false));
        PanelRed.alRecibir(m, "traer", (j, b) -> ir(j, b.readUUID(), true));
        PanelRed.alRecibir(m, "pedir_historial", (j, b) -> enviarHistorial(j, b.readUUID(), b.readLong()));
    }

    // ------------------------------------------------------------------ elegir a alguien

    /** Alguien que sale en la búsqueda. */
    record Candidato(UUID id, String nombre, boolean conectado) {}

    /** Las marcas de cada jugador en la lista: congelado, silenciado, sin móvil, op. */
    public static final int CONGELADO = 1, SILENCIADO = 2, SIN_MOVIL = 4, OP = 8;

    static int marcas(MinecraftServer s, UUID id) {
        int m = 0;
        DatosModeracion.Castigo c = DatosModeracion.de(s).castigo(id);
        if (c != null && c.congelado) m |= CONGELADO;
        if (Moderacion.restanteSilencio(s, id) != 0) m |= SILENCIADO;
        if (Moderacion.restanteSinMovil(s, id) != 0) m |= SIN_MOVIL;
        if (Moderacion.esOp(s, id)) m |= OP;
        return m;
    }

    /** Si ese admin ve a esa persona como conectada (a quien está en vanish solo le ve conectado quien puede verlo). */
    static boolean seVeConectado(ServerPlayer quien, UUID id) {
        return Agenda.conectado(id) != null && (!Vanish.esta(id) || Vanish.puedeVer(quien));
    }

    /**
     * Busca jugadores: todos los que el servidor ha visto alguna vez (y los conectados), cuyo nombre contenga ese texto.
     * Primero los conectados, luego por nombre. Por páginas.
     */
    static void enviarJugadores(ServerPlayer j, String seccion, String filtro, int pagina) {
        Rangos.exigir(pagina >= 0 && pagina <= 10000, "página fuera de rango");
        MinecraftServer s = j.server;
        String f = filtro.strip().toLowerCase(Locale.ROOT);
        Set<UUID> vistos = new HashSet<>();
        List<Candidato> todos = new ArrayList<>();
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            if (vistos.add(p.getUUID()) && p.getGameProfile().getName().toLowerCase(Locale.ROOT).contains(f))
                todos.add(new Candidato(p.getUUID(), p.getGameProfile().getName(), seVeConectado(j, p.getUUID())));
        }
        for (DatosChats.Persona p : DatosChats.de(s).personas()) {
            if (!vistos.add(p.id) || p.nombre.isEmpty() || !p.nombre.toLowerCase(Locale.ROOT).contains(f)) continue;
            todos.add(new Candidato(p.id, p.nombre, seVeConectado(j, p.id)));
        }
        todos.sort(Comparator.comparing((Candidato c) -> !c.conectado()).thenComparing(c -> c.nombre().toLowerCase(Locale.ROOT)));
        int desde = Math.min(todos.size(), pagina * JUGADORES_POR_PAGINA), hasta = Math.min(todos.size(), desde + JUGADORES_POR_PAGINA);
        List<Candidato> trozo = todos.subList(desde, hasta);
        PanelRed.enviar(j, seccion, "jugadores", b -> {
            b.writeUtf(filtro);
            b.writeVarInt(pagina);
            b.writeVarInt(todos.size());
            b.writeCollection(trozo, (x, c) -> {
                x.writeUUID(c.id());
                x.writeUtf(c.nombre());
                x.writeBoolean(c.conectado());
                x.writeVarInt(marcas(s, c.id()));
            });
        });
    }

    /** Lo que se sabe ahora de ese jugador: si está, si es op y lo que le queda de cada castigo. */
    static void enviarEstado(ServerPlayer j, String seccion, UUID id) {
        MinecraftServer s = j.server;
        DatosModeracion.Castigo c = DatosModeracion.de(s).castigo(id);
        boolean congelado = c != null && c.congelado;
        long silencio = Moderacion.restanteSilencio(s, id), movil = Moderacion.restanteSinMovil(s, id);
        boolean conectado = seVeConectado(j, id), op = Moderacion.esOp(s, id);
        String nombre = Moderacion.nombre(s, id);
        PanelRed.enviar(j, seccion, "estado", b -> {
            b.writeUUID(id);
            b.writeUtf(nombre);
            b.writeBoolean(conectado);
            b.writeBoolean(op);
            b.writeBoolean(congelado);
            b.writeLong(silencio == Long.MAX_VALUE ? -1 : silencio);
            b.writeLong(movil == Long.MAX_VALUE ? -1 : movil);
        });
    }

    /** El jugador conectado con ese id, si quien pide le ve conectado; si no, null. */
    static ServerPlayer conectado(ServerPlayer quien, UUID id) {
        ServerPlayer p = Agenda.conectado(id);
        return p != null && seVeConectado(quien, id) ? p : null;
    }

    // ------------------------------------------------------------------ castigos

    /** Congela o descongela a alguien (conectado o no). @return si se ha hecho */
    public static boolean congelar(ServerPlayer j, UUID id, boolean poner) {
        MinecraftServer s = j.server;
        if (poner ? !Moderacion.puedeCastigar(j, id) : !Moderacion.puedePerdonar(j, id)) {
            Moderacion.aviso(j, Moderacion.MODERAR, "panel.nova3.moderar.no_puedes");
            return false;
        }
        DatosModeracion d = DatosModeracion.de(s);
        DatosModeracion.Castigo c = d.castigoDe(id);
        if (c.congelado == poner) {
            enviarEstado(j, Moderacion.MODERAR, id);
            return false;
        }
        c.congelado = poner;
        c.nombre = Moderacion.nombre(s, id);
        d.cambiado();
        ServerPlayer otro = Agenda.conectado(id);
        if (otro != null) {
            if (poner) {
                // quieto de verdad: sin montura y sin contenedores abiertos
                otro.stopRiding();
                otro.closeContainer();
                otro.sendSystemMessage(Component.translatable("moderar.nova3.congelado.puesto").withStyle(ChatFormatting.AQUA));
            } else {
                otro.sendSystemMessage(Component.translatable("moderar.nova3.congelado.quitado").withStyle(ChatFormatting.GREEN));
            }
        }
        Moderacion.apuntar(s, j, poner ? "congelar" : "descongelar", id, "");
        enviarEstado(j, Moderacion.MODERAR, id);
        return true;
    }

    /**
     * Silencia a alguien durante la duración número {@code duracion} de {@link Moderacion#DURACIONES}, o le quita el
     * silencio (con -1). @return si se ha hecho
     */
    public static boolean silenciar(ServerPlayer j, UUID id, int duracion) {
        Rangos.exigir(duracion >= -1 && duracion < Moderacion.DURACIONES.length, "duración fuera de rango");
        MinecraftServer s = j.server;
        boolean poner = duracion >= 0;
        if (poner ? !Moderacion.puedeCastigar(j, id) : !Moderacion.puedePerdonar(j, id)) {
            Moderacion.aviso(j, Moderacion.MODERAR, "panel.nova3.moderar.no_puedes");
            return false;
        }
        DatosModeracion d = DatosModeracion.de(s);
        DatosModeracion.Castigo c = d.castigoDe(id);
        c.silencioHasta = poner ? Moderacion.hasta(duracion) : 0;
        c.nombre = Moderacion.nombre(s, id);
        d.cambiado();
        ServerPlayer otro = Agenda.conectado(id);
        if (otro != null) otro.sendSystemMessage(poner
                ? Component.translatable("moderar.nova3.silencio.puesto", Moderacion.tiempo(Moderacion.DURACIONES[duracion])).withStyle(ChatFormatting.RED)
                : Component.translatable("moderar.nova3.silencio.quitado").withStyle(ChatFormatting.GREEN));
        Moderacion.apuntar(s, j, poner ? "silenciar" : "quitar_silencio", id, poner ? duracionTexto(duracion) : "");
        enviarEstado(j, Moderacion.MODERAR, id);
        return true;
    }

    static String duracionTexto(int i) {
        return new String[]{"5 min", "30 min", "1 h", "1 día", "hasta quitarlo"}[i];
    }

    // ------------------------------------------------------------------ inventario

    /** Abre a ese admin el inventario (o el cofre de ender) de alguien conectado, de solo lectura. @return si se ha abierto */
    public static boolean ver(ServerPlayer j, UUID id, boolean ender) {
        ServerPlayer otro = conectado(j, id);
        if (otro == null || !Moderacion.puedeTocar(j, id)) {
            Moderacion.aviso(j, Moderacion.MODERAR, otro == null ? "panel.nova3.moderar.no_conectado" : "panel.nova3.moderar.no_puedes");
            return false;
        }
        Moderacion.apuntar(j.server, j, ender ? "ver_ender" : "ver_inventario", id, "");
        j.openMenu(MenuSoloLectura.para(otro, ender));
        return true;
    }

    /** Lo que lleva alguien conectado, hueco a hueco (solo los que tienen algo), para poder quitarle algo. */
    static void enviarInventario(ServerPlayer j, UUID id) {
        ServerPlayer otro = conectado(j, id);
        boolean puede = otro != null && Moderacion.puedeTocar(j, id);
        PanelRed.enviar(j, Moderacion.MODERAR, "inventario", b -> {
            b.writeUUID(id);
            b.writeBoolean(puede);
            if (!puede) return;
            List<int[]> huecos = new ArrayList<>();
            for (int i = 0; i < otro.getInventory().getContainerSize(); i++)
                if (!otro.getInventory().getItem(i).isEmpty()) huecos.add(new int[]{INVENTARIO, i});
            for (int i = 0; i < otro.getEnderChestInventory().getContainerSize(); i++)
                if (!otro.getEnderChestInventory().getItem(i).isEmpty()) huecos.add(new int[]{ENDER, i});
            b.writeCollection(huecos, (x, h) -> {
                ItemStack pila = zona(otro, h[0]).getItem(h[1]);
                x.writeVarInt(h[0]);
                x.writeVarInt(h[1]);
                x.writeUtf(BuiltInRegistries.ITEM.getKey(pila.getItem()).toString());
                x.writeVarInt(pila.getCount());
                x.writeUtf(pila.getHoverName().getString());
            });
        });
    }

    private static Container zona(ServerPlayer p, int zona) {
        return zona == ENDER ? p.getEnderChestInventory() : p.getInventory();
    }

    /**
     * Un op le quita a alguien conectado lo que hay en un hueco de su inventario o de su cofre de ender, siempre que
     * siga ahí lo que el op vio (el mismo objeto y la misma cantidad). Lo quitado va al inventario del op (si no cabe, a
     * sus pies): no se pierde nada. Queda en el registro.
     *
     * @return si se ha quitado
     */
    public static boolean quitar(ServerPlayer j, UUID id, int zona, int hueco, String objeto, int cuantos) {
        ServerPlayer otro = conectado(j, id);
        if (!Panel.esOp.test(j) || otro == null || !Moderacion.puedeTocar(j, id)) {
            Moderacion.aviso(j, Moderacion.MODERAR, otro == null ? "panel.nova3.moderar.no_conectado" : "panel.nova3.moderar.no_puedes");
            return false;
        }
        Rangos.exigir(zona == INVENTARIO || zona == ENDER, "zona que no existe");
        Container c = zona(otro, zona);
        Rangos.exigir(hueco >= 0 && hueco < c.getContainerSize(), "hueco fuera de rango");
        ItemStack pila = c.getItem(hueco);
        if (pila.isEmpty() || !BuiltInRegistries.ITEM.getKey(pila.getItem()).toString().equals(objeto) || pila.getCount() != cuantos) {
            // ha cambiado desde que lo vio: que lo vuelva a mirar
            Moderacion.aviso(j, Moderacion.MODERAR, "panel.nova3.moderar.ha_cambiado");
            enviarInventario(j, id);
            return false;
        }
        ItemStack quitado = c.removeItemNoUpdate(hueco);
        c.setChanged();
        String que = quitado.getCount() + " x " + objeto + (zona == ENDER ? " (cofre de ender)" : "");
        if (!j.getInventory().add(quitado) && !quitado.isEmpty()) j.drop(quitado, false);
        Moderacion.apuntar(j.server, j, "quitar_objeto", id, que);
        Moderacion.aviso(j, Moderacion.MODERAR, "panel.nova3.moderar.quitado");
        enviarInventario(j, id);
        return true;
    }

    // ------------------------------------------------------------------ ir y traer

    /** Lleva al admin hasta alguien conectado, o trae a ese alguien hasta el admin. @return si se ha hecho */
    public static boolean ir(ServerPlayer j, UUID id, boolean traer) {
        ServerPlayer otro = conectado(j, id);
        if (otro == null || otro == j || !Moderacion.puedeTocar(j, id)) {
            Moderacion.aviso(j, Moderacion.MODERAR, otro == null ? "panel.nova3.moderar.no_conectado" : "panel.nova3.moderar.no_puedes");
            return false;
        }
        ServerPlayer quien = traer ? otro : j, hasta = traer ? j : otro;
        quien.stopRiding();
        quien.teleportTo(hasta.serverLevel(), hasta.getX(), hasta.getY(), hasta.getZ(), quien.getYRot(), quien.getXRot());
        Moderacion.apuntar(j.server, j, traer ? "traer" : "ir", id, "");
        return true;
    }

    // ------------------------------------------------------------------ historial

    /**
     * Una página del historial de moderación de ese jugador (lo que se le ha hecho). Quien no es op no ve las lecturas
     * (qué chats o fotos suyos ha mirado un op).
     */
    static void enviarHistorial(ServerPlayer j, UUID id, long antesDe) {
        boolean op = Panel.esOp.test(j);
        Predicate<DatosModeracion.Entrada> suyas = e -> id.equals(e.objetivo()) && (op || !Moderacion.LECTURAS.contains(e.tipo()));
        DatosModeracion d = DatosModeracion.de(j.server);
        List<DatosModeracion.Entrada> pagina = d.pagina(suyas, antesDe, HISTORIAL_POR_PAGINA);
        boolean hayMas = !pagina.isEmpty() && d.hayAntes(suyas, pagina.get(pagina.size() - 1).n());
        PanelRed.enviar(j, Moderacion.MODERAR, "historial", b -> {
            b.writeUUID(id);
            b.writeBoolean(antesDe == Long.MAX_VALUE);
            b.writeBoolean(hayMas);
            b.writeCollection(pagina, Moderacion::escribir);
        });
    }
}
