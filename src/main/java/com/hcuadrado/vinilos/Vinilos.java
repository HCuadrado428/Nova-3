package com.hcuadrado.vinilos;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.object.builder.v1.block.FabricBlockSettings;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroup;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.tag.EntityTypeTags;
import net.minecraft.server.command.CommandManager;
import net.minecraft.sound.SoundEvent;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.Rarity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameRules;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.List;

public class Vinilos implements ModInitializer {
    public static final String ID = "vinilos";
    public static final Logger LOG = LoggerFactory.getLogger(ID);

    public static final Block TOCADISCOS = new TocadiscosBlock(FabricBlockSettings.copyOf(Blocks.JUKEBOX).nonOpaque());
    public static final Item VINILO = new ViniloItem(new Item.Settings().maxCount(1).rarity(Rarity.RARE));
    public static final BlockEntityType<TocadiscosBlockEntity> TOCADISCOS_BE =
            FabricBlockEntityTypeBuilder.create(TocadiscosBlockEntity::new, TOCADISCOS).build();
    public static final SoundEvent SONIDO = SoundEvent.of(id("vinilo"));

    /** Cliente → servidor: un botón de la pantalla del tocadiscos. */
    public static final Identifier PAQUETE_ACCION = id("accion");
    /** Servidor → cliente: abrir la pantalla del tocadiscos. */
    public static final Identifier PAQUETE_ABRIR = id("abrir");

    public static Configuracion config = new Configuracion();

    public static Identifier id(String ruta) {
        return new Identifier(ID, ruta);
    }

    public static Path carpeta() {
        return FabricLoader.getInstance().getGameDir().resolve("vinilos");
    }

    @Override
    public void onInitialize() {
        Biblioteca.cargar(carpeta());
        config = Configuracion.cargar(FabricLoader.getInstance().getConfigDir().resolve("vinilos.json"));

        Registry.register(Registries.BLOCK, id("tocadiscos"), TOCADISCOS);
        Registry.register(Registries.ITEM, id("tocadiscos"), new BlockItem(TOCADISCOS, new Item.Settings()));
        Registry.register(Registries.ITEM, id("vinilo"), VINILO);
        Registry.register(Registries.BLOCK_ENTITY_TYPE, id("tocadiscos"), TOCADISCOS_BE);
        Registry.register(Registries.SOUND_EVENT, id("vinilo"), SONIDO);
        ItemGroup grupo = FabricItemGroup.builder()
                .displayName(Text.translatable("itemGroup.vinilos"))
                .icon(() -> new ItemStack(TOCADISCOS))
                .entries((contexto, entradas) -> {
                    entradas.add(TOCADISCOS);
                    for (Album a : Biblioteca.todos()) entradas.add(ViniloItem.de(a));
                })
                .build();
        Registry.register(Registries.ITEM_GROUP, id("vinilos"), grupo);

        ServerLivingEntityEvents.AFTER_DEATH.register(Vinilos::alMorir);

        ServerPlayNetworking.registerGlobalReceiver(PAQUETE_ACCION, (server, jugador, handler, buf, respuesta) -> {
            BlockPos pos = buf.readBlockPos();
            Accion accion = buf.readEnumConstant(Accion.class);
            int cancion = buf.readVarInt();
            server.execute(() -> {
                if (jugador.squaredDistanceTo(pos.toCenterPos()) > 64) return;
                if (jugador.getWorld().getBlockEntity(pos) instanceof TocadiscosBlockEntity t) {
                    t.accion(accion, cancion, jugador);
                }
            });
        });

        CommandRegistrationCallback.EVENT.register((dispatcher, acceso, entorno) -> dispatcher.register(
                CommandManager.literal("vinilos").then(CommandManager.literal("recargar").executes(c -> {
                    Biblioteca.cargar(carpeta());
                    config = Configuracion.cargar(FabricLoader.getInstance().getConfigDir().resolve("vinilos.json"));
                    int canciones = Biblioteca.todos().stream().mapToInt(Album::conAudio).sum();
                    c.getSource().sendFeedback(() -> Text.translatable("vinilos.recargado",
                            Biblioteca.todos().size(), canciones), false);
                    return Biblioteca.todos().size();
                }))));
    }

    private static void alMorir(LivingEntity muerto, DamageSource causa) {
        if (!(muerto instanceof CreeperEntity)) return;
        if (!muerto.getWorld().getGameRules().getBoolean(GameRules.DO_MOB_LOOT)) return;
        Entity asesino = causa.getAttacker();
        double probabilidad;
        if (asesino instanceof PlayerEntity) probabilidad = config.creeper_matado_por_jugador;
        else if (asesino != null && asesino.getType().isIn(EntityTypeTags.SKELETONS)) probabilidad = config.creeper_matado_por_esqueleto;
        else return;
        List<Album> discos = List.copyOf(Biblioteca.todos());
        if (discos.isEmpty() || muerto.getRandom().nextDouble() >= probabilidad) return;
        muerto.dropStack(ViniloItem.de(discos.get(muerto.getRandom().nextInt(discos.size()))));
    }
}
