package com.nova3.movil;

import com.nova3.Nova3;
import com.nova3.movil.apps.Ajustes;
import com.nova3.movil.apps.Reloj;
import com.nova3.movil.chats.Agenda;
import com.nova3.movil.chats.Chats;
import com.nova3.movil.datos.DatosMovil;
import com.nova3.movil.fotos.Fotos;
import com.nova3.movil.linterna.Linterna;
import com.nova3.movil.red.MovilRed;
import com.nova3.registro.Pestanas;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * El móvil: el objeto, su receta de tinte y lo que se manda a cada jugador al entrar. Las apps están en {@link Apps}
 * y cada una se registra por su cuenta.
 */
public final class Movil {

    private Movil() {}

    /** La "app" de la propia base, para lo que no es de ninguna app: qué apps hay activas y los datos guardados. */
    public static final String BASE = "base";

    public static MovilItem MOVIL;

    /** Lo que cada app manda a un jugador al entrar, si no quiere que se manden sin más todos sus datos guardados. */
    private static final Map<String, Consumer<ServerPlayer>> AL_ENTRAR = new HashMap<>();

    /**
     * Una app con muchos datos (chats, fotos) dice aquí qué manda al entrar: un resumen, y el resto cuando se pida.
     * Con null vuelve a lo normal: se mandan sus datos guardados enteros.
     */
    public static void alEntrar(String app, Consumer<ServerPlayer> que) {
        if (que == null) AL_ENTRAR.remove(app);
        else AL_ENTRAR.put(app, que);
    }
    public static RecipeSerializer<MovilTinteReceta> TINTE;

    public static void registrar() {
        MOVIL = Registry.register(BuiltInRegistries.ITEM, Nova3.id("movil"), new MovilItem(new Item.Properties().stacksTo(1)));
        TINTE = Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, Nova3.id("movil_tinte"),
                new SimpleCraftingRecipeSerializer<>(MovilTinteReceta::new));
        ItemGroupEvents.modifyEntriesEvent(Pestanas.PRINCIPAL).register(pestana -> pestana.accept(MOVIL));

        MovilRed.llevaMovil = Movil::tieneMovil;
        MovilRed.registrar();
        ServerPlayConnectionEvents.JOIN.register((conexion, envio, servidor) -> sincronizar(conexion.player));

        // las apps que vienen con el móvil; las demás se registran igual desde su propio sistema
        Reloj.registrar();
        Linterna.registrar();
        Ajustes.registrar();
        Agenda.registrar();
        Chats.registrar();
        Fotos.registrar();
        com.nova3.movil.llamadas.Llamadas.registrar();
    }

    /** Si el jugador lleva un móvil encima: en el inventario o en la mano secundaria. */
    public static boolean tieneMovil(Player j) {
        for (ItemStack s : j.getInventory().items)
            if (s.is(MOVIL)) return true;
        return j.getOffhandItem().is(MOVIL);
    }

    /** Manda a ese jugador todo lo que su móvil necesita saber: qué apps hay activas y sus datos guardados. */
    public static void sincronizar(ServerPlayer j) {
        List<String> activas = Apps.todas().stream().map(AppMovil::id).filter(Apps::activa).toList();
        MovilRed.enviar(j, BASE, "apps", b -> b.writeCollection(activas, FriendlyByteBuf::writeUtf));
        for (String app : activas) {
            Consumer<ServerPlayer> suya = AL_ENTRAR.get(app);
            if (suya != null) suya.accept(j);
            else enviarDatos(j, app);
        }
    }

    /** Manda a ese jugador sus datos guardados de una app (después de cambiarlos, por ejemplo). */
    public static void enviarDatos(ServerPlayer j, String app) {
        DatosMovil datos = DatosMovil.de(j.server);
        MovilRed.enviar(j, BASE, "datos", b -> {
            b.writeUtf(app);
            b.writeNbt(datos.app(j.getUUID(), app));
        });
    }
}
