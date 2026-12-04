package com.nova3.admin;

import com.nova3.Nova3;
import com.nova3.config.Config;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;

/**
 * El creativo por rango: qué puede coger en creativo quien tiene un rango con límite ({@link LimiteCreativo}).
 *
 * <p><b>Lo decide el servidor.</b> En creativo el cliente manda en su inventario: le dice al servidor «en esta ranura
 * hay esto» y el juego se lo cree. Aquí se mira cada uno de esos avisos ({@link #dejarPoner}) y, si lo que trae no
 * está en la lista del rango, no se aplica y se le vuelve a mandar su inventario de verdad. También se corta la otra
 * forma de sacar objetos de la nada en creativo: clonar con el clic central lo que hay en un cofre
 * ({@link #dejarClonar}). Esconder cosas en la pantalla del creativo es solo una ayuda: quien se la salte con un
 * cliente trucado se encuentra con esto.
 *
 * <p><b>Quién tiene límite:</b> quien no es op y tiene un rango con lista. Un rango sin lista no limita; los op, nunca.
 *
 * <p><b>Qué vale:</b> el objeto tiene que estar en la lista del rango, y también todo lo que lleve dentro (un cofre o
 * una caja de shulker con cosas, un saco, una ballesta cargada): si no, un cofre permitido serviría para sacar
 * cualquier cosa. Un huevo de generación que diga por dentro qué criatura saca tampoco vale.
 *
 * <p><b>Lo que ya era suyo no se pierde.</b> Mover un objeto por el inventario en creativo son dos avisos («esta
 * ranura se queda vacía», «en esta otra hay esto»). Si el objeto no está en la lista (lo consiguió jugando), al
 * vaciar la ranura se apunta, y con ese apunte puede volver a dejarlo en otra ranura o tirarlo, una sola vez y sin
 * cambiarle nada: no sirve para multiplicarlo.
 */
public final class Creativo {

    private Creativo() {}

    /** Cuántos objetos y cuántas pestañas caben en el límite de un rango. */
    public static final int MAX_OBJETOS = 8192, MAX_PESTANAS = 64;
    /** Hasta dónde se mira dentro de un objeto (cofres dentro de cofres) y cuántas etiquetas como mucho. */
    private static final int MAX_FONDO = 12, MAX_NODOS = 2048;
    /** Cuántos objetos «en la mano» se le recuerdan a cada jugador. */
    private static final int MAX_APUNTES = 64;

    private static final String CLAVE = "creativo.por_rango.activo";

    /** Lo que cada jugador ha quitado de su inventario en creativo y no podría volver a sacar: puede recolocarlo. */
    private static final Map<UUID, List<ItemStack>> APUNTES = new HashMap<>();
    /** Cuándo se le avisó por última vez a cada jugador de que algo no se le deja (para no repetirlo sin parar). */
    private static final Map<UUID, Integer> AVISADO = new HashMap<>();
    /** Los límites ya pasados a números de objeto, para mandarlos por la red sin rehacerlos cada vez. */
    private static final Map<LimiteCreativo, long[]> BITS = new WeakHashMap<>();

    /** Por dónde salen los paquetes del juego que devuelven a un cliente a la realidad. Solo se cambia en las pruebas. */
    public static BiConsumer<ServerPlayer, Packet<?>> salida = (j, p) -> j.connection.send(p);
    /** Cómo se le dice a un jugador por qué no se le deja algo (la clave del mensaje). Solo se cambia en las pruebas. */
    public static BiConsumer<ServerPlayer, String> aviso = (j, clave) -> j.displayClientMessage(Component.translatable(clave), true);

    /**
     * Alguien va a usar o colocar lo que lleva en esa mano (sobre un bloque, al aire o sobre una entidad).
     *
     * @param donde el bloque sobre el que lo usa y por qué cara, o null si no es sobre un bloque
     * @return false si no se le deja: entonces ya se le ha devuelto a su cliente lo que hay de verdad
     */
    public static boolean dejarUsar(ServerPlayer j, InteractionHand mano, BlockPos donde, Direction cara) {
        return true;
    }

    static void registrar() {
        Config.SERVIDOR.definirBool(CLAVE, true, "Creativo por rango: aplica el límite de lo que cada rango puede coger en creativo.");
        PanelRed.alRecibir(Panel.RANGOS, "creativo", (j, b) -> {
            String id = b.readUtf(PanelRed.MAX_NOMBRE);
            LimiteCreativo limite = null;
            if (b.readBoolean()) {
                int cuantas = b.readVarInt();
                Rangos.exigir(cuantas >= 0 && cuantas <= MAX_PESTANAS, "demasiadas pestañas");
                Set<String> pestanas = new LinkedHashSet<>();
                for (int i = 0; i < cuantas; i++) pestanas.add(b.readUtf(128));
                limite = deBits(pestanas, b.readLongArray());
                Rangos.exigir(limite != null, "esa lista de objetos no vale");
            }
            Rangos.exigir(DatosAdmin.de(j.server).limitar(id, limite), "ese límite no vale");
            Rango r = DatosAdmin.de(j.server).rango(id);
            Nova3.LOG.info("Panel: {} ha puesto el creativo del rango «{}» en: {}", j.getGameProfile().getName(), r.nombre(),
                    limite == null ? "sin límite" : limite.pestanas().size() + " pestañas, " + limite.objetos().size() + " objetos");
            Panel.refrescar(j.server);
        });
        // la lista entera de un rango solo se manda cuando el op abre ese rango
        PanelRed.alRecibir(Panel.RANGOS, "pedir_creativo", (j, b) -> {
            String id = b.readUtf(PanelRed.MAX_NOMBRE);
            Rango r = DatosAdmin.de(j.server).rango(id);
            Rangos.exigir(r != null, "ese rango no existe");
            LimiteCreativo l = r.creativo();
            PanelRed.enviar(j, Panel.RANGOS, "creativo", o -> {
                o.writeUtf(id);
                o.writeBoolean(l != null);
                if (l == null) return;
                o.writeInt(l.firma());
                o.writeCollection(l.pestanas(), (oo, p) -> oo.writeUtf(p));
                o.writeLongArray(bits(l));
            });
        });
    }

    /** Si ese texto tiene forma de id ({@code minecraft:stone}) y un largo razonable. */
    public static boolean esId(String texto) {
        return texto != null && texto.length() <= 128 && texto.indexOf(':') > 0 && ResourceLocation.tryParse(texto) != null;
    }

    // ------------------------------------------------------------------ el límite de cada uno

    /** El límite que tiene ese jugador ahora mismo en creativo, o null si no tiene ninguno. */
    public static LimiteCreativo limiteDe(ServerPlayer j) {
        if (j.server == null || !Config.SERVIDOR.bool(CLAVE) || Panel.esOp.test(j)) return null;
        Rango r = Rangos.de(j);
        return r == null ? null : r.creativo();
    }

    /** El id de registro de ese objeto. */
    public static String id(Item objeto) {
        return BuiltInRegistries.ITEM.getKey(objeto).toString();
    }

    /** Si ese límite deja tener esa pila: el objeto y todo lo que lleve dentro tienen que estar en la lista. */
    public static boolean permitido(LimiteCreativo limite, ItemStack pila) {
        if (pila.isEmpty()) return true;
        if (!limite.objetos().contains(id(pila.getItem()))) return false;
        CompoundTag datos = pila.getTag();
        if (datos == null) return true;
        if (pila.getItem() instanceof SpawnEggItem && datos.contains("EntityTag")) return false;
        return dentroVale(limite, datos, 0, new int[1]);
    }

    /** Recorre los datos de un objeto buscando otros objetos guardados dentro (algo con «id» y «Count»). */
    private static boolean dentroVale(LimiteCreativo limite, Tag dato, int fondo, int[] nodos) {
        if (fondo > MAX_FONDO || ++nodos[0] > MAX_NODOS) return false;
        if (dato instanceof CompoundTag c) {
            if (c.contains("id", Tag.TAG_STRING) && c.contains("Count", Tag.TAG_ANY_NUMERIC) && !limite.objetos().contains(idCompleto(c.getString("id"))))
                return false;
            for (String clave : c.getAllKeys())
                if (!dentroVale(limite, c.get(clave), fondo + 1, nodos)) return false;
        } else if (dato instanceof ListTag l) {
            if (l.getElementType() != Tag.TAG_COMPOUND && l.getElementType() != Tag.TAG_LIST) return true;
            for (Tag t : l)
                if (!dentroVale(limite, t, fondo + 1, nodos)) return false;
        }
        return true;
    }

    /** «stone» y «minecraft:stone» son el mismo objeto. */
    private static String idCompleto(String id) {
        ResourceLocation r = ResourceLocation.tryParse(id);
        return r == null ? id : r.toString();
    }

    // ------------------------------------------------------------------ lo que llega de un cliente en creativo

    /**
     * Un cliente en creativo dice «en esta ranura hay esto» (o, con una ranura negativa, «tiro esto al suelo»).
     *
     * @return false si no se le deja: entonces no se aplica y ya se le ha mandado su inventario de verdad
     */
    public static boolean dejarPoner(ServerPlayer j, int ranura, ItemStack pila) {
        LimiteCreativo limite = limiteDe(j);
        if (limite == null || !j.gameMode.isCreative()) return true;
        boolean enInventario = ranura >= 1 && ranura <= 45, tirar = ranura < 0;
        // lo que el juego va a ignorar de todas formas no cuenta para nada
        if (!enInventario && !tirar) return true;
        if (!pila.isEmpty() && (pila.getDamageValue() < 0 || pila.getCount() > 64 || !pila.isItemEnabled(j.level().enabledFeatures()))) return true;

        // «copia lo que hay dentro del bloque que está en x, y, z» (Ctrl + clic central): el juego rellenaría el objeto
        // después de mirarlo aquí, con lo que haya en ese cofre. Con límite, no.
        CompoundTag bloque = pila.getTagElement("BlockEntityTag");
        if (bloque != null && bloque.contains("x") && bloque.contains("y") && bloque.contains("z")) {
            negar(j);
            return false;
        }

        ItemStack antes = enInventario ? j.inventoryMenu.getSlot(ranura).getItem() : ItemStack.EMPTY;
        boolean mismo = !antes.isEmpty() && ItemStack.isSameItemSameTags(antes, pila);
        List<ItemStack> apuntes = APUNTES.computeIfAbsent(j.getUUID(), u -> new ArrayList<>());
        if (!pila.isEmpty() && !permitido(limite, pila)) {
            // no está en su lista: solo vale si ya era suyo (lo que ya había en la ranura, o lo que quitó de otra)
            int faltan = pila.getCount() - (mismo ? antes.getCount() : 0);
            if (faltan > 0 && !gastar(apuntes, pila, faltan)) {
                negar(j);
                return false;
            }
        }
        // lo que deja de estar en la ranura y no podría volver a sacar queda apuntado, para que pueda recolocarlo
        if (!antes.isEmpty() && !permitido(limite, antes)) {
            int sobran = antes.getCount() - (mismo ? pila.getCount() : 0);
            if (sobran > 0) {
                apuntes.add(antes.copyWithCount(sobran));
                while (apuntes.size() > MAX_APUNTES) apuntes.remove(0);
            }
        }
        return true;
    }

    /** Quita de los apuntes esa cantidad de ese objeto exacto, si la hay entera. */
    private static boolean gastar(List<ItemStack> apuntes, ItemStack pila, int cuantos) {
        int hay = 0;
        for (ItemStack a : apuntes)
            if (ItemStack.isSameItemSameTags(a, pila)) hay += a.getCount();
        if (hay < cuantos) return false;
        for (int i = apuntes.size() - 1; i >= 0 && cuantos > 0; i--) {
            ItemStack a = apuntes.get(i);
            if (!ItemStack.isSameItemSameTags(a, pila)) continue;
            int quita = Math.min(cuantos, a.getCount());
            cuantos -= quita;
            if (quita == a.getCount()) apuntes.remove(i);
            else a.shrink(quita);
        }
        return true;
    }

    /**
     * Un clic en un cofre (o cualquier otro contenedor) de alguien en creativo. Lo único que se corta es clonar: el
     * clic central sobre un objeto y el arrastre con el botón central, que en creativo dan una pila entera de la nada.
     *
     * @return false si no se le deja
     */
    public static boolean dejarClonar(ServerPlayer j, int contenedor, ClickType clic, int ranura, int boton) {
        if (clic != ClickType.CLONE && clic != ClickType.QUICK_CRAFT) return true;
        LimiteCreativo limite = limiteDe(j);
        if (limite == null || !j.getAbilities().instabuild) return true;
        AbstractContainerMenu menu = j.containerMenu;
        if (menu.containerId != contenedor) return true;
        ItemStack pila;
        if (clic == ClickType.CLONE) {
            if (ranura < 0 || ranura >= menu.slots.size()) return true;
            pila = menu.getSlot(ranura).getItem();
        } else {
            if (AbstractContainerMenu.getQuickcraftType(boton) != 2) return true;
            pila = menu.getCarried();
        }
        if (permitido(limite, pila)) return true;
        negar(j);
        return false;
    }

    /** No se le deja: su cliente vuelve a ver lo que tiene de verdad, y se le dice por qué (una vez por segundo como mucho). */
    private static void negar(ServerPlayer j) {
        j.inventoryMenu.sendAllDataToRemote();
        if (j.containerMenu != j.inventoryMenu) j.containerMenu.sendAllDataToRemote();
        int ahora = j.server.getTickCount();
        Integer antes = AVISADO.put(j.getUUID(), ahora);
        if (antes != null && ahora - antes >= 0 && ahora - antes < 20) return;
        j.displayClientMessage(Component.translatable("panel.nova3.creativo.no_permitido"), true);
        Nova3.LOG.info("Creativo: a {} no se le deja coger algo que su rango no permite", j.getGameProfile().getName());
    }

    static void olvidar(UUID jugador) {
        APUNTES.remove(jugador);
        AVISADO.remove(jugador);
    }

    static void vaciar() {
        APUNTES.clear();
        AVISADO.clear();
    }

    // ------------------------------------------------------------------ por la red: un bit por objeto

    /**
     * El límite como lo ve la red: un bit por cada objeto del juego (por su número de registro, que cliente y
     * servidor comparten), encendido si está permitido. Así toda la lista ocupa unos cientos de bytes.
     */
    public static long[] bits(LimiteCreativo limite) {
        synchronized (BITS) {
            return BITS.computeIfAbsent(limite, l -> {
                BitSet b = new BitSet();
                for (String id : l.objetos()) {
                    ResourceLocation r = ResourceLocation.tryParse(id);
                    Item objeto = r == null ? Items.AIR : BuiltInRegistries.ITEM.getOptional(r).orElse(Items.AIR);
                    if (objeto != Items.AIR) b.set(BuiltInRegistries.ITEM.getId(objeto));
                }
                return b.toLongArray();
            });
        }
    }

    /** Los objetos que hay encendidos en esos bits. Los que no existan se saltan. */
    public static Set<Item> objetos(long[] bits) {
        Set<Item> l = new LinkedHashSet<>();
        BitSet b = BitSet.valueOf(bits);
        int total = BuiltInRegistries.ITEM.size();
        for (int i = b.nextSetBit(0); i >= 0 && i < total; i = b.nextSetBit(i + 1)) {
            Item objeto = BuiltInRegistries.ITEM.byId(i);
            if (objeto != Items.AIR) l.add(objeto);
        }
        return l;
    }

    /** Los bits de esos objetos. */
    public static long[] bits(Collection<Item> objetos) {
        BitSet b = new BitSet();
        for (Item objeto : objetos)
            if (objeto != Items.AIR) b.set(BuiltInRegistries.ITEM.getId(objeto));
        return b.toLongArray();
    }

    /** El límite que describe lo que manda un cliente, o null si no vale (bits de más, demasiados objetos, pestañas raras). */
    public static LimiteCreativo deBits(Set<String> pestanas, long[] bits) {
        if (pestanas.size() > MAX_PESTANAS) return null;
        for (String p : pestanas)
            if (!esId(p)) return null;
        BitSet b = BitSet.valueOf(bits);
        if (b.length() > BuiltInRegistries.ITEM.size() || b.cardinality() > MAX_OBJETOS) return null;
        Set<String> ids = new LinkedHashSet<>();
        for (Item objeto : objetos(bits)) ids.add(id(objeto));
        return new LimiteCreativo(Set.copyOf(pestanas), Set.copyOf(ids));
    }
}
