package com.nova3.admin;

import com.nova3.Nova3;
import com.nova3.config.Config;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;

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
 * <p><b>Qué vale:</b> el objeto tiene que estar en la lista del rango <b>y sus datos tienen que ser inocuos</b>
 * ({@link #permitido}). La lista guarda solo ids, así que un id permitido permite también sus variantes normales (todas
 * las pociones del juego si está la poción, todos los libros encantados si está el libro); lo que decide es una lista
 * blanca de claves, con lo que el propio creativo pone en sus objetos y poco más:
 * <ul>
 *   <li>{@code Damage}, {@code RepairCost}, {@code HideFlags} y {@code display} (nombre, descripción y color);</li>
 *   <li>{@code Potion} con una poción que exista (sin efectos a medida);</li>
 *   <li>{@code Enchantments} y {@code StoredEnchantments} con encantamientos que existan y niveles dentro de su máximo;</li>
 *   <li>{@code BlockEntityTag} solo con {@code Items} (cada objeto de dentro pasa este mismo examen: si no, un cofre
 *       permitido serviría para sacar cualquier cosa) o {@code Patterns} (los dibujos de un estandarte);</li>
 *   <li>lo de las pestañas del creativo: el vuelo de un cohete (sin explosiones), el toque de un cuerno de cabra, el
 *       dibujo de un cuadro, el efecto corto de un estofado sospechoso y el nivel de un bloque de luz.</li>
 * </ul>
 * Cualquier otra clave no pasa: ni botines ({@code LootTable}), ni atributos ({@code AttributeModifiers}), ni criaturas
 * por dentro ({@code EntityTag}, {@code Bees}, generadores), ni efectos a medida ({@code CustomPotionEffects}), ni lo
 * que añada otro mod. Tampoco una cabeza con dueño: no hace daño, pero no está en la lista blanca.
 *
 * <p><b>Usar también cuenta.</b> En creativo lo que se coloca o se usa no se gasta, así que con límite no se puede usar
 * ni colocar (sobre un bloque, al aire o sobre una entidad) lo que no pasaría ese examen ({@link #dejarUsar}): un
 * bloque de esmeralda conseguido jugando se podría colocar mil veces.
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
    /** Hasta dónde se mira dentro de un objeto (cofres dentro de cofres) y cuántos datos como mucho. */
    private static final int MAX_FONDO = 4, MAX_NODOS = 2048;
    /** Lo más que miden un nombre o una línea de descripción (en bruto), cuántas líneas, encantamientos, dibujos y objetos dentro caben. */
    private static final int MAX_NOMBRE = 1024, MAX_LINEAS = 32, MAX_ENCANTAMIENTOS = 64, MAX_DIBUJOS = 16, MAX_DENTRO = 54;
    /** Lo más que dura (en tics) el efecto de un estofado sospechoso. */
    private static final int MAX_ESTOFADO = 600;
    /** Cuántos objetos «en la mano» se le recuerdan a cada jugador. */
    private static final int MAX_APUNTES = 64;

    private static final String CLAVE = "creativo.por_rango.activo";
    private static final String NO_PERMITIDO = "panel.nova3.creativo.no_permitido";
    /** Los motivos por los que no se guarda un límite: {@code panel.nova3.creativo.error.<cuál>}. */
    private static final String ERROR = "panel.nova3.creativo.error.";

    /** Lo que cada jugador ha quitado de su inventario en creativo y no podría volver a sacar: puede recolocarlo. */
    private static final Map<UUID, List<ItemStack>> APUNTES = new HashMap<>();
    /** Cuándo se le avisó por última vez a cada jugador de que algo no se le deja (para no repetirlo sin parar). */
    private static final Map<UUID, Map<String, Integer>> AVISADO = new HashMap<>();
    /** Los límites ya pasados a números de objeto, para mandarlos por la red sin rehacerlos cada vez. */
    private static final Map<LimiteCreativo, long[]> BITS = new WeakHashMap<>();

    /**
     * Las pociones que no se cogen con límite aunque la poción (el objeto) esté en la lista: las de admin de Nova 3. Recibe
     * el id de la botella ({@code nova3:espejismo}); lo pone {@code Pociones.registrar()}.
     */
    public static java.util.function.Predicate<String> pocionVetada = id -> false;

    /** Si esa botella está vetada (también con su id sin espacio de nombres, como lo lee el juego). */
    private static boolean vetada(String id) {
        ResourceLocation r = ResourceLocation.tryParse(id);
        return r != null && pocionVetada.test(r.toString());
    }

    /** Si ese objeto lleva una poción vetada (para que el cliente no la enseñe en el creativo con límite). */
    public static boolean conPocionVetada(ItemStack pila) {
        CompoundTag t = pila.getTag();
        return t != null && t.get("Potion") instanceof StringTag p && vetada(p.getAsString());
    }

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
        LimiteCreativo limite = limiteDe(j);
        if (limite == null || !j.gameMode.isCreative()) return true;
        ItemStack pila = j.getItemInHand(mano);
        if (pila.isEmpty() || permitido(limite, pila)) return true;
        // su cliente ya ha hecho como que lo colocaba: se le manda lo que hay de verdad, para que no vea un bloque fantasma
        if (donde != null) {
            Set<BlockPos> sitios = new LinkedHashSet<>();
            sitios.add(donde);
            sitios.add(donde.above());
            if (cara != null) {
                sitios.add(donde.relative(cara));
                sitios.add(donde.relative(cara).above());
            }
            for (BlockPos sitio : sitios) salida.accept(j, new ClientboundBlockUpdatePacket(j.level(), sitio));
        }
        negar(j, "panel.nova3.creativo.no_usar");
        return false;
    }

    static void registrar() {
        Config.SERVIDOR.definirBool(CLAVE, true, "Creativo por rango: aplica el límite de lo que cada rango puede coger en creativo.");
        // guardar el límite de un rango. Se contesta siempre: que se ha guardado, o por qué no
        PanelRed.alRecibir(Panel.RANGOS, "creativo", (j, b) -> {
            String id = "", motivo;
            try {
                id = b.readUtf(PanelRed.MAX_NOMBRE);
                motivo = guardarLimite(j, id, b);
            } catch (RuntimeException e) {
                motivo = ERROR + "datos";
            }
            contestar(j, id, motivo);
            Rangos.exigir(motivo == null, "no se guarda el creativo: " + motivo);
            Panel.refrescar(j.server);
        });
        // si el paquete es tan grande que ni se lee, también se dice
        PanelRed.alNoCaber(Panel.RANGOS, "creativo", j -> contestar(j, "", ERROR + "grande"));
        // con límite, en creativo no se usa ni se coloca lo que no se podría coger (también pasa por el cliente: ahí no se decide nada)
        UseBlockCallback.EVENT.register((jugador, mundo, mano, golpe) -> jugador instanceof ServerPlayer j
                && !dejarUsar(j, mano, golpe.getBlockPos(), golpe.getDirection()) ? InteractionResult.FAIL : InteractionResult.PASS);
        UseItemCallback.EVENT.register((jugador, mundo, mano) -> jugador instanceof ServerPlayer j && !dejarUsar(j, mano, null, null)
                ? InteractionResultHolder.fail(jugador.getItemInHand(mano)) : InteractionResultHolder.pass(ItemStack.EMPTY));
        UseEntityCallback.EVENT.register((jugador, mundo, mano, entidad, golpe) -> jugador instanceof ServerPlayer j
                && !dejarUsar(j, mano, null, null) ? InteractionResult.FAIL : InteractionResult.PASS);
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

    /**
     * Guarda el límite que manda el panel para ese rango.
     *
     * @return null si se ha guardado, o la clave de idioma del motivo por el que no
     */
    private static String guardarLimite(ServerPlayer j, String id, FriendlyByteBuf b) {
        LimiteCreativo limite = null;
        if (b.readBoolean()) {
            int cuantas = b.readVarInt();
            if (cuantas < 0 || cuantas > MAX_PESTANAS) return ERROR + "pestanas";
            Set<String> pestanas = new LinkedHashSet<>();
            for (int i = 0; i < cuantas; i++) {
                String pestana = b.readUtf(128);
                if (!esId(pestana)) return ERROR + "pestanas";
                pestanas.add(pestana);
            }
            long[] bits = b.readLongArray();
            if (BitSet.valueOf(bits).cardinality() > MAX_OBJETOS) return ERROR + "objetos";
            limite = deBits(pestanas, bits);
            if (limite == null) return ERROR + "datos";
        }
        if (!DatosAdmin.de(j.server).limitar(id, limite)) return ERROR + "rango";
        Rango r = DatosAdmin.de(j.server).rango(id);
        Nova3.LOG.info("Panel: {} ha puesto el creativo del rango «{}» en: {}", j.getGameProfile().getName(), r.nombre(),
                limite == null ? "sin límite" : limite.pestanas().size() + " pestañas, " + limite.objetos().size() + " objetos");
        return null;
    }

    /** Le dice al panel de quien guardaba cómo ha ido: el rango y el motivo por el que no ("" si se ha guardado). */
    private static void contestar(ServerPlayer j, String rango, String motivo) {
        PanelRed.enviar(j, Panel.RANGOS, "creativo_guardado", b -> {
            b.writeUtf(rango);
            b.writeUtf(motivo == null ? "" : motivo);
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

    /** Si ese límite deja tener esa pila: el objeto tiene que estar en la lista y sus datos tienen que ser inocuos. */
    public static boolean permitido(LimiteCreativo limite, ItemStack pila) {
        if (pila.isEmpty()) return true;
        if (!limite.objetos().contains(id(pila.getItem()))) return false;
        CompoundTag datos = pila.getTag();
        return datos == null || datosInocuos(limite, pila.getItem(), datos, 0, new int[1]);
    }

    /**
     * Si los datos de un objeto son inocuos: todas sus claves están en la lista blanca y valen lo que tienen que valer.
     *
     * @param fondo cuántos contenedores hay por encima (un cofre dentro de un cofre...)
     * @param nodos cuánto se lleva mirado en total, para no pasar del tope con datos enormes
     */
    private static boolean datosInocuos(LimiteCreativo limite, Item objeto, CompoundTag datos, int fondo, int[] nodos) {
        if (fondo > MAX_FONDO) return false;
        for (String clave : datos.getAllKeys()) {
            if (++nodos[0] > MAX_NODOS) return false;
            Tag v = datos.get(clave);
            boolean vale = switch (clave) {
                case "Damage", "RepairCost", "HideFlags" -> v instanceof NumericTag n && n.getAsInt() >= 0;
                case "display" -> v instanceof CompoundTag c && nombreInocuo(c);
                case "Potion" -> v instanceof StringTag t && existe(BuiltInRegistries.POTION, t.getAsString()) && !vetada(t.getAsString());
                case "Enchantments", "StoredEnchantments" -> v instanceof ListTag l && encantamientosInocuos(l);
                case "BlockEntityTag" -> v instanceof CompoundTag c && bloqueInocuo(limite, c, fondo, nodos);
                // lo que ponen las pestañas del creativo en sus objetos
                case "Fireworks" -> v instanceof CompoundTag c && soloClaves(c, "Flight") && (!c.contains("Flight") || entre(c.get("Flight"), 0, 3));
                case "instrument" -> objeto == Items.GOAT_HORN && v instanceof StringTag t && existe(BuiltInRegistries.INSTRUMENT, t.getAsString());
                case "EntityTag" -> objeto == Items.PAINTING && v instanceof CompoundTag c && c.size() == 1 && c.get("variant") instanceof StringTag t
                        && existe(BuiltInRegistries.PAINTING_VARIANT, t.getAsString());
                case "Effects" -> objeto == Items.SUSPICIOUS_STEW && v instanceof ListTag l && estofadoInocuo(l);
                case "BlockStateTag" -> objeto == Items.LIGHT && v instanceof CompoundTag c && c.size() == 1 && c.get("level") instanceof StringTag t
                        && t.getAsString().matches("[0-9]|1[0-5]");
                default -> false;
            };
            if (!vale) return false;
        }
        return true;
    }

    /**
     * Si los datos de esa pila son inocuos con la misma lista blanca de claves, sin mirar ningún límite de rango: lo usa la
     * tienda del servidor para decidir qué se puede vender. Un contenedor con algo dentro no pasa nunca.
     */
    public static boolean datosInocuos(ItemStack pila) {
        CompoundTag datos = pila.getTag();
        if (datos == null) return true;
        // con un límite vacío, cualquier objeto dentro de un contenedor hace que no pase
        return datosInocuos(new LimiteCreativo(Set.of(), Set.of()), pila.getItem(), datos, 0, new int[1]);
    }

    /** Si ese compuesto no tiene más claves que esas. */
    private static boolean soloClaves(CompoundTag c, String... claves) {
        Set<String> valen = Set.of(claves);
        for (String clave : c.getAllKeys())
            if (!valen.contains(clave)) return false;
        return true;
    }

    /** Si ese dato es un número entre esos dos. */
    private static boolean entre(Tag dato, int min, int max) {
        return dato instanceof NumericTag n && n.getAsInt() >= min && n.getAsInt() <= max;
    }

    /** Si ese id está en ese registro del juego. */
    private static boolean existe(Registry<?> registro, String id) {
        ResourceLocation r = ResourceLocation.tryParse(id);
        return r != null && registro.containsKey(r);
    }

    /** {@code display}: nombre, descripción y color, de un tamaño razonable. */
    private static boolean nombreInocuo(CompoundTag c) {
        if (!soloClaves(c, "Name", "Lore", "color")) return false;
        if (c.contains("Name") && !(c.get("Name") instanceof StringTag t && t.getAsString().length() <= MAX_NOMBRE)) return false;
        if (c.contains("color") && !(c.get("color") instanceof NumericTag)) return false;
        if (c.contains("Lore")) {
            if (!(c.get("Lore") instanceof ListTag l) || l.size() > MAX_LINEAS) return false;
            for (Tag linea : l)
                if (!(linea instanceof StringTag t && t.getAsString().length() <= MAX_NOMBRE)) return false;
        }
        return true;
    }

    /** Encantamientos que existen, cada uno con un nivel entre 1 y su máximo. */
    private static boolean encantamientosInocuos(ListTag l) {
        if (l.size() > MAX_ENCANTAMIENTOS) return false;
        for (Tag t : l) {
            if (!(t instanceof CompoundTag c) || !soloClaves(c, "id", "lvl") || !(c.get("id") instanceof StringTag id)) return false;
            ResourceLocation r = ResourceLocation.tryParse(id.getAsString());
            Enchantment e = r == null ? null : BuiltInRegistries.ENCHANTMENT.getOptional(r).orElse(null);
            if (e == null || !entre(c.get("lvl"), 1, e.getMaxLevel())) return false;
        }
        return true;
    }

    /** Los efectos que dan las flores de vanilla en un estofado sospechoso (los únicos que puede llevar uno del creativo de rango). */
    private static Set<Integer> efectosDeFlores;

    private static Set<Integer> efectosDeFlores() {
        if (efectosDeFlores == null) {
            Set<Integer> s = new java.util.HashSet<>();
            for (MobEffect e : new MobEffect[]{MobEffects.SATURATION, MobEffects.NIGHT_VISION, MobEffects.FIRE_RESISTANCE, MobEffects.BLINDNESS,
                    MobEffects.WEAKNESS, MobEffects.REGENERATION, MobEffects.JUMP, MobEffects.POISON, MobEffects.WITHER})
                s.add(MobEffect.getId(e));
            efectosDeFlores = Set.copyOf(s);
        }
        return efectosDeFlores;
    }

    /** El efecto de un estofado sospechoso: solo los de las flores de vanilla, cortos. */
    private static boolean estofadoInocuo(ListTag l) {
        if (l.size() > 4) return false;
        for (Tag t : l)
            if (!(t instanceof CompoundTag c) || !soloClaves(c, "EffectId", "EffectDuration") || !(c.get("EffectId") instanceof NumericTag id)
                    || !efectosDeFlores().contains(id.getAsInt())
                    || (c.contains("EffectDuration") && !entre(c.get("EffectDuration"), 0, MAX_ESTOFADO))) return false;
        return true;
    }

    /** {@code BlockEntityTag}: solo lo que lleva dentro un contenedor (objeto a objeto) o los dibujos de un estandarte. */
    private static boolean bloqueInocuo(LimiteCreativo limite, CompoundTag c, int fondo, int[] nodos) {
        if (!soloClaves(c, "id", "Items", "Patterns")) return false;
        if (c.contains("id") && !(c.get("id") instanceof StringTag)) return false;
        if (c.contains("Patterns")) {
            if (!(c.get("Patterns") instanceof ListTag l) || l.size() > MAX_DIBUJOS) return false;
            for (Tag t : l)
                if (!(t instanceof CompoundTag p) || !soloClaves(p, "Pattern", "Color") || !(p.get("Pattern") instanceof StringTag s && s.getAsString().length() <= 16)
                        || !entre(p.get("Color"), 0, 15)) return false;
        }
        if (c.contains("Items")) {
            if (!(c.get("Items") instanceof ListTag l) || l.size() > MAX_DENTRO) return false;
            for (Tag t : l) {
                if (++nodos[0] > MAX_NODOS) return false;
                if (!(t instanceof CompoundTag o) || !soloClaves(o, "Slot", "id", "Count", "tag") || !(o.get("id") instanceof StringTag id)
                        || !entre(o.get("Count"), 1, 64) || (o.contains("Slot") && !(o.get("Slot") instanceof NumericTag))) return false;
                ResourceLocation r = ResourceLocation.tryParse(id.getAsString());
                Item dentro = r == null ? Items.AIR : BuiltInRegistries.ITEM.getOptional(r).orElse(Items.AIR);
                if (dentro == Items.AIR || !limite.objetos().contains(id(dentro))) return false;
                if (o.contains("tag") && !(o.get("tag") instanceof CompoundTag suyos && datosInocuos(limite, dentro, suyos, fondo + 1, nodos))) return false;
            }
        }
        return true;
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
            negar(j, "panel.nova3.creativo.no_copiar");
            return false;
        }

        ItemStack antes = enInventario ? j.inventoryMenu.getSlot(ranura).getItem() : ItemStack.EMPTY;
        boolean mismo = !antes.isEmpty() && ItemStack.isSameItemSameTags(antes, pila);
        List<ItemStack> apuntes = APUNTES.computeIfAbsent(j.getUUID(), u -> new ArrayList<>());
        if (!pila.isEmpty() && !permitido(limite, pila)) {
            // no está en su lista: solo vale si ya era suyo (lo que ya había en la ranura, o lo que quitó de otra)
            int faltan = pila.getCount() - (mismo ? antes.getCount() : 0);
            if (faltan > 0 && !gastar(apuntes, pila, faltan)) {
                negar(j, NO_PERMITIDO);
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
        negar(j, NO_PERMITIDO);
        return false;
    }

    /** No se le deja: su cliente vuelve a ver lo que tiene de verdad, y se le dice por qué (cada motivo, una vez por segundo como mucho). */
    private static void negar(ServerPlayer j, String clave) {
        j.inventoryMenu.sendAllDataToRemote();
        if (j.containerMenu != j.inventoryMenu) j.containerMenu.sendAllDataToRemote();
        int ahora = j.server.getTickCount();
        Integer antes = AVISADO.computeIfAbsent(j.getUUID(), u -> new HashMap<>()).put(clave, ahora);
        if (antes != null && ahora - antes >= 0 && ahora - antes < 20) return;
        aviso.accept(j, clave);
        Nova3.LOG.info("Creativo: a {} no se le deja algo que su rango no permite ({})", j.getGameProfile().getName(), clave);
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
