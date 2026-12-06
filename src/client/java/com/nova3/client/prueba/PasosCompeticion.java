package com.nova3.client.prueba;

import com.mojang.authlib.GameProfile;
import com.nova3.admin.eventos.carrera.Busqueda;
import com.nova3.admin.eventos.carrera.Carrera;
import com.nova3.admin.eventos.carrera.Competicion;
import com.nova3.admin.eventos.carrera.DatosCompeticion;
import com.nova3.client.admin.PanelCliente;
import com.nova3.config.Config;
import com.nova3.client.admin.PanelScreen;
import com.nova3.client.admin.eventos.VistaEventos;
import com.nova3.client.admin.eventos.carrera.VistaBusqueda;
import com.nova3.client.admin.eventos.carrera.VistaCarrera;
import io.netty.buffer.Unpooled;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;
import java.util.function.Predicate;

import static com.nova3.client.prueba.PruebaCI.enServidor;
import static com.nova3.client.prueba.PruebaCI.paso;
import static com.nova3.client.prueba.PruebaCI.sin;

/**
 * Los pasos de la búsqueda del tesoro y la carrera, capturas 300 a 329. Van en su propia clase y se llaman desde
 * {@link Pasos#definir()}. Lo prepara y lo lanza un organizador de mentira (quien lanza o pone los cofres no juega),
 * para que el jugador de la prueba participe: encuentra un cofre y corre la carrera.
 */
final class PasosCompeticion {

    private PasosCompeticion() {}

    private static final int ALTURA = 200;
    private static BlockPos origen;
    private static BlockPos cofreCerca;

    private static ServerPlayer organizador(ServerPlayer sp) {
        return FakePlayer.get(sp.serverLevel(), new GameProfile(UUID.nameUUIDFromBytes("prueba:Organizador".getBytes()), "Organizador"));
    }

    /** El organizador va a ese sitio (respecto al origen) y mira al cielo. */
    private static ServerPlayer organizadorEn(ServerPlayer sp, int dx, int dz) {
        ServerPlayer o = organizador(sp);
        o.setPos(origen.getX() + dx + 0.5D, ALTURA, origen.getZ() + dz + 0.5D);
        o.setXRot(-90.0F);
        return o;
    }

    private static void mirar(ServerPlayer sp, float inclinacion) {
        sp.teleportTo(sp.serverLevel(), origen.getX() + 0.5D, ALTURA, origen.getZ() + 0.5D, 180.0F, inclinacion);
    }

    private static FriendlyByteBuf lanzar(int minutos, boolean opcion, String objeto, int cantidad, long dinero) {
        FriendlyByteBuf b = new FriendlyByteBuf(Unpooled.buffer());
        b.writeVarInt(minutos);
        b.writeUtf(objeto);
        b.writeVarInt(cantidad);
        b.writeVarLong(dinero);
        for (int i = 0; i < 2; i++) {
            b.writeUtf("");
            b.writeVarInt(0);
            b.writeVarLong(0);
        }
        b.writeBoolean(opcion);
        return b;
    }

    private static VistaEventos eventos() {
        PruebaCI.comprobar("no se abre la sección de eventos", PanelCliente.abrir("eventos"));
        return (VistaEventos) ((PanelScreen) Minecraft.getInstance().screen).vista();
    }

    /**
     * Un paso del jugador por el servidor, sin teletransporte que cuente: unos pocos bloques, mirando hacia donde va. Va
     * por la conexión (como cuando el servidor corrige una posición), no por {@code teleportTo}, que el evento ve como
     * teletransporte.
     */
    private static void andar(double dx, double dz) {
        enServidor(sp -> {
            float giro = (float) (Math.toDegrees(Math.atan2(-dx, dz)));
            sp.connection.teleport(sp.getX() + dx, sp.getY(), sp.getZ() + dz, giro, 5.0F);
        });
    }

    static void definir() {
        Minecraft mc = Minecraft.getInstance();
        sin("competir_preparar", 20, () -> {
            mc.setScreen(null);
            enServidor(sp -> {
                origen = new BlockPos(sp.getBlockX(), ALTURA, sp.getBlockZ());
                ServerLevel l = sp.serverLevel();
                for (int x = -12; x <= 12; x++)
                    for (int z = -14; z <= 12; z++) {
                        l.setBlockAndUpdate(origen.offset(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState());
                        for (int y = 0; y < 6; y++) l.setBlockAndUpdate(origen.offset(x, y, z), Blocks.AIR.defaultBlockState());
                    }
                // las flores de pasos anteriores que se han caído al quitar la hierba: fuera, que no se recojan por el camino
                for (net.minecraft.world.entity.item.ItemEntity e : l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                        new net.minecraft.world.phys.AABB(origen).inflate(24.0D))) e.discard();
                Busqueda.EVENTO.alCerrar(sp.server);
                Carrera.EVENTO.alCerrar(sp.server);
                DatosCompeticion.de(sp.server).vaciar();
                // aquí solo juega el jugador de la prueba: que haya premio igual
                Config.SERVIDOR.fijar("eventos.competir.min_participantes_premio", "1");
                sp.setGameMode(GameType.CREATIVE);
                sp.getInventory().clearContent();
                mirar(sp, 20.0F);
            });
        });

        // ---- búsqueda del tesoro
        paso("300_busqueda_vacia", 15, () -> eventos().elegir(Busqueda.ID));
        sin("busqueda_cofres", 25, () -> enServidor(sp -> {
            PruebaCI.comprobar("no se pone el primer cofre", Busqueda.EVENTO.poner(organizadorEn(sp, 0, -3)) == null);
            PruebaCI.comprobar("no se pone el segundo cofre", Busqueda.EVENTO.poner(organizadorEn(sp, 5, -9)) == null);
            cofreCerca = origen.offset(0, 0, -3);
            // hasta el «¡Ya!» solo se apunta el sitio
            PruebaCI.comprobar("el cofre está en el mundo antes de la búsqueda", sp.serverLevel().getBlockState(cofreCerca).isAir()
                    && DatosCompeticion.de(sp.server).cofre(new DatosCompeticion.Sitio(sp.serverLevel().dimension(), cofreCerca)) != null);
        }));
        paso("301_busqueda_cofres", 15, () -> {
            PruebaCI.comprobar("el panel no ve los dos cofres", VistaBusqueda.ESTADO.marcas.size() == 2);
            eventos().elegir(Busqueda.ID);
        });
        paso("302_busqueda_premios", 15, () -> {
            VistaBusqueda v = (VistaBusqueda) eventos().elegir(Busqueda.ID);
            v.premio(0, "minecraft:diamond", 3, 250);
            v.premio(1, "minecraft:gold_ingot", 5, 0);
            v.premio(2, "", 0, 50);
            v.pestana(1);
        });
        sin("busqueda_lanzar", 2, () -> {
            VistaBusqueda v = (VistaBusqueda) ((VistaEventos) ((PanelScreen) mc.screen).vista()).elegir(Busqueda.ID);
            v.pestana(0);
            mc.setScreen(null);
            enServidor(sp -> {
                sp.setGameMode(GameType.SURVIVAL);
                mirar(sp, 20.0F);
                // el jugador de la prueba es op (y los ops no juegan a la búsqueda): aquí, por esta vez, sí
                Predicate<ServerPlayer> antes = Busqueda.veLosCofres;
                Busqueda.veLosCofres = j -> false;
                String mal;
                try {
                    // el organizador no es op: premio en objetos, sin dinero
                    mal = Busqueda.EVENTO.lanzar(organizador(sp), lanzar(5, true, "minecraft:diamond", 3, 0));
                } finally {
                    Busqueda.veLosCofres = antes;
                }
                PruebaCI.comprobar("no se lanza la búsqueda: " + mal, mal == null && Busqueda.EVENTO.participa(sp.getUUID()));
            });
        });
        paso("303_busqueda_titulo", 15, () -> {});
        paso("304_busqueda_cuenta", 45, () -> {});
        paso("305_busqueda_panel_en_marcha", 45, () -> eventos().elegir(Busqueda.ID));
        // se abre de verdad (el uso del bloque), al alcance de la mano
        paso("306_busqueda_encontrado", 12, () -> {
            mc.setScreen(null);
            enServidor(sp -> {
                PruebaCI.comprobar("la búsqueda no está en marcha", Busqueda.EVENTO.fase() == Competicion.Fase.MARCHA);
                PruebaCI.comprobar("el cofre no aparece al «¡Ya!»", sp.serverLevel().getBlockState(cofreCerca).getBlock() == com.nova3.admin.eventos.carrera.Competiciones.COFRE);
                ServerLevel l = sp.serverLevel();
                l.getBlockState(cofreCerca).use(l, sp, InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(cofreCerca), Direction.SOUTH, cofreCerca, false));
                PruebaCI.comprobar("el jugador no encuentra el cofre", Busqueda.EVENTO.haEncontrado(sp.getUUID()));
                PruebaCI.comprobar("no le llega el premio", sp.getInventory().countItem(Items.DIAMOND) == 3);
            });
        });
        paso("307_busqueda_fin", 40, () -> enServidor(sp -> PruebaCI.comprobar("la búsqueda no se acaba",
                !Busqueda.EVENTO.enMarcha() && Busqueda.EVENTO.podio().size() == 1)));

        // ---- carrera: salida donde está el jugador, un punto a la izquierda y la meta a la derecha, al fondo
        sin("carrera_recorrido", 25, () -> enServidor(sp -> {
            sp.getInventory().clearContent();
            Busqueda.EVENTO.quitar(organizador(sp), true);
            mirar(sp, 0.0F);
            PruebaCI.comprobar("no se marca la salida", Carrera.EVENTO.marcar(organizadorEn(sp, 0, 0), Competicion.SALIDA) == null);
            PruebaCI.comprobar("no se marca el punto", Carrera.EVENTO.marcar(organizadorEn(sp, -6, -8), Competicion.PUNTO) == null);
            PruebaCI.comprobar("no se marca la meta", Carrera.EVENTO.marcar(organizadorEn(sp, 6, -12), Competicion.META) == null);
        }));
        paso("310_carrera_recorrido", 15, () -> eventos().elegir(Carrera.ID));
        sin("carrera_lanzar", 2, () -> {
            mc.setScreen(null);
            enServidor(sp -> {
                String mal = Carrera.EVENTO.lanzar(organizador(sp), lanzar(5, true, "minecraft:emerald", 2, 0));
                PruebaCI.comprobar("no se lanza la carrera: " + mal, mal == null && Carrera.EVENTO.participa(sp.getUUID()));
            });
        });
        paso("311_carrera_titulo", 20, () -> {});
        paso("312_carrera_marcadores", 85, () -> {});
        sin("carrera_ya", 2, () -> enServidor(sp -> PruebaCI.comprobar("la carrera no ha empezado", Carrera.EVENTO.fase() == Competicion.Fase.MARCHA)));
        // al punto (-6, -8) en tres pasos y a la meta (6, -12) en cuatro
        for (int i = 0; i < 3; i++) sin("carrera_paso_" + i, 3, () -> andar(-2.0D, -8.0D / 3.0D));
        paso("313_carrera_punto", 8, () -> enServidor(sp -> {
            PruebaCI.comprobar("no cuenta el punto", Carrera.EVENTO.progreso(sp.getUUID()) == 2);
            // se gira hacia la meta (sin moverse), para que se vea su haz
            double dx = origen.getX() + 6.5D - sp.getX(), dz = origen.getZ() - 11.5D - sp.getZ();
            sp.connection.teleport(sp.getX(), sp.getY(), sp.getZ(), (float) Math.toDegrees(Math.atan2(-dx, dz)), 0.0F);
        }));
        for (int i = 0; i < 4; i++) sin("carrera_meta_" + i, 3, () -> andar(3.0D, -1.0D));
        paso("314_carrera_ganador", 12, () -> enServidor(sp -> PruebaCI.comprobar("no gana la carrera",
                Carrera.EVENTO.podio().size() == 1 && sp.getInventory().countItem(Items.EMERALD) == 2)));
        paso("315_carrera_resumen", 25, () -> mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON));
        paso("316_carrera_panel_espera", 10, () -> {
            enServidor(sp -> PruebaCI.comprobar("la carrera no se acaba", !Carrera.EVENTO.enMarcha()));
            eventos().elegir(Carrera.ID);
        });
        sin("competir_limpiar", 5, () -> {
            mc.setScreen(null);
            enServidor(sp -> {
                Carrera.EVENTO.borrar(organizador(sp));
                Busqueda.EVENTO.alCerrar(sp.server);
                Carrera.EVENTO.alCerrar(sp.server);
                Config.SERVIDOR.fijar("eventos.competir.min_participantes_premio", "3");
                sp.getInventory().clearContent();
                sp.setGameMode(GameType.CREATIVE);
                mirar(sp, 20.0F);
            });
        });
    }
}
