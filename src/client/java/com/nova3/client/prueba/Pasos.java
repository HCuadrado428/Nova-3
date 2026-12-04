package com.nova3.client.prueba;

import com.nova3.client.movil.MovilCliente;
import com.nova3.movil.Movil;
import com.nova3.movil.MovilItem;
import com.nova3.peluches.PeluchePersonaBlock;
import com.nova3.peluches.PelucheVueloEntity;
import com.nova3.peluches.Peluches;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

import static com.nova3.client.prueba.PruebaCI.enServidor;
import static com.nova3.client.prueba.PruebaCI.paso;
import static com.nova3.client.prueba.PruebaCI.sin;

/**
 * Los pasos de la prueba en el juego, por sistemas. Cada sistema nuevo añade aquí los suyos: qué prepara y qué
 * capturas saca. Los nombres de las capturas empiezan por un número para que salgan ordenadas.
 */
final class Pasos {

    private Pasos() {}

    /** Dónde se monta el escenario: una plataforma en el aire, lejos del terreno. */
    private static final int ALTURA = 200;

    static void definir() {
        escenario();
        peluches();
        admin();
        movil();
        chats();
    }

    /** El origen del escenario: el bloque donde está de pie el jugador. */
    private static BlockPos origen(ServerPlayer sp) {
        return new BlockPos(sp.getBlockX(), ALTURA, sp.getBlockZ());
    }

    /** Coloca al jugador en el origen, mirando al norte y un poco hacia abajo. */
    private static void mirar(ServerPlayer sp, float inclinacion) {
        BlockPos o = origen(sp);
        sp.teleportTo(sp.serverLevel(), o.getX() + 0.5D, ALTURA, o.getZ() + 0.5D, 180.0F, inclinacion);
    }

    private static void escenario() {
        sin("escenario", 20, () -> enServidor(sp -> {
            ServerLevel l = sp.serverLevel();
            sp.setGameMode(GameType.CREATIVE);
            l.setDayTime(6000L);
            l.setWeatherParameters(100000, 0, false, false);
            BlockPos o = origen(sp);
            for (int x = -12; x <= 12; x++)
                for (int z = -12; z <= 12; z++) {
                    l.setBlockAndUpdate(o.offset(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState());
                    for (int y = 0; y < 6; y++) l.setBlockAndUpdate(o.offset(x, y, z), Blocks.AIR.defaultBlockState());
                }
            mirar(sp, 20.0F);
        }));
    }

    private static void peluches() {
        // delante, los siete mirando al jugador; detrás, el de Nova girado de siete maneras (una por modelo de giro)
        paso("01_peluches", 30, () -> enServidor(sp -> {
            ServerLevel l = sp.serverLevel();
            BlockPos o = origen(sp);
            for (int i = 0; i < Peluches.NOMBRES.length; i++) {
                PeluchePersonaBlock b = Peluches.BLOQUES.get(Peluches.NOMBRES[i]);
                l.setBlockAndUpdate(o.offset(i - 3, 0, -3), b.defaultBlockState().setValue(PeluchePersonaBlock.ROTACION, 8));
                l.setBlockAndUpdate(o.offset(i - 3, 0, -5), Blocks.QUARTZ_BLOCK.defaultBlockState());
                l.setBlockAndUpdate(o.offset(i - 3, 1, -5), Peluches.BLOQUES.get("nova").defaultBlockState()
                        .setValue(PeluchePersonaBlock.ROTACION, 8 + i));
            }
            mirar(sp, 22.0F);
        }));

        paso("02_peluche_gorro", 30, () -> {
            enServidor(sp -> sp.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Peluches.OBJETOS.get("kyo"))));
            Minecraft.getInstance().options.setCameraType(CameraType.THIRD_PERSON_FRONT);
        });

        paso("03_peluche_lanzado", 10, () -> {
            Minecraft.getInstance().options.setCameraType(CameraType.FIRST_PERSON);
            enServidor(sp -> {
                sp.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
                BlockPos o = origen(sp);
                // quieto en el aire, para que dé tiempo a verlo
                PelucheVueloEntity e = new PelucheVueloEntity(Peluches.VUELO, sp.serverLevel());
                e.setItem(new ItemStack(Peluches.OBJETOS.get("yayi")));
                e.setPos(o.getX() + 0.5D, ALTURA + 1.2D, o.getZ() - 1.5D);
                e.setNoGravity(true);
                sp.serverLevel().addFreshEntity(e);
                mirar(sp, 5.0F);
            });
        });

        paso("04_peluches_inventario", 20, () -> {
            enServidor(sp -> {
                sp.serverLevel().getEntitiesOfClass(PelucheVueloEntity.class, sp.getBoundingBox().inflate(16.0D))
                        .forEach(PelucheVueloEntity::discard);
                for (int i = 0; i < Peluches.NOMBRES.length; i++)
                    sp.getInventory().setItem(i, new ItemStack(Peluches.OBJETOS.get(Peluches.NOMBRES[i])));
            });
            Minecraft mc = Minecraft.getInstance();
            mc.setScreen(new InventoryScreen(mc.player));
        });

        sin("cerrar_inventario", 5, () -> Minecraft.getInstance().setScreen(null));
    }

    // ------------------------------------------------------------------ el panel de admins

    /** Los ids de los dos jugadores de mentira con los que se mira el nombre encima de la cabeza. */
    private static final java.util.UUID VECINA = java.util.UUID.nameUUIDFromBytes("nova3_vecina".getBytes()),
            FANTASMA = java.util.UUID.nameUUIDFromBytes("nova3_fantasma".getBytes());

    /** Pone delante del jugador a otro de mentira (solo existe en este cliente), mirándole. */
    private static void vecino(int id, java.util.UUID uuid, String nombre, double dx) {
        Minecraft mc = Minecraft.getInstance();
        net.minecraft.client.player.RemotePlayer otro = new net.minecraft.client.player.RemotePlayer(mc.level,
                new com.mojang.authlib.GameProfile(uuid, nombre));
        // el número de entidad no lo pone addPlayer: hay que dárselo antes (con él se retira después)
        otro.setId(id);
        otro.absMoveTo(mc.player.getX() + dx, mc.player.getY(), mc.player.getZ() - 3.5D, 0.0F, 0.0F);
        otro.setYHeadRot(0.0F);
        otro.setYBodyRot(0.0F);
        mc.level.addPlayer(id, otro);
    }

    private static void admin() {
        Minecraft mc = Minecraft.getInstance();
        // sin ser op no hay panel: el servidor no ha mandado ninguna sección y la tecla no abre nada
        sin("admin_sin_permiso", 5, () -> {
            mc.setScreen(null);
            if (com.nova3.client.admin.PanelCliente.SECCIONES.isEmpty())
                PruebaCI.comprobar("el panel se abre sin tener ninguna sección", !com.nova3.client.admin.PanelCliente.abrir());
        });
        sin("admin_op", 30, () -> enServidor(sp -> {
            sp.server.getPlayerList().op(sp.getGameProfile());
            sp.getInventory().clearContent();
            mirar(sp, 0.0F);
        }));
        sin("admin_crear_rangos", 15, () -> {
            PruebaCI.comprobar("al hacerse op el servidor no manda las secciones del panel: " + com.nova3.client.admin.PanelCliente.SECCIONES,
                    com.nova3.client.admin.PanelCliente.SECCIONES.size() >= 4);
            com.nova3.client.admin.PanelCliente.accion("rangos", "crear", b -> b.writeUtf("Admin"));
            com.nova3.client.admin.PanelCliente.accion("rangos", "crear", b -> b.writeUtf("Constructor"));
        });
        sin("admin_editar_rangos", 15, () -> {
            java.util.List<com.nova3.admin.Rango> rangos = com.nova3.client.admin.PanelCliente.RANGOS;
            PruebaCI.comprobar("los rangos creados no han vuelto del servidor: " + rangos, rangos.size() == 2);
            String admin = rangos.get(0).id(), constructor = rangos.get(1).id();
            com.nova3.client.admin.PanelCliente.accion("rangos", "editar", b -> {
                b.writeUtf(admin);
                b.writeUtf("Admin");
                b.writeUtf("[Admin]");
                b.writeVarInt(12);
                b.writeCollection(java.util.List.of("vanish", "mundo"), (bb, x) -> bb.writeUtf(x));
            });
            com.nova3.client.admin.PanelCliente.accion("rangos", "editar", b -> {
                b.writeUtf(constructor);
                b.writeUtf("Constructor");
                b.writeUtf("[Constructor]");
                b.writeVarInt(10);
                b.writeCollection(java.util.List.of("mundo"), (bb, x) -> bb.writeUtf(x));
            });
            com.nova3.client.admin.PanelCliente.accion("jugadores", "rango", b -> {
                b.writeUUID(mc.player.getUUID());
                b.writeUtf(admin);
            });
        });

        paso("50_panel_jugadores", 10, () -> {
            com.nova3.admin.Etiquetas.Etiqueta mia = com.nova3.admin.Etiquetas.CLIENTE.get(mc.player.getUUID());
            PruebaCI.comprobar("la etiqueta del rango no ha llegado al cliente: " + mia, mia != null && mia.texto().equals("[Admin]"));
            PruebaCI.comprobar("no se abre el panel", com.nova3.client.admin.PanelCliente.abrir("jugadores"));
            com.nova3.client.admin.PanelScreen panel = (com.nova3.client.admin.PanelScreen) mc.screen;
            ((com.nova3.client.admin.VistaJugadores) panel.vista()).elegir(mc.player.getUUID());
        });
        paso("51_panel_rangos", 10, () -> PruebaCI.comprobar("no se abre la sección de rangos", com.nova3.client.admin.PanelCliente.abrir("rangos")));
        paso("52_panel_rangos_otro", 10, () -> {
            com.nova3.client.admin.PanelScreen panel = (com.nova3.client.admin.PanelScreen) mc.screen;
            ((com.nova3.client.admin.VistaRangos) panel.vista()).elegir(com.nova3.client.admin.PanelCliente.RANGOS.get(1).id());
        });
        paso("53_panel_mundo", 10, () -> PruebaCI.comprobar("no se abre la sección del mundo", com.nova3.client.admin.PanelCliente.abrir("mundo")));
        // el botón de medianoche, como lo pediría un clic
        sin("admin_medianoche", 30, () -> com.nova3.client.admin.PanelCliente.accion("mundo", "hora", b -> b.writeVarInt(3)));
        paso("54_panel_mundo_de_noche", 10, () -> enServidor(sp -> {
            long hora = sp.serverLevel().getDayTime() % 24000L;
            PruebaCI.comprobar("tras pedir medianoche la hora del día es " + hora, hora >= 18000L && hora < 19000L);
        }));
        sin("admin_mediodia", 25, () -> {
            com.nova3.client.admin.PanelCliente.accion("mundo", "hora", b -> b.writeVarInt(1));
            com.nova3.client.admin.PanelCliente.accion("mundo", "clima", b -> b.writeVarInt(0));
        });

        paso("55_panel_vanish", 10, () -> PruebaCI.comprobar("no se abre la sección de vanish", com.nova3.client.admin.PanelCliente.abrir("vanish")));
        sin("admin_entrar_en_vanish", 15, () -> com.nova3.client.admin.PanelCliente.accion("vanish", "poner", b -> b.writeBoolean(true)));
        paso("56_panel_vanish_activado", 10, () -> {
            PruebaCI.comprobar("el cliente no sabe que está en vanish", com.nova3.client.admin.PanelCliente.yoEnVanish());
            enServidor(sp -> PruebaCI.comprobar("el servidor no lo tiene en vanish", com.nova3.admin.Vanish.esta(sp) && com.nova3.admin.Vanish.esta(sp.getUUID())));
        });
        // el tabulador (en un mundo de un jugador solo se enseña si hay un marcador puesto en la lista)
        paso("57_tabulador_en_vanish", 15, () -> {
            mc.setScreen(null);
            enServidor(sp -> {
                net.minecraft.world.scores.Scoreboard marcador = sp.server.getScoreboard();
                net.minecraft.world.scores.Objective o = marcador.addObjective("nova3_prueba", net.minecraft.world.scores.criteria.ObjectiveCriteria.DUMMY,
                        net.minecraft.network.chat.Component.literal("Prueba"), net.minecraft.world.scores.criteria.ObjectiveCriteria.RenderType.INTEGER);
                marcador.setDisplayObjective(0, o);
            });
            mc.options.keyPlayerList.setDown(true);
        });
        // el nombre encima de la cabeza: una jugadora con etiqueta y otro en vanish, visto por un admin (marcado)...
        paso("58_nombres_vistos_por_un_admin", 15, () -> {
            mc.options.keyPlayerList.setDown(false);
            enServidor(sp -> {
                net.minecraft.world.scores.Scoreboard marcador = sp.server.getScoreboard();
                marcador.removeObjective(marcador.getObjective("nova3_prueba"));
            });
            vecino(900001, VECINA, "Vecina", -1.3D);
            vecino(900002, FANTASMA, "Fantasma", 1.3D);
            com.nova3.admin.Etiquetas.CLIENTE.put(VECINA, new com.nova3.admin.Etiquetas.Etiqueta("[Constructor]", 10));
            com.nova3.admin.Etiquetas.CLIENTE_VANISH.add(FANTASMA);
        });
        // ...y por un jugador cualquiera: al que está en vanish se le ve, pero sin nombre
        paso("59_nombres_vistos_por_un_jugador", 15, () -> com.nova3.admin.Etiquetas.clienteVeVanish = false);

        sin("admin_recoger", 20, () -> {
            com.nova3.admin.Etiquetas.clienteVeVanish = true;
            com.nova3.admin.Etiquetas.CLIENTE.remove(VECINA);
            com.nova3.admin.Etiquetas.CLIENTE_VANISH.remove(FANTASMA);
            mc.level.removeEntity(900001, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
            mc.level.removeEntity(900002, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
            com.nova3.client.admin.PanelCliente.accion("vanish", "poner", b -> b.writeBoolean(false));
            // el mundo, como estaba para los pasos que vienen después
            enServidor(sp -> sp.serverLevel().setDayTime(6000L));
        });
        sin("admin_fin", 5, () -> {
            PruebaCI.comprobar("no sale del vanish", !com.nova3.client.admin.PanelCliente.yoEnVanish());
            PruebaCI.comprobar("los jugadores de mentira siguen en el mundo", mc.level.getEntity(900001) == null && mc.level.getEntity(900002) == null);
            enServidor(sp -> PruebaCI.comprobar("el servidor lo sigue teniendo en vanish", !com.nova3.admin.Vanish.esta(sp)));
        });
    }

    // ------------------------------------------------------------------ el móvil

    private static ItemStack movilDeColor(net.minecraft.world.item.DyeColor tinte) {
        ItemStack m = new ItemStack(Movil.MOVIL);
        if (tinte != null) m.getOrCreateTag().putInt(MovilItem.COLOR, MovilItem.colorDeTinte(tinte));
        return m;
    }

    /** Abre el móvil directamente en esa app, como si se tocara su icono en el inicio. */
    private static void abrirApp(String id) {
        MovilCliente.abrir(MovilItem.COLOR_BASE);
        com.nova3.client.movil.MovilScreen movil = (com.nova3.client.movil.MovilScreen) Minecraft.getInstance().screen;
        com.nova3.client.movil.AppCliente app = com.nova3.client.movil.AppsCliente.activas().stream()
                .filter(a -> a.app().id().equals(id)).findFirst()
                .orElseThrow(() -> new IllegalStateException("la app " + id + " no está entre las activas"));
        movil.abrir(app.abrir().get());
    }

    private static void movil() {
        // en la mano y en la barra: el modelo y los colores de la carcasa
        paso("10_movil_en_la_mano", 20, () -> enServidor(sp -> {
            sp.getInventory().clearContent();
            sp.getInventory().setItem(0, movilDeColor(null));
            sp.getInventory().setItem(1, movilDeColor(net.minecraft.world.item.DyeColor.RED));
            sp.getInventory().setItem(2, movilDeColor(net.minecraft.world.item.DyeColor.LIGHT_BLUE));
            sp.getInventory().setItem(3, movilDeColor(net.minecraft.world.item.DyeColor.WHITE));
            sp.getInventory().selected = 0;
            mirar(sp, 0.0F);
        }));

        paso("11_movil_inicio", 10, () -> {
            PruebaCI.comprobar("el servidor no ha mandado las apps activas", MovilCliente.APPS_ACTIVAS.size() >= 3);
            MovilCliente.abrir(MovilItem.COLOR_BASE);
        });

        paso("12_movil_reloj", 10, () -> abrirApp("reloj"));
        // la alarma se pide como lo haría un clic y vuelve guardada del servidor
        paso("13_movil_reloj_alarma", 15, () -> MovilCliente.accion("reloj", "alarma", b -> b.writeVarInt(7 * 60 + 30)));

        paso("14_movil_ajustes", 10, () -> {
            PruebaCI.comprobar("la alarma no ha vuelto del servidor", MovilCliente.datos("reloj").getInt("alarma") == 450);
            abrirApp("ajustes");
        });
        paso("15_movil_ajustes_fondo", 15, () -> MovilCliente.accion("ajustes", "fondo", b -> b.writeVarInt(2)));

        paso("16_movil_inicio_otro_fondo", 10, () -> {
            PruebaCI.comprobar("el fondo no ha vuelto del servidor", MovilCliente.datos("ajustes").getInt("fondo") == 2);
            MovilCliente.abrir(MovilItem.colorDeTinte(net.minecraft.world.item.DyeColor.RED));
        });

        // la linterna, de noche: primero a oscuras, luego encendida desde la app, y la app con el botón encendido
        paso("17_linterna_apagada", 30, () -> {
            Minecraft.getInstance().setScreen(null);
            enServidor(sp -> {
                sp.serverLevel().setDayTime(18000L);
                mirar(sp, 22.0F);
            });
        });
        paso("18_linterna_encendida", 30, () -> MovilCliente.accion("linterna", "poner", b -> b.writeBoolean(true)));
        paso("19_movil_linterna", 10, () -> {
            PruebaCI.comprobar("el servidor no ha dicho que la linterna está encendida", com.nova3.client.movil.apps.VistaLinterna.encendida);
            abrirApp("linterna");
        });
        sin("apagar_linterna", 15, () -> MovilCliente.accion("linterna", "poner", b -> b.writeBoolean(false)));
        sin("linterna_apagada", 5, () -> {
            PruebaCI.comprobar("la linterna no se ha apagado", !com.nova3.client.movil.apps.VistaLinterna.encendida);
            enServidor(sp -> {
                // se miran los bloques de verdad (la paleta de un chunk puede recordar un bloque que ya no está)
                long luces = BlockPos.betweenClosedStream(sp.blockPosition().offset(-16, -4, -16), sp.blockPosition().offset(16, 6, 16))
                        .filter(p -> sp.serverLevel().getBlockState(p).is(com.nova3.movil.linterna.Linterna.LUZ)).count();
                PruebaCI.comprobar("quedan " + luces + " luces de la linterna en el mundo", luces == 0);
                sp.serverLevel().setDayTime(6000L);
            });
        });

        sin("cerrar_movil", 5, () -> Minecraft.getInstance().setScreen(null));
    }

    // ------------------------------------------------------------------ agenda y chats

    /** Gente de mentira para los chats (no hay un segundo jugador en la prueba). */
    private static java.util.UUID persona(String nombre) {
        return java.util.UUID.nameUUIDFromBytes(("prueba:" + nombre).getBytes());
    }

    private static com.nova3.client.movil.MovilScreen pantallaMovil() {
        if (!(Minecraft.getInstance().screen instanceof com.nova3.client.movil.MovilScreen m))
            throw new IllegalStateException("el móvil no está abierto");
        return m;
    }

    /** Abre el móvil directamente en esa vista. */
    private static void abrirVista(com.nova3.client.movil.Vista v) {
        MovilCliente.abrir(MovilItem.COLOR_BASE);
        pantallaMovil().abrir(v);
    }

    /** El número de mi chat con ese nombre (el de la otra persona, o el del grupo). */
    private static int chatLlamado(String nombre) {
        return com.nova3.client.movil.chats.ChatsCliente.CHATS.values().stream().filter(r -> r.nombre().equals(nombre))
                .findFirst().orElseThrow(() -> new IllegalStateException("no tengo ningún chat llamado " + nombre)).id();
    }

    private static void teclear(String texto) {
        for (char c : texto.toCharArray()) pantallaMovil().charTyped(c, 0);
    }

    private static void chats() {
        final int w = com.nova3.client.movil.Vista.W, h = com.nova3.client.movil.Vista.H,
                arriba = com.nova3.client.movil.Vista.ARRIBA, abajo = com.nova3.client.movil.Vista.ABAJO;

        // conversaciones preparadas en el servidor: Ana está conectada (jugadora de mentira), los demás se fueron con
        // el móvil encima, y Eva lo ha perdido
        sin("chats_preparar", 115, () -> enServidor(sp -> {
            net.minecraft.server.MinecraftServer s = sp.server;
            com.nova3.movil.chats.DatosChats d = com.nova3.movil.chats.DatosChats.de(s);
            java.util.UUID yo = sp.getUUID(), ana = persona("Ana"), beto = persona("Beto"), carla = persona("Carla"),
                    largo = persona("NombreLarguisimo"), eva = persona("Eva");
            String miNombre = sp.getGameProfile().getName();
            ServerPlayer anaConectada = net.fabricmc.fabric.api.entity.FakePlayer.get(sp.serverLevel(), new com.mojang.authlib.GameProfile(ana, "Ana"));
            anaConectada.getInventory().setItem(0, new ItemStack(Movil.MOVIL));
            com.nova3.movil.chats.Agenda.revisar(anaConectada);
            com.nova3.movil.chats.Agenda.revisar(sp);
            for (String n : new String[]{"Beto", "Carla", "NombreLarguisimo", "Eva"}) d.recordar(persona(n), n, true);

            com.nova3.movil.chats.Chat conAna = d.nuevoPrivado(yo, ana);
            String[] frases = {"¿Has visto la cueva nueva?", "Sí, está llena de hierro", "Yo llevo los picos",
                    "Vale", "Esta frase es bastante más larga para ver cómo se parte en varias líneas dentro de la burbuja sin salirse",
                    "jajaja", "Palabralarguisimasinespaciosparaverquepasacuandonocabeenunalinea", "¿A qué hora quedamos?"};
            for (int i = 1; i <= 60; i++) {
                boolean mio = i % 3 == 0;
                com.nova3.movil.chats.Chats.escribir(s, conAna, mio ? yo : ana, mio ? miNombre : "Ana", i + ". " + frases[i % frases.length], null);
            }
            com.nova3.movil.chats.Chats.escribir(s, conAna, ana, "Ana", "Te espero en la entrada", null);
            com.nova3.movil.chats.Chats.escribir(s, conAna, ana, "Ana", "No tardes", null);

            com.nova3.movil.chats.Chat conBeto = d.nuevoPrivado(beto, yo);
            for (String t : new String[]{"Oye", "¿Me prestas tu pico de diamante?", "Te lo devuelvo mañana, de verdad de la buena, palabra"})
                com.nova3.movil.chats.Chats.escribir(s, conBeto, beto, "Beto", t, null);

            com.nova3.movil.chats.Chat grupo = d.nuevoGrupo("Los de la mina", yo);
            for (java.util.UUID quien : new java.util.UUID[]{ana, beto, carla, largo}) d.meter(grupo, quien);
            com.nova3.movil.chats.Chats.escribir(s, grupo, yo, miNombre, "Mañana bajamos a por diamantes", null);
            com.nova3.movil.chats.Chats.escribir(s, grupo, ana, "Ana", "¡Me apunto!", null);
            com.nova3.movil.chats.Chats.escribir(s, grupo, beto, "Beto", "Yo llevo comida y antorchas para todos, que la última vez nos quedamos a oscuras", null);
            com.nova3.movil.chats.Chats.escribir(s, grupo, largo, "NombreLarguisimo", "Yo no puedo", null);
            com.nova3.movil.chats.Chats.escribir(s, grupo, carla, "Carla", "¿A qué hora?", null);
            com.nova3.movil.chats.Chats.escribir(s, grupo, carla, "Carla", "Que yo ceno pronto", null);

            com.nova3.movil.chats.Chat conEva = d.nuevoPrivado(yo, eva);
            com.nova3.movil.chats.Chats.escribir(s, conEva, eva, "Eva", "Se me ha caído el móvil a la lava", null);
            com.nova3.movil.chats.Chats.escribir(s, conEva, yo, miNombre, "¿Y cómo me escribes entonces?", null);
            d.recordar(eva, "Eva", false);

            com.nova3.movil.chats.Chat conLargo = d.nuevoPrivado(largo, yo);
            com.nova3.movil.chats.Chats.escribir(s, conLargo, yo, miNombre, "Un mensaje larguísimo que en la lista de chats tiene que salir cortado con sus puntos suspensivos", null);
            // la lista entera otra vez, como al entrar
            com.nova3.movil.chats.Chats.alEntrar(sp);
        }));

        paso("30_chats_inicio_avisos", 10, () -> {
            var c = com.nova3.client.movil.chats.ChatsCliente.CHATS;
            PruebaCI.comprobar("deberían haber llegado 5 chats y han llegado " + c.size(), c.size() == 5);
            PruebaCI.comprobar("los mensajes sin leer deberían ser 10 y son " + com.nova3.client.movil.chats.ChatsCliente.sinLeer(),
                    com.nova3.client.movil.chats.ChatsCliente.sinLeer() == 10);
            PruebaCI.comprobar("al entrar han llegado mensajes sin pedirlos",
                    com.nova3.client.movil.chats.ChatsCliente.conversacion(chatLlamado("Ana")).mensajes.isEmpty());
            MovilCliente.abrir(MovilItem.COLOR_BASE);
        });
        paso("31_chats_lista", 10, () -> abrirApp("chats"));
        paso("32_chats_chat", 25, () -> abrirVista(new com.nova3.client.movil.chats.VistaChat(chatLlamado("Ana"))));
        paso("33_chats_escribiendo", 8, () -> {
            var conv = com.nova3.client.movil.chats.ChatsCliente.conversacion(chatLlamado("Ana"));
            PruebaCI.comprobar("la primera página debería traer " + com.nova3.movil.chats.Chats.POR_PAGINA + " mensajes y trae " + conv.mensajes.size(),
                    conv.mensajes.size() == com.nova3.movil.chats.Chats.POR_PAGINA && conv.hayMas);
            teclear("Voy para allá, ¿llevo antorchas o tienes tú? b");
        });
        paso("34_chats_enviado", 20, () -> {
            PruebaCI.comprobar("escribir una «b» ha cerrado el móvil", Minecraft.getInstance().screen instanceof com.nova3.client.movil.MovilScreen);
            pantallaMovil().keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_B, 0, 0);
            PruebaCI.comprobar("la tecla del móvil lo cierra mientras se escribe", Minecraft.getInstance().screen instanceof com.nova3.client.movil.MovilScreen);
            pantallaMovil().keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE, 0, 0);
            pantallaMovil().keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE, 0, 0);
            pantallaMovil().keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, 0, 0);
        });
        paso("35_chats_arriba", 8, () -> {
            var conv = com.nova3.client.movil.chats.ChatsCliente.conversacion(chatLlamado("Ana"));
            PruebaCI.comprobar("mi mensaje no ha vuelto del servidor", conv.mensajes.lastEntry().getValue().texto().equals("Voy para allá, ¿llevo antorchas o tienes tú?"));
            PruebaCI.comprobar("el chat sigue con mensajes sin leer después de abrirlo",
                    com.nova3.client.movil.chats.ChatsCliente.CHATS.get(chatLlamado("Ana")).sinLeer() == 0);
            pantallaMovil().vista().rueda(60, 100, 500);
        });
        paso("36_chats_anteriores", 25, () -> pantallaMovil().vista().clic(w / 2.0, arriba + 9, 0));
        paso("37_chats_grupo", 25, () -> {
            var conv = com.nova3.client.movil.chats.ChatsCliente.conversacion(chatLlamado("Ana"));
            PruebaCI.comprobar("con la segunda página debería haber 51 mensajes y hay " + conv.mensajes.size(), conv.mensajes.size() == 51 && conv.hayMas);
            abrirVista(new com.nova3.client.movil.chats.VistaChat(chatLlamado("Los de la mina")));
        });
        paso("38_chats_grupo_gente", 20, () -> pantallaMovil().vista().clicCabecera());
        paso("39_chats_sin_movil", 20, () -> {
            PruebaCI.comprobar("no ha llegado la gente del grupo", com.nova3.client.movil.chats.ChatsCliente.miembros.size() == 5);
            abrirVista(new com.nova3.client.movil.chats.VistaChat(chatLlamado("Eva")));
        });
        paso("40_agenda", 20, () -> {
            teclear("hola");
            pantallaMovil().keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, 0, 0);
            abrirApp("agenda");
        });
        paso("41_chats_nuevo_chat", 20, () -> {
            var agenda = com.nova3.client.movil.chats.ChatsCliente.agenda;
            PruebaCI.comprobar("en la agenda deberían salir 4 y salen " + agenda.size(), agenda.size() == 4);
            PruebaCI.comprobar("Ana debería salir la primera y conectada", agenda.get(0).nombre().equals("Ana") && agenda.get(0).conectado());
            PruebaCI.comprobar("sale alguien sin móvil", agenda.stream().noneMatch(c -> c.nombre().equals("Eva")));
            abrirApp("chats");
            pantallaMovil().vista().clicCabecera();
        });
        paso("42_chats_nuevo_grupo", 10, () -> {
            // la primera fila es «Nuevo grupo»
            pantallaMovil().vista().clic(60, arriba + 10, 0);
            teclear("Excursión al Nether");
        });
        paso("43_chats_grupo_elegidos", 10, () -> {
            pantallaMovil().vista().clic(60, arriba + 39 + 12, 0);
            pantallaMovil().vista().clic(60, arriba + 39 + 24 + 12, 0);
        });
        paso("44_chats_grupo_creado", 25, () -> pantallaMovil().vista().clic(w / 2.0, h - abajo - 12, 0));
        paso("45_chats_aviso", 25, () -> {
            PruebaCI.comprobar("no se ha escrito a quien no lleva móvil... o sí",
                    com.nova3.client.movil.chats.ChatsCliente.CHATS.get(chatLlamado("Eva")).ultimoTexto().startsWith("¿Y cómo"));
            PruebaCI.comprobar("al crear el grupo no se abre su chat", pantallaMovil().vista() instanceof com.nova3.client.movil.chats.VistaChat v
                    && v.chat == chatLlamado("Excursión al Nether"));
            PruebaCI.comprobar("el grupo nuevo debería tener 3 personas",
                    com.nova3.client.movil.chats.ChatsCliente.CHATS.get(chatLlamado("Excursión al Nether")).miembros() == 3);
            Minecraft.getInstance().setScreen(null);
            enServidor(sp -> {
                com.nova3.movil.chats.DatosChats d = com.nova3.movil.chats.DatosChats.de(sp.server);
                com.nova3.movil.chats.Chats.escribir(sp.server, d.privado(sp.getUUID(), persona("Beto")), persona("Beto"), "Beto",
                        "¿Entonces me lo prestas o no? Que tengo la mina a medias", null);
            });
        });
        paso("46_chats_lista_al_final", 10, () -> {
            PruebaCI.comprobar("no ha salido el aviso de mensaje nuevo", com.nova3.client.movil.chats.AvisoChat.visible());
            abrirApp("chats");
        });
        sin("cerrar_chats", 5, () -> Minecraft.getInstance().setScreen(null));
    }
}
