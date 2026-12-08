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
        admins2();
        panelVanilla();
        movil();
        chats();
        banco();
        camara();
        selfie();
        paloSelfie();
        minegram();
        mapa();
        mapaRevision();
        PasosModeracion.definir();
        PasosCompeticion.definir();
        videos();
        PasosModeracion.videos();
        PasosPociones.definir();
        PasosLlamadas.definir();
        PasosReportes.definir();
        PasosJunta.definir();
        PasosPociones3.definir();
        PasosPociones2.definir();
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

    // ------------------------------------------------------------------ el panel con los widgets del juego

    /** Pulsa el botón del juego (de la pantalla abierta) que tenga ese texto, como lo haría un clic. */
    private static void pulsar(String clave) {
        String texto = net.minecraft.network.chat.Component.translatable(clave).getString();
        for (net.minecraft.client.gui.components.events.GuiEventListener l : Minecraft.getInstance().screen.children())
            if (l instanceof net.minecraft.client.gui.components.AbstractButton b && b.active && b.getMessage().getString().equals(texto)) {
                b.onPress();
                return;
            }
        PruebaCI.comprobar("no hay un botón «" + texto + "» que se pueda pulsar", false);
    }

    /** Cambia la escala de la interfaz (0: automática) como lo hacen las opciones de vídeo. */
    private static void escala(int cual) {
        Minecraft mc = Minecraft.getInstance();
        mc.options.guiScale().set(cual);
        mc.resizeDisplay();
    }

    private static int escalaAntes;

    private static void panelVanilla() {
        Minecraft mc = Minecraft.getInstance();
        sin("panel_abrir", 5, () -> PruebaCI.comprobar("no se abre el panel", com.nova3.client.admin.PanelCliente.abrir("jugadores")));
        // la fila de secciones de arriba son botones: se pulsa «Rangos»
        paso("190_panel_pestana_pulsada", 10, () -> {
            pulsar("panel.nova3.seccion.rangos");
            PruebaCI.comprobar("el botón de la sección no cambia a Rangos",
                    ((com.nova3.client.admin.PanelScreen) mc.screen).vista() instanceof com.nova3.client.admin.VistaRangos);
        });
        // se escribe en la caja del nombre: «Guardar» se enciende
        paso("191_rangos_escribiendo", 10, () -> {
            net.minecraft.client.gui.components.EditBox caja = null;
            for (net.minecraft.client.gui.components.events.GuiEventListener l : mc.screen.children())
                if (l instanceof net.minecraft.client.gui.components.EditBox e && caja == null) caja = e;
            PruebaCI.comprobar("la pestaña Rango no tiene caja para el nombre", caja != null);
            ((com.nova3.client.admin.PanelScreen) mc.screen).setFocused(caja);
            caja.setValue("Administración");
        });
        // borrar pide confirmación con la pantalla del juego; «No» vuelve al panel sin borrar nada
        paso("192_rangos_confirmar_borrar", 10, () -> {
            pulsar("panel.nova3.rangos.borrar");
            PruebaCI.comprobar("borrar no pide confirmación", mc.screen instanceof net.minecraft.client.gui.screens.ConfirmScreen);
        });
        sin("panel_no_borrar", 10, () -> pulsar("gui.no"));
        sin("panel_sigue", 5, () -> {
            PruebaCI.comprobar("«No» no vuelve al panel", mc.screen instanceof com.nova3.client.admin.PanelScreen);
            PruebaCI.comprobar("«No» ha borrado el rango", com.nova3.client.admin.PanelCliente.RANGOS.size() == 2);
            mc.setScreen(null);
        });

        // con más sitio (escala 2) y con la escala 3 puesta a mano (la automática a 1280×720)
        sin("panel_escala_2", 10, () -> {
            escalaAntes = mc.options.guiScale().get();
            escala(2);
        });
        paso("193_escala2_jugadores", 10, () -> {
            PruebaCI.comprobar("no se abre el panel", com.nova3.client.admin.PanelCliente.abrir("jugadores"));
            ((com.nova3.client.admin.VistaJugadores) ((com.nova3.client.admin.PanelScreen) mc.screen).vista()).elegir(mc.player.getUUID());
        });
        paso("194_escala2_rangos_permisos", 15, () -> {
            PruebaCI.comprobar("no se abre la sección de rangos", com.nova3.client.admin.PanelCliente.abrir("rangos"));
            vistaRangos().elegir(rangoLlamado("Constructor"));
            vistaRangos().pestana(com.nova3.client.admin.VistaRangos.PERMISOS);
        });
        paso("195_escala2_creativo_objetos", 10, () -> {
            PruebaCI.comprobar("el servidor no ha mandado el creativo del rango", vistaRangos().creativoListo());
            vistaRangos().abrirSelector(vistaRangos().pestanaCreativo("minecraft:building_blocks"));
        });
        paso("196_escala2_eventos_cuenta", 10, () -> vistaEventos().elegir("cuenta"));
        sin("panel_escala_3", 10, () -> {
            mc.setScreen(null);
            escala(3);
        });
        paso("197_escala3_mundo", 10, () -> PruebaCI.comprobar("no se abre la sección del mundo", com.nova3.client.admin.PanelCliente.abrir("mundo")));
        paso("198_escala3_rangos", 10, () -> {
            PruebaCI.comprobar("no se abre la sección de rangos", com.nova3.client.admin.PanelCliente.abrir("rangos"));
            vistaRangos().elegir(rangoLlamado("Constructor"));
            vistaRangos().pestana(com.nova3.client.admin.VistaRangos.MIEMBROS);
        });
        sin("panel_escala_fin", 10, () -> {
            mc.setScreen(null);
            escala(escalaAntes);
        });
    }

    // ------------------------------------------------------------------ admins 2: creativo por rango, eventos y minimapas

    /** Quién es op de verdad, mientras la prueba hace de jugador sin permisos. */
    private static java.util.function.Predicate<ServerPlayer> esOpDeVerdad;

    private static String rangoLlamado(String nombre) {
        for (com.nova3.admin.Rango r : com.nova3.client.admin.PanelCliente.RANGOS)
            if (r.nombre().equals(nombre)) return r.id();
        throw new IllegalStateException("no existe el rango " + nombre);
    }

    private static com.nova3.client.admin.VistaRangos vistaRangos() {
        return (com.nova3.client.admin.VistaRangos) ((com.nova3.client.admin.PanelScreen) Minecraft.getInstance().screen).vista();
    }

    private static com.nova3.client.admin.eventos.VistaEventos vistaEventos() {
        PruebaCI.comprobar("no se abre la sección de eventos", com.nova3.client.admin.PanelCliente.abrir("eventos"));
        return (com.nova3.client.admin.eventos.VistaEventos) ((com.nova3.client.admin.PanelScreen) Minecraft.getInstance().screen).vista();
    }

    private static void admins2() {
        Minecraft mc = Minecraft.getInstance();
        java.util.UUID ana = java.util.UUID.nameUUIDFromBytes("nova3_ana".getBytes()), luis = java.util.UUID.nameUUIDFromBytes("nova3_luis".getBytes());

        // ---- rangos: permisos, creativo y quién tiene cada uno
        sin("admins2_preparar", 15, () -> {
            String constructor = rangoLlamado("Constructor");
            // dos que tienen el rango Constructor y no están conectados
            enServidor(sp -> {
                com.nova3.admin.DatosAdmin d = com.nova3.admin.DatosAdmin.de(sp.server);
                PruebaCI.comprobar("no se puede dar el rango a quien no está", d.asignar(ana, constructor) && d.asignar(luis, constructor));
                d.recordar(ana, "Ana");
                d.recordar(luis, "Luis_Obras");
                com.nova3.admin.Panel.refrescar(sp.server);
            });
        });
        paso("85_rangos_permisos", 15, () -> {
            PruebaCI.comprobar("no se abre la sección de rangos", com.nova3.client.admin.PanelCliente.abrir("rangos"));
            vistaRangos().elegir(rangoLlamado("Constructor"));
            vistaRangos().pestana(com.nova3.client.admin.VistaRangos.PERMISOS);
        });
        paso("86_creativo_pestanas", 10, () -> {
            com.nova3.client.admin.VistaRangos v = vistaRangos();
            PruebaCI.comprobar("el servidor no ha mandado el creativo del rango", v.creativoListo());
            v.abrirSelector(null);
            net.minecraft.world.item.CreativeModeTab naturales = v.pestanaCreativo("minecraft:natural_blocks");
            PruebaCI.comprobar("no están las pestañas del creativo", naturales != null && v.pestanaCreativo("minecraft:building_blocks") != null);
            v.marcarPestana(naturales, true);
            for (net.minecraft.world.item.Item suelto : new net.minecraft.world.item.Item[]{net.minecraft.world.item.Items.OAK_PLANKS,
                    net.minecraft.world.item.Items.STONE_BRICKS, net.minecraft.world.item.Items.BRICKS, net.minecraft.world.item.Items.QUARTZ_BLOCK})
                v.marcar(suelto, true);
        });
        paso("87_creativo_objetos", 10, () -> vistaRangos().abrirSelector(vistaRangos().pestanaCreativo("minecraft:building_blocks")));
        sin("admins2_guardar", 15, () -> {
            vistaRangos().pestana(com.nova3.client.admin.VistaRangos.PERMISOS);
            vistaRangos().guardar();
        });
        paso("88_rangos_creativo_guardado", 10, () -> {
            com.nova3.client.admin.PanelCliente.Resumen r = com.nova3.client.admin.PanelCliente.resumen(rangoLlamado("Constructor"));
            PruebaCI.comprobar("el límite del creativo no se ha guardado: " + r, r.limitado() && r.pestanas() >= 1 && r.objetos() > 4 && r.miembros() == 2);
            String constructor = rangoLlamado("Constructor");
            enServidor(sp -> {
                com.nova3.admin.LimiteCreativo l = com.nova3.admin.DatosAdmin.de(sp.server).rango(constructor).creativo();
                PruebaCI.comprobar("el servidor no tiene el límite: " + l, l != null && l.pestanas().contains("minecraft:natural_blocks")
                        && l.objetos().contains("minecraft:oak_planks") && l.objetos().contains("minecraft:dirt") && !l.objetos().contains("minecraft:diamond_block"));
            });
        });
        // un guardado que el servidor no acepta (una pestaña con un nombre imposible): contesta, y el panel dice por qué
        sin("admins2_guardar_mal", 12, () -> {
            String constructor = rangoLlamado("Constructor");
            com.nova3.client.admin.PanelCliente.accion("rangos", "creativo", b -> {
                b.writeUtf(constructor);
                b.writeBoolean(true);
                b.writeCollection(java.util.List.of("esto no es una pestaña"), (bb, p) -> bb.writeUtf(p));
                b.writeLongArray(new long[0]);
            });
        });
        paso("88b_creativo_no_guardado", 8, () -> {
            com.nova3.client.admin.PanelCliente.CreativoGuardado g = com.nova3.client.admin.PanelCliente.creativoGuardado;
            PruebaCI.comprobar("el servidor no dice por qué no guarda el creativo: " + g, g != null && g.motivo().equals("panel.nova3.creativo.error.pestanas"));
            String constructor = rangoLlamado("Constructor");
            enServidor(sp -> {
                com.nova3.admin.LimiteCreativo l = com.nova3.admin.DatosAdmin.de(sp.server).rango(constructor).creativo();
                PruebaCI.comprobar("un guardado que no vale cambia el límite: " + l, l != null && l.objetos().contains("minecraft:oak_planks"));
            });
        });
        paso("89_rangos_miembros", 15, () -> vistaRangos().pestana(com.nova3.client.admin.VistaRangos.MIEMBROS));
        sin("admins2_quitar_a_quien_no_esta", 15, () -> {
            PruebaCI.comprobar("no llegan los dos que tienen el rango: " + com.nova3.client.admin.PanelCliente.MIEMBROS,
                    com.nova3.client.admin.PanelCliente.MIEMBROS.size() == 2 && !com.nova3.client.admin.PanelCliente.MIEMBROS.get(0).conectado());
            com.nova3.client.admin.PanelCliente.accion("jugadores", "rango", b -> {
                b.writeUUID(luis);
                b.writeUtf("");
            });
        });
        sin("admins2_quitado", 5, () -> PruebaCI.comprobar("no se le ha quitado el rango a quien no está: " + com.nova3.client.admin.PanelCliente.MIEMBROS,
                com.nova3.client.admin.PanelCliente.MIEMBROS.size() == 1 && com.nova3.client.admin.PanelCliente.MIEMBROS.get(0).nombre().equals("Ana")));

        // ---- el creativo, visto por alguien con el rango Constructor que no es op
        sin("admins2_ser_constructor", 20, () -> {
            mc.setScreen(null);
            String constructor = rangoLlamado("Constructor");
            enServidor(sp -> {
                esOpDeVerdad = com.nova3.admin.Panel.esOp;
                com.nova3.admin.Panel.esOp = j -> false;
                com.nova3.admin.DatosAdmin.de(sp.server).asignar(sp.getUUID(), constructor);
                sp.getInventory().clearContent();
                com.nova3.admin.Panel.refrescar(sp.server);
            });
        });
        paso("90_creativo_con_limite", 20, () -> {
            PruebaCI.comprobar("el cliente no sabe que su rango le limita el creativo", com.nova3.client.admin.CreativoCliente.limitado());
            net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen creativo = new net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen(
                    mc.player, mc.player.connection.enabledFeatures(), mc.options.operatorItemsTab().get());
            mc.setScreen(creativo);
            java.util.List<ItemStack> seVen = creativo.getMenu().items;
            PruebaCI.comprobar("la pantalla del creativo enseña lo que no se puede coger, o nada: " + seVen.size(),
                    !seVen.isEmpty() && seVen.stream().allMatch(com.nova3.client.admin.CreativoCliente::permitido));
        });
        // lo que haría un cliente trucado: decir que coge un bloque de diamante (y otro que sí puede)
        sin("admins2_coger", 15, () -> {
            mc.setScreen(null);
            ItemStack diamante = new ItemStack(net.minecraft.world.item.Items.DIAMOND_BLOCK, 64), madera = new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS, 64);
            mc.gameMode.handleCreativeModeItemAdd(diamante, 36);
            mc.player.inventoryMenu.getSlot(36).set(diamante.copy());
            mc.gameMode.handleCreativeModeItemAdd(madera, 37);
            mc.player.inventoryMenu.getSlot(37).set(madera.copy());
        });
        sin("admins2_no_lo_tiene", 10, () -> {
            PruebaCI.comprobar("el cliente se queda con el diamante que el servidor le ha negado: " + mc.player.getInventory().getItem(0),
                    mc.player.getInventory().getItem(0).isEmpty());
            PruebaCI.comprobar("no le llega la madera, que sí puede coger: " + mc.player.getInventory().getItem(1),
                    mc.player.getInventory().getItem(1).is(net.minecraft.world.item.Items.OAK_PLANKS));
            enServidor(sp -> {
                PruebaCI.comprobar("el servidor le ha dado el diamante", sp.getInventory().getItem(0).isEmpty()
                        && !sp.getInventory().contains(new ItemStack(net.minecraft.world.item.Items.DIAMOND_BLOCK)));
                PruebaCI.comprobar("el servidor no le ha dado la madera", sp.getInventory().getItem(1).is(net.minecraft.world.item.Items.OAK_PLANKS));
                // y vuelve a ser op, con su rango de antes
                com.nova3.admin.Panel.esOp = esOpDeVerdad;
                com.nova3.admin.DatosAdmin d = com.nova3.admin.DatosAdmin.de(sp.server);
                for (com.nova3.admin.Rango r : d.rangos())
                    if (r.nombre().equals("Admin")) d.asignar(sp.getUUID(), r.id());
                sp.getInventory().clearContent();
                com.nova3.admin.Panel.refrescar(sp.server);
            });
        });

        // ---- eventos
        paso("91_eventos_pinata", 15, () -> {
            PruebaCI.comprobar("al volver a ser op sigue con el creativo limitado", !com.nova3.client.admin.CreativoCliente.limitado());
            ((com.nova3.client.admin.eventos.VistaPinata) vistaEventos().elegir("pinata")).elegir(mc.player.getUUID());
        });
        sin("admins2_lanzar_pinata", 15, () -> com.nova3.client.admin.eventos.EventosCliente.lanzar("pinata", b -> b.writeUUID(mc.player.getUUID())));
        paso("92_eventos_pinata_en_marcha", 10, () -> enServidor(sp -> PruebaCI.comprobar("la piñata no está en marcha",
                com.nova3.admin.eventos.Pinata.EVENTO.enMarcha() && sp.getUUID().equals(com.nova3.admin.eventos.Pinata.EVENTO.objetivo())
                        && sp.hasEffect(net.minecraft.world.effect.MobEffects.GLOWING))));
        // en el mundo: brilla, suelta confeti, arriba está la barra; y otro jugador (de mentira) le pega tres veces
        paso("93_pinata_en_el_mundo", 12, () -> {
            mc.setScreen(null);
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            enServidor(sp -> {
                ServerPlayer pegon = net.fabricmc.fabric.api.entity.FakePlayer.get(sp.serverLevel(),
                        new com.mojang.authlib.GameProfile(java.util.UUID.nameUUIDFromBytes("nova3_pegon".getBytes()), "Pegon"));
                pegon.setPos(sp.getX(), sp.getY(), sp.getZ() - 2.0D);
                float vida = sp.getHealth();
                for (int i = 0; i < 3; i++)
                    PruebaCI.comprobar("el golpe le hace daño a la piñata", !sp.hurt(sp.damageSources().playerAttack(pegon), 4.0F));
                PruebaCI.comprobar("tres golpes no sueltan tres chuches: " + com.nova3.admin.eventos.Pinata.EVENTO.soltadas(),
                        com.nova3.admin.eventos.Pinata.EVENTO.soltadas() == 3 && sp.getHealth() == vida);
            });
        });
        sin("admins2_parar_pinata", 10, () -> {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            com.nova3.client.admin.eventos.EventosCliente.parar("pinata");
        });
        // parada la piñata, hay que esperar para la siguiente, y el panel dice cuánto
        paso("93b_pinata_espera", 12, () -> {
            enServidor(sp -> PruebaCI.comprobar("al parar la piñata no empieza la espera: " + com.nova3.admin.eventos.Pinata.EVENTO.espera(),
                    !com.nova3.admin.eventos.Pinata.EVENTO.enMarcha() && com.nova3.admin.eventos.Pinata.EVENTO.espera() > 100 * 20));
            ((com.nova3.client.admin.eventos.VistaPinata) vistaEventos().elegir("pinata")).elegir(mc.player.getUUID());
        });
        paso("94_eventos_aviso", 10, () -> {
            enServidor(sp -> {
                PruebaCI.comprobar("la piñata no se para desde el panel", !com.nova3.admin.eventos.Pinata.EVENTO.enMarcha() && !sp.hasEffect(net.minecraft.world.effect.MobEffects.GLOWING));
                sp.getInventory().clearContent();
                sp.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, sp.getBoundingBox().inflate(16.0D))
                        .forEach(net.minecraft.world.entity.Entity::discard);
            });
            ((com.nova3.client.admin.eventos.VistaAviso) vistaEventos().elegir("aviso")).poner("¡Fiesta en la plaza!");
        });
        paso("95_aviso_en_pantalla", 25, () -> {
            // el mismo panel que está abierto (con el texto ya escrito), no uno nuevo
            com.nova3.client.admin.eventos.VistaEventos abierta = (com.nova3.client.admin.eventos.VistaEventos) ((com.nova3.client.admin.PanelScreen) mc.screen).vista();
            ((com.nova3.client.admin.eventos.VistaAviso) abierta.elegir("aviso")).enviar();
            mc.setScreen(null);
        });
        paso("96_eventos_cuenta", 10, () -> {
            com.nova3.client.admin.eventos.EventosCliente.Resultado r = com.nova3.client.admin.eventos.EventosCliente.resultado("aviso");
            PruebaCI.comprobar("el servidor no ha mandado el aviso: " + r, r != null && r.bien());
            ((com.nova3.client.admin.eventos.VistaCuentaAtras) vistaEventos().elegir("cuenta")).segundos(30);
        });
        sin("admins2_lanzar_cuenta", 12, () -> com.nova3.client.admin.eventos.EventosCliente.lanzar("cuenta", b -> b.writeVarInt(7)));
        paso("97_eventos_cuenta_en_marcha", 5, () -> enServidor(sp -> PruebaCI.comprobar("la cuenta atrás no está en marcha",
                com.nova3.admin.eventos.CuentaAtras.EVENTO.enMarcha())));
        paso("98_cuenta_atras_en_pantalla", 30, () -> mc.setScreen(null));
        sin("admins2_parar_cuenta", 10, () -> com.nova3.client.admin.eventos.EventosCliente.parar("cuenta"));

        // ---- minimapas: un radar de mentira pregunta al juego como lo hacen los de verdad
        sin("admins2_minimapas", 10, () -> {
            enServidor(sp -> PruebaCI.comprobar("la cuenta atrás no se para desde el panel", !com.nova3.admin.eventos.CuentaAtras.EVENTO.enMarcha()));
            vecino(900003, VECINA, "Vecina", -1.3D);
            vecino(900004, FANTASMA, "Fantasma", 1.3D);
            net.minecraft.world.entity.Entity fantasma = mc.level.getEntity(900004), vecina = mc.level.getEntity(900003);
            net.minecraft.world.phys.AABB zona = mc.player.getBoundingBox().inflate(16.0D);
            com.nova3.admin.Etiquetas.CLIENTE_VANISH.add(FANTASMA);
            try {
                // visto por un jugador cualquiera: el radar no le encuentra de ninguna manera, y si le tuviera, no le pintaría
                com.nova3.admin.Etiquetas.clienteVeVanish = false;
                String[] vias = {"lo que hay a la vista", "la lista de jugadores", "buscar por clase", "buscar en una zona"};
                java.util.List<java.util.Set<String>> radar = java.util.List.of(FalsoRadar.porEntidades(mc.level), FalsoRadar.porJugadores(mc.level),
                        FalsoRadar.porClase(mc.level, zona), FalsoRadar.porZona(mc.level, zona));
                for (int i = 0; i < vias.length; i++)
                    PruebaCI.comprobar("un minimapa encuentra al que está en vanish por «" + vias[i] + "»: " + radar.get(i),
                            radar.get(i).contains("Vecina") && !radar.get(i).contains("Fantasma"));
                PruebaCI.comprobar("para un minimapa el que está en vanish no es invisible ni está agachado: " + FalsoRadar.como(fantasma, mc.player),
                        FalsoRadar.como(fantasma, mc.player).equals("IIAA"));
                PruebaCI.comprobar("para un minimapa cambia quien no está en vanish: " + FalsoRadar.como(vecina, mc.player), FalsoRadar.como(vecina, mc.player).equals("----"));
                // al juego se le sigue diciendo la verdad: está ahí y se le dibuja
                java.util.Set<String> elJuego = new java.util.TreeSet<>();
                for (net.minecraft.world.entity.Entity e : mc.level.entitiesForRendering())
                    if (e instanceof net.minecraft.world.entity.player.Player p) elJuego.add(p.getGameProfile().getName());
                PruebaCI.comprobar("el juego ya no ve al que está en vanish: " + elJuego, elJuego.contains("Fantasma") && elJuego.contains("Vecina"));
                PruebaCI.comprobar("el juego cree que el que está en vanish es invisible o está agachado",
                        !fantasma.isInvisibleTo(mc.player) && !fantasma.isInvisible() && !fantasma.isShiftKeyDown() && !fantasma.isCrouching());
                PruebaCI.comprobar("la lista de jugadores del juego ha perdido al que está en vanish", mc.level.players().contains(fantasma)
                        && mc.level.getEntitiesOfClass(net.minecraft.world.entity.player.Player.class, zona).contains(fantasma));
                // y un admin, que puede verle, también le ve en su minimapa
                com.nova3.admin.Etiquetas.clienteVeVanish = true;
                PruebaCI.comprobar("el minimapa de un admin no enseña al que está en vanish",
                        FalsoRadar.porEntidades(mc.level).contains("Fantasma") && FalsoRadar.porJugadores(mc.level).contains("Fantasma")
                                && FalsoRadar.como(fantasma, mc.player).equals("----"));
            } finally {
                com.nova3.admin.Etiquetas.clienteVeVanish = true;
                com.nova3.admin.Etiquetas.CLIENTE_VANISH.remove(FANTASMA);
                mc.level.removeEntity(900003, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
                mc.level.removeEntity(900004, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
            }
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

    // ------------------------------------------------------------------ banco, Bizum y cajero (capturas 70 a 84)

    /** El saldo con el que empieza la prueba del banco (lo deja apuntado el paso que prepara los datos). */
    private static volatile long saldoInicial = -1;

    /** Toca un punto de la pantalla del cajero, dado desde la esquina de su marco (300×190, centrado). */
    private static void tocarCajero(int x, int y) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.screen instanceof com.nova3.client.banco.CajeroScreen c)) throw new IllegalStateException("la pantalla del cajero no está abierta");
        c.mouseClicked((c.width - 300) / 2.0 + x, (c.height - 190) / 2.0 + y, 0);
    }

    private static void teclearCajero(String cifras) {
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.screen instanceof com.nova3.client.banco.CajeroScreen c)) throw new IllegalStateException("la pantalla del cajero no está abierta");
        for (char x : cifras.toCharArray()) c.charTyped(x, 0);
    }

    private static void saldoEnServidor(long esperado) {
        enServidor(sp -> {
            long hay = com.nova3.banco.Banco.saldo(sp.server, sp.getUUID());
            PruebaCI.comprobar("el saldo debería ser " + (saldoInicial + esperado) + " y es " + hay, hay == saldoInicial + esperado);
        });
    }

    private static void banco() {
        final int w = com.nova3.client.movil.Vista.W, arriba = com.nova3.client.movil.Vista.ARRIBA;

        // una pared con tres cajeros (de frente y de lado), dinero en el inventario y movimientos con la gente de los chats
        sin("banco_preparar", 115, () -> {
            Minecraft.getInstance().setScreen(null);
            enServidor(sp -> {
                ServerLevel l = sp.serverLevel();
                net.minecraft.server.MinecraftServer s = sp.server;
                BlockPos o = origen(sp);
                for (int x = -4; x <= 4; x++) {
                    for (int z = -5; z <= -2; z++) for (int y = 0; y < 3; y++) l.setBlockAndUpdate(o.offset(x, y, z), Blocks.AIR.defaultBlockState());
                    for (int y = 0; y < 3; y++) l.setBlockAndUpdate(o.offset(x, y, -3), Blocks.QUARTZ_BRICKS.defaultBlockState());
                }
                net.minecraft.core.Direction[] hacia = {net.minecraft.core.Direction.EAST, net.minecraft.core.Direction.SOUTH, net.minecraft.core.Direction.WEST};
                for (int i = 0; i < 3; i++)
                    l.setBlockAndUpdate(o.offset((i - 1) * 2, 0, -2), com.nova3.banco.Cajero.BLOQUE.defaultBlockState()
                            .setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, hacia[i]));

                sp.getInventory().clearContent();
                // el móvil, al final de la barra: en la mano no hay nada que tape los cajeros
                sp.getInventory().setItem(8, new ItemStack(Movil.MOVIL));
                sp.getInventory().setItem(1, new ItemStack(net.minecraft.world.item.Items.EMERALD, 40));
                sp.getInventory().setItem(2, new ItemStack(net.minecraft.world.item.Items.EMERALD_BLOCK, 12));
                com.nova3.movil.chats.Agenda.revisar(sp);

                java.util.UUID yo = sp.getUUID(), ana = persona("Ana"), beto = persona("Beto"), carla = persona("Carla"), largo = persona("NombreLarguisimo");
                for (java.util.UUID quien : new java.util.UUID[]{ana, beto, carla, largo}) com.nova3.banco.Banco.mover(s, quien, 100000, "prueba");
                com.nova3.banco.Banco.transferir(s, ana, yo, 9000, "Los diamantes de la mina");
                com.nova3.banco.Banco.transferir(s, beto, yo, 3200, "Mi parte de la granja");
                com.nova3.banco.Banco.transferir(s, yo, carla, 150, "Antorchas");
                com.nova3.banco.Banco.transferir(s, largo, yo, 64, "Un concepto larguísimo que no cabe");
                for (int i = 1; i <= 18; i++) {
                    if (i % 2 == 0) com.nova3.banco.Banco.transferir(s, ana, yo, 10 + i * 3, "Trueque " + i);
                    else com.nova3.banco.Banco.transferir(s, yo, beto, 10 + i * 3, "Trueque " + i);
                }
                com.nova3.banco.Banco.transferir(s, yo, ana, 420, "La cena");
                com.nova3.banco.Banco.transferir(s, carla, yo, 1500, "El caballo");
                com.nova3.banco.Banco.transferir(s, beto, yo, 75, "");
                com.nova3.banco.Banco.transferir(s, yo, largo, 33, "Flechas");
                saldoInicial = com.nova3.banco.Banco.saldo(s, yo);
                mirar(sp, 18.0F);
            });
        });

        paso("70_cajero_bloque", 20, () -> PruebaCI.comprobar("los datos del banco no se han preparado", saldoInicial > 10000));
        // en creativo (como está la prueba hasta aquí) el cajero se abre avisando, y no mueve nada
        paso("70b_cajero_en_creativo", 15, () -> enServidor(sp -> {
            BlockPos pos = origen(sp).offset(0, 0, -2);
            sp.serverLevel().getBlockState(pos).use(sp.serverLevel(), sp, net.minecraft.world.InteractionHand.MAIN_HAND,
                    new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos), net.minecraft.core.Direction.SOUTH, pos, false));
        }));
        sin("cajero_creativo_intento", 12, () -> {
            teclearCajero("5");
            tocarCajero(170, 150);
        });
        sin("cajero_a_supervivencia", 12, () -> {
            saldoEnServidor(0);
            enServidor(sp -> {
                PruebaCI.comprobar("en creativo el cajero se ha llevado esmeraldas", sp.getInventory().getItem(1).getCount() == 40);
                sp.setGameMode(GameType.SURVIVAL);
            });
            Minecraft.getInstance().setScreen(null);
        });
        // clic derecho en el cajero de en medio: la pantalla la abre el servidor
        paso("71_cajero_pantalla", 15, () -> enServidor(sp -> {
            BlockPos pos = origen(sp).offset(0, 0, -2);
            sp.serverLevel().getBlockState(pos).use(sp.serverLevel(), sp, net.minecraft.world.InteractionHand.MAIN_HAND,
                    new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos), net.minecraft.core.Direction.SOUTH, pos, false));
        }));
        paso("72_cajero_tecleando", 8, () -> teclearCajero("125"));
        paso("73_cajero_ingresado", 15, () -> tocarCajero(170, 150));
        paso("74_cajero_retirado", 15, () -> {
            saldoEnServidor(125);
            teclearCajero("1000");
            tocarCajero(240, 150);
        });
        // con el inventario lleno solo cabe lo que falta para completar un montón de esmeraldas
        paso("75_cajero_no_cabe", 15, () -> {
            saldoEnServidor(125 - 1000);
            enServidor(sp -> {
                for (int i = 0; i < 36; i++)
                    if (i != 8) sp.getInventory().setItem(i, new ItemStack(Blocks.DIRT, 64));
                sp.getInventory().setItem(1, new ItemStack(net.minecraft.world.item.Items.EMERALD, 60));
            });
            teclearCajero("500");
            tocarCajero(240, 150);
        });
        sin("cajero_cerrar", 10, () -> {
            saldoEnServidor(125 - 1000 - 4);
            enServidor(sp -> {
                PruebaCI.comprobar("con el inventario lleno deberían haber cabido 4 esmeraldas", sp.getInventory().getItem(1).getCount() == 64);
                sp.getInventory().clearContent();
                sp.getInventory().setItem(0, new ItemStack(Movil.MOVIL));
                sp.getInventory().selected = 0;
            });
            Minecraft.getInstance().setScreen(null);
        });

        paso("76_banco_inicio", 10, () -> {
            PruebaCI.comprobar("al móvil no le ha llegado el saldo", com.nova3.client.banco.BancoCliente.saldo == saldoInicial + 125 - 1000 - 4);
            PruebaCI.comprobar("no hay Bizum sin ver", com.nova3.client.banco.BancoCliente.sinVer > 0);
            PruebaCI.comprobar("han llegado movimientos sin pedirlos", com.nova3.client.banco.BancoCliente.MOVIMIENTOS.isEmpty());
            MovilCliente.abrir(MovilItem.COLOR_BASE);
        });
        paso("77_banco", 20, () -> abrirApp("banco"));
        paso("78_banco_historial", 25, () -> {
            var movs = com.nova3.client.banco.BancoCliente.MOVIMIENTOS;
            PruebaCI.comprobar("la primera página debería traer " + com.nova3.banco.Banco.POR_PAGINA + " movimientos y trae " + movs.size(),
                    movs.size() == com.nova3.banco.Banco.POR_PAGINA && com.nova3.client.banco.BancoCliente.hayMas);
            PruebaCI.comprobar("sigue habiendo Bizum sin ver después de abrir el banco", com.nova3.client.banco.BancoCliente.sinVer == 0);
            pantallaMovil().vista().rueda(60, 190, -500);
        });
        paso("79_bizum_contactos", 20, () -> {
            var movs = com.nova3.client.banco.BancoCliente.MOVIMIENTOS;
            PruebaCI.comprobar("al bajar deberían haber llegado los 29 movimientos y hay " + movs.size(), movs.size() == 29 && !com.nova3.client.banco.BancoCliente.hayMas);
            pantallaMovil().vista().clic(w / 2.0, arriba + 69, 0);
        });
        // la primera es Ana, que está conectada; más del máximo por Bizum no se puede ni intentar
        paso("80_bizum_no_se_puede", 10, () -> {
            pantallaMovil().vista().clic(60, arriba + 10, 0);
            teclear("99999");
            pantallaMovil().vista().clic(w / 2.0, arriba + 171, 0);
        });
        paso("81_bizum_importe", 10, () -> {
            PruebaCI.comprobar("un Bizum por encima del máximo pasa de la pantalla de escribir", pantallaMovil().vista() instanceof com.nova3.client.banco.VistaBizumImporte);
            // la tecla «C» de la pantalla lo borra; el importe y el concepto, con el teclado
            pantallaMovil().vista().clic(25, arriba + 149, 0);
            teclear("250");
            pantallaMovil().vista().clic(60, arriba + 72, 0);
            teclear("Tu parte del hierro b");
            pantallaMovil().keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_B, 0, 0);
            PruebaCI.comprobar("la tecla del móvil lo cierra mientras se escribe el concepto", Minecraft.getInstance().screen instanceof com.nova3.client.movil.MovilScreen);
            pantallaMovil().keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE, 0, 0);
            pantallaMovil().keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE, 0, 0);
        });
        paso("82_bizum_confirmar", 8, () -> pantallaMovil().vista().clic(w / 2.0, arriba + 171, 0));
        paso("83_bizum_enviado", 20, () -> {
            saldoEnServidor(125 - 1000 - 4);
            pantallaMovil().vista().clic(w / 2.0, arriba + 171, 0);
        });
        // llega un Bizum con el móvil guardado: cartel y sonido
        paso("84_banco_aviso", 25, () -> {
            saldoEnServidor(125 - 1000 - 4 - 250);
            PruebaCI.comprobar("al móvil no le ha llegado el saldo después del Bizum", com.nova3.client.banco.BancoCliente.saldo == saldoInicial + 125 - 1000 - 4 - 250);
            // «Listo» vuelve al banco
            pantallaMovil().vista().clic(w / 2.0, arriba + 171, 0);
            PruebaCI.comprobar("después del Bizum no se vuelve al banco", pantallaMovil().vista() instanceof com.nova3.client.banco.VistaBanco);
            Minecraft.getInstance().setScreen(null);
            enServidor(sp -> {
                var ultimo = com.nova3.banco.Banco.historial(sp.server, persona("Ana"), Long.MAX_VALUE, 1).get(0);
                PruebaCI.comprobar("a Ana no le ha llegado el Bizum con su concepto: " + ultimo,
                        ultimo.cantidad() == 250 && ultimo.concepto().equals("Tu parte del hierro") && sp.getUUID().equals(ultimo.otro()));
                com.nova3.banco.Banco.transferir(sp.server, persona("Ana"), sp.getUUID(), 480, "Gracias por el pico");
            });
        });
        sin("banco_fin", 5, () -> {
            PruebaCI.comprobar("no ha salido el aviso del Bizum", com.nova3.client.movil.chats.AvisoChat.visible());
            PruebaCI.comprobar("el aviso no deja un Bizum sin ver", com.nova3.client.banco.BancoCliente.sinVer == 1);
            saldoEnServidor(125 - 1000 - 4 - 250 + 480);
        });
    }

    // ------------------------------------------------------------------ cámara y galería (capturas 100 a 129)

    /** Las fotos de mentira de la galería (procedurales), la foto que Ana manda al chat y lo que se ha comprobado. */
    private static volatile String fotoDeAna = "";
    private static volatile int fotosAntes = -1;

    /** Una imagen de mentira: un degradado con un sol y unas colinas, de colores distintos según {@code i}. */
    private static byte[] paisaje(int i, int w, int h) {
        int[][] paletas = {{0xFF7E5F, 0xFEB47B, 0x3A1C71}, {0x56CCF2, 0xE0F7FA, 0x2F9E44}, {0x0F2027, 0x2C5364, 0xF5C84C},
                {0xC471ED, 0xF64F59, 0x12C2E9}, {0x1D976C, 0x93F9B9, 0x0B486B}, {0xF7971E, 0xFFD200, 0x8E2DE2}, {0x355C7D, 0xC06C84, 0xF8B195}};
        int[] p = paletas[i % paletas.length];
        int[] px = new int[w * h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                double t = (double) y / h;
                int c = mezclar(p[0], p[1], t);
                double dx = x - w * 0.65, dy = y - h * 0.35;
                if (dx * dx + dy * dy < (w * 0.12) * (w * 0.12)) c = mezclar(0xFFFFFF, p[2], 0.25);
                double colina = h * (0.68 + 0.06 * Math.sin(x / (double) w * Math.PI * (2 + i)));
                if (y > colina) c = mezclar(p[2], 0x000000, (y - colina) / (h - colina) * 0.6);
                px[y * w + x] = c;
            }
        return com.nova3.movil.fotos.Imagenes.jpeg(com.nova3.movil.fotos.Imagenes.deEnteros(px, w, h), 0.9F);
    }

    private static int mezclar(int a, int b, double t) {
        t = Math.max(0, Math.min(1, t));
        int r = (int) (((a >> 16) & 0xFF) * (1 - t) + ((b >> 16) & 0xFF) * t), g = (int) (((a >> 8) & 0xFF) * (1 - t) + ((b >> 8) & 0xFF) * t),
                bl = (int) ((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
        return (r << 16) | (g << 8) | bl;
    }

    /** Colores distintos (5 bits por canal) y brillo medio de una imagen: lo que dice si una foto ha salido negra. */
    private static int[] variedad(java.awt.image.BufferedImage img) {
        boolean[] visto = new boolean[1 << 15];
        int distintos = 0;
        long brillo = 0;
        int[] px = com.nova3.movil.fotos.Imagenes.enteros(img);
        for (int c : px) {
            int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF, k = ((r >> 3) << 10) | ((g >> 3) << 5) | (b >> 3);
            if (!visto[k]) {
                visto[k] = true;
                distintos++;
            }
            brillo += (299L * r + 587L * g + 114L * b) / 1000L;
        }
        return new int[]{distintos, (int) (brillo / Math.max(1, px.length))};
    }

    /**
     * Comprueba en el servidor la última foto guardada (que existe, que no es negra ni lisa) y la deja como PNG entre
     * las capturas para poder mirarla.
     */
    private static void comprobarUltimaFoto(int cuantasDeberia, String captura, int minColores) {
        java.io.File destino = new java.io.File(Minecraft.getInstance().gameDirectory, "screenshots/" + captura + ".png");
        enServidor(sp -> {
            com.nova3.movil.fotos.DatosFotos d = com.nova3.movil.fotos.DatosFotos.de(sp.server);
            PruebaCI.comprobar("en el servidor debería haber " + cuantasDeberia + " fotos mías y hay " + d.cuantas(sp.getUUID()),
                    d.cuantas(sp.getUUID()) == cuantasDeberia);
            com.nova3.movil.fotos.DatosFotos.Foto f = d.pagina(sp.getUUID(), Long.MAX_VALUE, 1).get(0);
            try {
                byte[] datos = java.nio.file.Files.readAllBytes(com.nova3.movil.fotos.DatosFotos.carpeta(sp.server).resolve(f.id + ".jpg"));
                java.awt.image.BufferedImage img = com.nova3.movil.fotos.Imagenes.leerJpeg(datos, com.nova3.movil.fotos.Fotos.MAX_LADO);
                int[] v = variedad(img);
                com.nova3.Nova3.LOG.info("[PruebaCI] foto {}: {}x{}, {} KB, {} colores, brillo {}", f.id, img.getWidth(), img.getHeight(), datos.length / 1024, v[0], v[1]);
                destino.getParentFile().mkdirs();
                javax.imageio.ImageIO.write(img, "png", destino);
                PruebaCI.comprobar("la foto ha salido negra o casi lisa: " + v[0] + " colores, brillo " + v[1], v[0] >= minColores && v[1] > 25 && v[1] < 245);
                PruebaCI.comprobar("la foto es pequeña (" + img.getWidth() + "x" + img.getHeight() + ")", img.getHeight() >= 600);
                PruebaCI.comprobar("la foto no tiene el formato del visor (3:4): " + img.getWidth() + "x" + img.getHeight(),
                        Math.abs(img.getWidth() * 4 - img.getHeight() * 3) <= 12);
            } catch (Exception e) {
                throw new IllegalStateException("no se puede leer la foto " + f.id + ": " + e);
            }
        });
    }

    private static void camara() {
        final int w = com.nova3.client.movil.Vista.W, h = com.nova3.client.movil.Vista.H;

        // delante, columnas de colores; detrás, el cielo. En la galería, 7 fotos de antes; Ana manda una al chat
        sin("camara_preparar", 60, () -> {
            Minecraft.getInstance().setScreen(null);
            enServidor(sp -> {
                ServerLevel l = sp.serverLevel();
                BlockPos o = origen(sp);
                for (int x = -8; x <= 8; x++)
                    for (int z = -12; z <= -1; z++)
                        for (int y = 0; y < 6; y++) l.setBlockAndUpdate(o.offset(x, y, z), Blocks.AIR.defaultBlockState());
                net.minecraft.world.level.block.Block[] lanas = {Blocks.RED_WOOL, Blocks.ORANGE_WOOL, Blocks.YELLOW_WOOL, Blocks.LIME_WOOL,
                        Blocks.CYAN_WOOL, Blocks.LIGHT_BLUE_WOOL, Blocks.BLUE_WOOL, Blocks.PURPLE_WOOL, Blocks.MAGENTA_WOOL};
                for (int i = 0; i < lanas.length; i++)
                    for (int y = 0; y < 1 + (i * 7) % 5; y++) l.setBlockAndUpdate(o.offset(i - 4, y, -6), lanas[i].defaultBlockState());
                for (int x = -3; x <= 3; x++) l.setBlockAndUpdate(o.offset(x, 0, -4), Blocks.GRASS_BLOCK.defaultBlockState());
                l.setBlockAndUpdate(o.offset(-1, 1, -4), Blocks.POPPY.defaultBlockState());
                l.setBlockAndUpdate(o.offset(1, 1, -4), Blocks.DANDELION.defaultBlockState());
                l.setBlockAndUpdate(o.offset(2, 1, -4), Blocks.BLUE_ORCHID.defaultBlockState());
                l.setDayTime(6000L);
                sp.getInventory().clearContent();
                sp.getInventory().setItem(0, new ItemStack(Movil.MOVIL));
                sp.getInventory().setItem(1, new ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD));
                sp.getInventory().selected = 1;
                com.nova3.movil.chats.Agenda.revisar(sp);
                mirar(sp, 8.0F);

                net.minecraft.server.MinecraftServer s = sp.server;
                try {
                    for (int i = 0; i < 7; i++) com.nova3.movil.fotos.Fotos.guardarYa(s, sp.getUUID(), paisaje(i, 300, 400));
                    ServerPlayer ana = net.fabricmc.fabric.api.entity.FakePlayer.get(sp.serverLevel(), new com.mojang.authlib.GameProfile(persona("Ana"), "Ana"));
                    ana.getInventory().setItem(0, new ItemStack(Movil.MOVIL));
                    com.nova3.movil.chats.Agenda.revisar(ana);
                    com.nova3.movil.fotos.DatosFotos.Foto suya = com.nova3.movil.fotos.Fotos.guardarYa(s, ana.getUUID(), paisaje(3, 400, 300));
                    com.nova3.movil.chats.Chats.reiniciarTopes();
                    int conmigo = com.nova3.movil.chats.DatosChats.de(s).privado(sp.getUUID(), ana.getUUID()).id;
                    PruebaCI.comprobar("Ana no ha podido mandar su foto al chat", com.nova3.movil.fotos.Fotos.mandar(ana, suya.id, conmigo));
                    fotoDeAna = suya.id;
                } catch (Exception e) {
                    throw new IllegalStateException("no se han podido preparar las fotos: " + e);
                }
                fotosAntes = com.nova3.movil.fotos.DatosFotos.de(s).cuantas(sp.getUUID());
                com.nova3.movil.fotos.Fotos.enviarEstado(sp, com.nova3.movil.fotos.Fotos.CAMARA.id());
                com.nova3.movil.fotos.Fotos.enviarEstado(sp, com.nova3.movil.fotos.Fotos.APP.id());
            });
        });

        // el visor: por el hueco se ve el mundo, sin HUD ni la espada en la mano
        paso("100_camara_visor", 30, () -> {
            PruebaCI.comprobar("no han llegado las fotos preparadas", fotosAntes == 7 && !fotoDeAna.isEmpty());
            abrirApp("camara");
        });
        paso("101_camara_foto", 12, () -> {
            PruebaCI.comprobar("la cámara no ha puesto el juego en modo cámara", com.nova3.client.movil.fotos.CamaraCliente.enUso());
            PruebaCI.comprobar("con la cámara abierta se sigue dibujando el HUD", com.nova3.client.movil.MovilScreen.sinHud() && Minecraft.getInstance().options.hideGui);
            // un clic con la mira puesta dispara
            pantallaMovil().mouseClicked(0, 0, 0);
        });
        sin("camara_foto_guardada", 80, () -> PruebaCI.comprobar("se puede disparar otra vez nada más hacer una foto",
                !com.nova3.client.movil.fotos.CamaraCliente.listo()));
        paso("102_camara_tras_la_foto", 5, () -> {
            var c = com.nova3.client.movil.fotos.CamaraCliente.ultima;
            PruebaCI.comprobar("no se ha hecho la foto", c != null && com.nova3.client.movil.fotos.CamaraCliente.hechas == 1);
            com.nova3.Nova3.LOG.info("[PruebaCI] foto en el cliente: {}x{}, {} KB, {} colores, brillo {}", c.ancho(), c.alto(), c.jpeg().length / 1024, c.colores(), c.brillo());
            PruebaCI.comprobar("la foto ha salido negra o casi lisa en el cliente: " + c.colores() + " colores, brillo " + c.brillo(),
                    c.colores() >= 100 && c.brillo() > 25 && c.brillo() < 245);
            PruebaCI.comprobar("el servidor no ha guardado la foto", com.nova3.client.movil.fotos.CamaraCliente.guardadas == 1);
            comprobarUltimaFoto(8, "103_foto_hecha", 100);
        });
        // blanco y negro y selfie (vista frontal en tercera persona)
        paso("104_camara_selfie", 20, () -> {
            // con el puntero suelto (Alt) los botones dibujados se pulsan: la flecha derecha del filtro y el del selfie
            int barra = com.nova3.client.movil.fotos.VistaCamara.BARRA_Y;
            pantallaMovil().vista().clic(w / 2.0 + 30, barra - 12, 0);
            pantallaMovil().vista().clic(w - 24, barra + 15, 0);
            PruebaCI.comprobar("el filtro no ha cambiado a blanco y negro", com.nova3.client.movil.fotos.CamaraCliente.filtro == com.nova3.client.movil.fotos.Filtro.BYN);
        });
        paso("105_camara_selfie_foto", 6, () -> {
            PruebaCI.comprobar("el selfie no pone la vista frontal", Minecraft.getInstance().options.getCameraType() == CameraType.THIRD_PERSON_FRONT);
            pantallaMovil().keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE, 0, 0);
        });
        sin("camara_selfie_guardada", 80, () -> {
        });
        sin("camara_selfie_comprobar", 5, () -> {
            PruebaCI.comprobar("el servidor no ha guardado el selfie", com.nova3.client.movil.fotos.CamaraCliente.guardadas == 2);
            comprobarUltimaFoto(9, "106_foto_selfie", 10);
            // al salir de la cámara, todo como estaba
            pantallaMovil().keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0, 0);
        });
        paso("107_galeria", 60, () -> {
            PruebaCI.comprobar("al salir de la cámara no vuelve la vista de antes", Minecraft.getInstance().options.getCameraType() == CameraType.FIRST_PERSON
                    && !Minecraft.getInstance().options.hideGui && !com.nova3.client.movil.fotos.CamaraCliente.enUso());
            com.nova3.client.movil.fotos.CamaraCliente.filtro = com.nova3.client.movil.fotos.Filtro.NORMAL;
            com.nova3.client.movil.fotos.CamaraCliente.selfie = false;
            abrirApp("fotos");
        });
        // la segunda más nueva es la primera foto (la más nueva es el selfie)
        paso("108_galeria_foto", 30, () -> {
            PruebaCI.comprobar("la galería debería tener 9 fotos y tiene " + com.nova3.client.movil.fotos.FotosCliente.GALERIA.size(),
                    com.nova3.client.movil.fotos.FotosCliente.GALERIA.size() == 9);
            PruebaCI.comprobar("no se han hecho las miniaturas de la galería", com.nova3.client.movil.fotos.FotosCliente.texturas(com.nova3.client.movil.fotos.FotosCliente.Forma.CUADRADO) == 9);
            pantallaMovil().vista().clic(w / 2.0, com.nova3.client.movil.Vista.ARRIBA + 12 + 20, 0);
        });
        paso("109_galeria_borrar", 10, () -> {
            PruebaCI.comprobar("tocar una foto no la abre", pantallaMovil().vista() instanceof com.nova3.client.movil.fotos.VistaFoto);
            pantallaMovil().vista().clicCabecera();
        });
        paso("110_mandar_a_chat", 15, () -> {
            var v = (com.nova3.client.movil.fotos.VistaFoto) pantallaMovil().vista();
            PruebaCI.comprobar("no pregunta antes de borrar", v.confirmando());
            // «Cancelar»
            v.clic(14 + 10, 70 + 76 - 22 + 8, 0);
            PruebaCI.comprobar("«Cancelar» no cierra la pregunta", !v.confirmando());
            v.clic(w / 2.0, h - com.nova3.client.movil.Vista.ABAJO - 10, 0);
        });
        paso("111_chat_con_foto", 40, () -> {
            PruebaCI.comprobar("no se abre la lista de chats para mandar la foto", pantallaMovil().vista() instanceof com.nova3.client.movil.fotos.VistaElegirChat);
            ((com.nova3.client.movil.fotos.VistaElegirChat) pantallaMovil().vista()).mandar(chatLlamado("Ana"));
        });
        paso("112_chat_foto_grande", 30, () -> {
            PruebaCI.comprobar("al mandar la foto no se abre el chat", pantallaMovil().vista() instanceof com.nova3.client.movil.chats.VistaChat v
                    && v.chat == chatLlamado("Ana"));
            // lo que se ha visto en la captura 111: las fotos de las burbujas no pueden salir lisas
            comprobarFotosDelChat("111_chat_con_foto");
            var conv = com.nova3.client.movil.chats.ChatsCliente.conversacion(chatLlamado("Ana"));
            PruebaCI.comprobar("en el chat no está mi foto", conv.mensajes.lastEntry().getValue().tipoAdjunto().equals("foto")
                    && conv.mensajes.lastEntry().getValue().autor().equals(com.nova3.client.movil.chats.ChatsCliente.yo()));
            PruebaCI.comprobar("no ha llegado la miniatura de la foto de Ana", com.nova3.client.movil.fotos.FotosCliente.imagen(fotoDeAna,
                    com.nova3.client.movil.fotos.FotosCliente.Forma.MINI) != null);
            // tocar la foto de mi burbuja (abajo a la derecha)
            pantallaMovil().vista().clic(w - 50, h - com.nova3.client.movil.Vista.ABAJO - 70, 0);
        });
        paso("113_chats_lista_foto", 10, () -> {
            PruebaCI.comprobar("tocar la foto de un chat no la abre", pantallaMovil().vista() instanceof com.nova3.client.movil.fotos.VistaFoto);
            abrirApp("chats");
        });
        // la foto de Ana, abierta desde su burbuja como la vería quien la recibe
        paso("114_foto_de_ana", 40, () -> abrirVista(new com.nova3.client.movil.fotos.VistaFoto(fotoDeAna, 400, 300, System.currentTimeMillis(), false, "Ana")));
        sin("camara_fin", 5, () -> {
            PruebaCI.comprobar("no ha llegado la foto entera de Ana", com.nova3.client.movil.fotos.FotosCliente.imagen(fotoDeAna,
                    com.nova3.client.movil.fotos.FotosCliente.Forma.GRANDE) != null);
            Minecraft.getInstance().setScreen(null);
        });
    }

    // ------------------------------------------------------------------ Minegram (capturas 130 a 159)

    /** Lo que deja preparado el paso del servidor: la publicación de Ana, la mía y su foto. */
    private static volatile long pubDeAna = -1, miPub = -1;
    private static volatile String miFoto = "";

    private static com.nova3.client.movil.minegram.VistaMinegram vistaMinegram() {
        if (!(pantallaMovil().vista() instanceof com.nova3.client.movil.minegram.VistaMinegram v))
            throw new IllegalStateException("no está abierta la app Minegram sino " + pantallaMovil().vista());
        return v;
    }

    /** Un jugador de mentira con móvil (en la agenda, como si estuviera conectado). */
    private static ServerPlayer deMentira(ServerPlayer sp, String nombre) {
        ServerPlayer j = net.fabricmc.fabric.api.entity.FakePlayer.get(sp.serverLevel(), new com.mojang.authlib.GameProfile(persona(nombre), nombre));
        j.getInventory().setItem(0, new ItemStack(Movil.MOVIL));
        com.nova3.movil.chats.Agenda.revisar(j);
        return j;
    }

    private static long publicarDe(ServerPlayer j, byte[] jpeg, String pie) throws Exception {
        com.nova3.movil.fotos.DatosFotos.Foto f = com.nova3.movil.fotos.Fotos.guardarYa(j.server, j.getUUID(), jpeg);
        com.nova3.movil.minegram.Minegram.reiniciarTopes();
        String motivo = com.nova3.movil.minegram.Minegram.publicar(j, f.id, pie);
        if (motivo != null) throw new IllegalStateException("no se publica: " + motivo);
        return com.nova3.movil.minegram.DatosMinegram.de(j.server).deFoto(f.id).n;
    }

    private static void minegram() {
        final int w = com.nova3.client.movil.Vista.W;
        // en el servidor: Ana, Beto y Carla publican, se comentan y se dan me gusta; yo publico una de mis fotos y me
        // llegan me gusta, un comentario y seguidores (los avisos)
        sin("minegram_preparar", 130, () -> {
            Minecraft.getInstance().setScreen(null);
            enServidor(sp -> {
                net.minecraft.server.MinecraftServer s = sp.server;
                try {
                    ServerPlayer ana = deMentira(sp, "Ana"), beto = deMentira(sp, "Beto"), carla = deMentira(sp, "Carla");
                    com.nova3.movil.minegram.Minegram.hola(sp);
                    com.nova3.movil.fotos.DatosFotos.Foto mia = com.nova3.movil.fotos.DatosFotos.de(s).pagina(sp.getUUID(), Long.MAX_VALUE, 3).get(2);
                    com.nova3.movil.minegram.Minegram.reiniciarTopes();
                    PruebaCI.comprobar("no puedo publicar mi foto", com.nova3.movil.minegram.Minegram.publicar(sp, mia.id, "Mi primera foto en Minegram") == null);
                    miFoto = mia.id;
                    miPub = com.nova3.movil.minegram.DatosMinegram.de(s).deFoto(mia.id).n;
                    publicarDe(carla, paisaje(4, 400, 300), "Bosque");
                    publicarDe(beto, paisaje(2, 300, 400), "Noche en la base. Mañana seguimos con la muralla");
                    publicarDe(ana, paisaje(5, 300, 300), "");
                    long n = publicarDe(ana, paisaje(0, 300, 400),
                            "Atardecer desde lo alto de la montaña de la base. Tardé tres días en subir, pero mereció la pena por estas vistas");
                    pubDeAna = n;
                    com.nova3.movil.minegram.Minegram.ponerBio(ana, "Exploradora. Atardeceres, montañas y alguna cueva");
                    com.nova3.movil.minegram.DatosMinegram.Publicacion p = com.nova3.movil.minegram.DatosMinegram.de(s).publicacion(n);
                    for (int i = 0; i < 120; i++) p.megusta.add(persona("fan" + i));
                    for (ServerPlayer j : new ServerPlayer[]{beto, carla}) {
                        com.nova3.movil.minegram.Minegram.reiniciarTopes();
                        com.nova3.movil.minegram.Minegram.meGusta(j, n, true);
                    }
                    String[][] comentarios = {{"Beto", "¡Qué colores!"}, {"Carla", "¿Dónde es esto? Quiero ir mañana mismo"}, {"Beto", "Mañana subimos todos"}};
                    for (String[] c : comentarios) {
                        com.nova3.movil.minegram.Minegram.reiniciarTopes();
                        com.nova3.movil.minegram.Minegram.comentar(c[0].equals("Beto") ? beto : carla, n, c[1]);
                    }
                    // a mí: seis me gusta, un comentario y dos que me siguen
                    for (String fan : new String[]{"Dani", "Eva", "Carla", "Beto", "Fran", "Ana"}) {
                        com.nova3.movil.minegram.Minegram.reiniciarTopes();
                        com.nova3.movil.minegram.Minegram.meGusta(deMentira(sp, fan), miPub, true);
                    }
                    com.nova3.movil.minegram.Minegram.reiniciarTopes();
                    com.nova3.movil.minegram.Minegram.comentar(ana, miPub, "¡Preciosa! ¿Con qué filtro?");
                    for (ServerPlayer j : new ServerPlayer[]{beto, ana}) {
                        com.nova3.movil.minegram.Minegram.reiniciarTopes();
                        com.nova3.movil.minegram.Minegram.seguir(j, sp.getUUID(), true);
                    }
                } catch (Exception e) {
                    throw new IllegalStateException("no se ha podido preparar Minegram: " + e);
                }
            });
        });

        paso("130_minegram_todo", 45, () -> {
            PruebaCI.comprobar("no se ha preparado Minegram", pubDeAna > 0 && miPub > 0);
            abrirApp("minegram");
            vistaMinegram().pestana(com.nova3.movil.minegram.Minegram.TODO);
        });
        // doble clic en la foto de Ana: me gusta con el corazón grande (la captura, a media animación)
        paso("131_minegram_doble_clic", 4, () -> {
            var todo = com.nova3.client.movil.minegram.MinegramCliente.INICIO[com.nova3.movil.minegram.Minegram.TODO];
            PruebaCI.comprobar("en «Todo» deberían salir al menos 5 y salen " + todo.numeros.size(), todo.numeros.size() >= 5);
            PruebaCI.comprobar("la primera de «Todo» no es la última de Ana", todo.numeros.firstKey() == pubDeAna);
            PruebaCI.comprobar("no ha llegado la foto de la publicación de Ana", com.nova3.client.movil.fotos.FotosCliente.imagen(
                    com.nova3.client.movil.minegram.MinegramCliente.pub(pubDeAna).foto(), com.nova3.client.movil.fotos.FotosCliente.Forma.PUBLICACION) != null);
            pantallaMovil().vista().clic(w / 2.0, 110, 0);
            pantallaMovil().vista().clic(w / 2.0, 110, 0);
        });
        paso("132_minegram_publicacion", 30, () -> {
            var p = com.nova3.client.movil.minegram.MinegramCliente.pub(pubDeAna);
            PruebaCI.comprobar("el doble clic no da me gusta", p.meGusta() && p.megusta() == 123);
            abrirVista(new com.nova3.client.movil.minegram.VistaPublicacion(pubDeAna));
        });
        paso("133_minegram_comentado", 25, () -> {
            PruebaCI.comprobar("no han llegado los comentarios", com.nova3.client.movil.minegram.MinegramCliente.comentarios(pubDeAna).lista.size() == 3);
            pantallaMovil().vista().clic(30, com.nova3.client.movil.Vista.H - com.nova3.client.movil.Vista.ABAJO - 10, 0);
            teclear("¡Qué pasada! Yo también subo");
            pantallaMovil().keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, 0, 0);
        });
        paso("134_minegram_perfil_ana", 30, () -> {
            PruebaCI.comprobar("mi comentario no ha vuelto", com.nova3.client.movil.minegram.MinegramCliente.comentarios(pubDeAna).lista.size() == 4);
            abrirVista(new com.nova3.client.movil.minegram.VistaPerfil(persona("Ana"), "Ana"));
        });
        paso("135_minegram_siguiendo_a_ana", 15, () -> pantallaMovil().vista().clic(84, 59, 0));
        paso("136_minegram_inicio_siguiendo", 40, () -> {
            var perfil = com.nova3.client.movil.minegram.MinegramCliente.PERFILES.get(persona("Ana"));
            PruebaCI.comprobar("no sigo a Ana", perfil != null && perfil.loSigo() && perfil.seguidores() == 1);
            abrirApp("minegram");
        });
        paso("137_minegram_buscar", 25, () -> {
            var todo = com.nova3.client.movil.minegram.MinegramCliente.INICIO[com.nova3.movil.minegram.Minegram.SIGUIENDO];
            PruebaCI.comprobar("en «Siguiendo» deberían salir 3 (2 de Ana y la mía) y salen " + todo.numeros.size(), todo.numeros.size() == 3);
            vistaMinegram().ir(com.nova3.client.movil.minegram.VistaMinegram.Seccion.BUSCAR);
            teclear("a");
        });
        paso("138_minegram_avisos", 25, () -> {
            PruebaCI.comprobar("la búsqueda de «a» no encuentra a Ana y a Carla", com.nova3.client.movil.minegram.MinegramCliente.ENCONTRADOS.stream()
                    .filter(x -> x.nombre().equals("Ana") || x.nombre().equals("Carla")).count() == 2);
            PruebaCI.comprobar("no tengo avisos sin ver", com.nova3.client.movil.minegram.MinegramCliente.sinVer == 3);
            vistaMinegram().ir(com.nova3.client.movil.minegram.VistaMinegram.Seccion.AVISOS);
        });
        paso("139_minegram_mi_perfil", 30, () -> {
            PruebaCI.comprobar("los avisos deberían ser 3 (me gusta, comentario y seguir) y son "
                    + com.nova3.client.movil.minegram.MinegramCliente.AVISOS.size(), com.nova3.client.movil.minegram.MinegramCliente.AVISOS.size() == 3);
            PruebaCI.comprobar("los me gusta no van juntos", com.nova3.client.movil.minegram.MinegramCliente.AVISOS.values().stream()
                    .anyMatch(a -> a.tipo() == com.nova3.movil.minegram.Minegram.AVISO_MEGUSTA && a.total() == 6));
            vistaMinegram().ir(com.nova3.client.movil.minegram.VistaMinegram.Seccion.PERFIL);
        });
        paso("140_minegram_bio", 10, () -> {
            PruebaCI.comprobar("al ver los avisos siguen sin ver", com.nova3.client.movil.minegram.MinegramCliente.sinVer == 0);
            pantallaMovil().vista().clic(84, 59, 0);
            teclear("Hago fotos de todo lo que construimos");
        });
        paso("141_minegram_perfil_con_bio", 20, () -> {
            PruebaCI.comprobar("el botón de editar no abre la presentación", pantallaMovil().vista() instanceof com.nova3.client.movil.minegram.VistaBio);
            pantallaMovil().vista().clic(66, 126, 0);
        });
        paso("142_minegram_elegir_foto", 40, () -> {
            var yo = com.nova3.client.movil.minegram.MinegramCliente.PERFILES.get(com.nova3.client.movil.minegram.MinegramCliente.yo());
            PruebaCI.comprobar("la presentación no se ha guardado", yo != null && yo.bio().equals("Hago fotos de todo lo que construimos"));
            // como lo haría alguien: la app y el botón «+» de la barra de abajo
            abrirApp("minegram");
            pantallaMovil().vista().clic(com.nova3.client.movil.Vista.W / 2.0, com.nova3.client.movil.Vista.H - com.nova3.client.movil.Vista.ABAJO - 9, 0);
            PruebaCI.comprobar("el «+» no abre publicar", pantallaMovil().vista() instanceof com.nova3.client.movil.minegram.VistaPublicar);
        });
        paso("143_minegram_pie", 20, () -> {
            var v = (com.nova3.client.movil.minegram.VistaPublicar) pantallaMovil().vista();
            var foto = com.nova3.client.movil.fotos.FotosCliente.GALERIA.values().stream().filter(f -> !f.id().equals(miFoto)).skip(1).findFirst()
                    .orElseThrow(() -> new IllegalStateException("no tengo fotos para publicar"));
            v.elegir(foto);
            teclear("Las columnas de colores de la plaza, recién terminadas. ¿Qué os parecen?");
        });
        paso("144_minegram_publicado", 40, () -> ((com.nova3.client.movil.minegram.VistaPublicar) pantallaMovil().vista()).publicar());
        paso("145_minegram_cartel", 12, () -> {
            PruebaCI.comprobar("no se ha publicado: " + com.nova3.client.movil.minegram.MinegramCliente.publicadaMotivo,
                    com.nova3.client.movil.minegram.MinegramCliente.publicadaMotivo.isEmpty() && com.nova3.client.movil.minegram.MinegramCliente.publicadas > 0);
            PruebaCI.comprobar("al publicar no se vuelve al inicio", pantallaMovil().vista() instanceof com.nova3.client.movil.minegram.VistaMinegram);
            long nueva = com.nova3.client.movil.minegram.MinegramCliente.publicadaN;
            Minecraft.getInstance().setScreen(null);
            enServidor(sp -> {
                com.nova3.movil.minegram.Minegram.reiniciarTopes();
                com.nova3.movil.minegram.Minegram.meGusta(deMentira(sp, "Carla"), nueva, true);
            });
        });
        paso("146_minegram_icono", 10, () -> {
            PruebaCI.comprobar("no ha salido el cartel del me gusta", com.nova3.client.movil.chats.AvisoChat.visible());
            PruebaCI.comprobar("el icono no tiene avisos", com.nova3.client.movil.minegram.MinegramCliente.sinVer == 1);
            MovilCliente.abrir(MovilItem.COLOR_BASE);
        });
        paso("147_minegram_borrar", 25, () -> {
            abrirVista(new com.nova3.client.movil.minegram.VistaPublicacion(miPub));
        });
        paso("148_minegram_borrar_pregunta", 10, () -> pantallaMovil().vista().clicCabecera());
        paso("149_galeria_borrar_aviso", 15, () -> {
            var v = (com.nova3.client.movil.minegram.VistaPublicacion) pantallaMovil().vista();
            PruebaCI.comprobar("no pregunta antes de borrar la publicación", v.confirmando());
            // «Borrar»
            v.clic(w - 11 - 26, 70 + 76 - 22 + 8, 0);
            abrirVista(new com.nova3.client.movil.fotos.VistaFoto(miFoto, 300, 400, System.currentTimeMillis(), true, ""));
            pantallaMovil().vista().clicCabecera();
        });
        sin("minegram_fin", 5, () -> {
            enServidor(sp -> PruebaCI.comprobar("la publicación sigue tras borrarla",
                    com.nova3.movil.minegram.DatosMinegram.de(sp.server).publicacion(miPub) == null
                            && com.nova3.movil.fotos.DatosFotos.de(sp.server).foto(miFoto) != null));
            Minecraft.getInstance().setScreen(null);
        });
    }

    // ------------------------------------------------------------------ mapa, ubicación y GPS (capturas 160 a 189)

    /** El sitio (relativo al origen) del punto «Base»: en el aire, a la altura del escenario, al noreste. */
    private static final int BASE_X = 30, BASE_Z = -25;

    private static com.nova3.client.movil.mapa.VistaMapa vistaMapa() {
        if (!(pantallaMovil().vista() instanceof com.nova3.client.movil.mapa.VistaMapa v))
            throw new IllegalStateException("no se está viendo el mapa: " + pantallaMovil().vista());
        return v;
    }

    private static com.nova3.movil.mapa.Punto puntoLlamado(String nombre) {
        return com.nova3.client.movil.mapa.MapaCliente.PUNTOS.values().stream().filter(p -> p.nombre().equals(nombre)).findFirst()
                .orElseThrow(() -> new IllegalStateException("no tengo ningún punto llamado " + nombre + ": " + com.nova3.client.movil.mapa.MapaCliente.PUNTOS.values()));
    }

    private static void mapa() {
        final int w = com.nova3.client.movil.Vista.W, h = com.nova3.client.movil.Vista.H, abajo = com.nova3.client.movil.Vista.ABAJO;
        Minecraft mc = Minecraft.getInstance();

        // tres puntos guardados (uno en el Nether) y Ana, que me comparte su ubicación desde un poco más allá
        sin("mapa_preparar", 40, () -> {
            mc.setScreen(null);
            enServidor(sp -> {
                net.minecraft.server.MinecraftServer s = sp.server;
                sp.getInventory().clearContent();
                sp.getInventory().setItem(0, new ItemStack(Movil.MOVIL));
                com.nova3.movil.chats.Agenda.revisar(sp);
                mirar(sp, 20.0F);
                com.nova3.movil.mapa.Ubicacion.parar(sp, com.nova3.movil.mapa.Ubicacion.TODOS);
                BlockPos o = origen(sp);
                String mundo = "minecraft:overworld";
                com.nova3.movil.mapa.Mapa.reiniciarTopes();
                PruebaCI.comprobar("no se guarda el punto Base", com.nova3.movil.mapa.Mapa.guardar(sp, "Base", 3, o.getX() + BASE_X, ALTURA, o.getZ() + BASE_Z, mundo) != null);
                PruebaCI.comprobar("no se guarda el punto Mina", com.nova3.movil.mapa.Mapa.guardar(sp, "Mina", 0, o.getX() - 45, 60, o.getZ() + 40, mundo) != null);
                PruebaCI.comprobar("no se guarda el punto del Nether", com.nova3.movil.mapa.Mapa.guardar(sp, "Portal", 6, o.getX() / 8, 70, o.getZ() / 8, "minecraft:the_nether") != null);
                ServerPlayer ana = net.fabricmc.fabric.api.entity.FakePlayer.get(sp.serverLevel(), new com.mojang.authlib.GameProfile(persona("Ana"), "Ana"));
                ana.getInventory().setItem(0, new ItemStack(Movil.MOVIL));
                com.nova3.movil.chats.Agenda.revisar(ana);
                ana.setPos(o.getX() - 30.5, 70, o.getZ() - 35.5);
                com.nova3.movil.mapa.Ubicacion.parar(ana, com.nova3.movil.mapa.Ubicacion.TODOS);
                PruebaCI.comprobar("Ana no puede compartirme su ubicación", com.nova3.movil.mapa.Ubicacion.compartir(ana, sp.getUUID(), 30));
                com.nova3.movil.mapa.Ubicacion.actualizar(s);
            });
        });

        // lo explorado: tiene que verse el terreno de alrededor, no un cuadrado vacío
        paso("160_mapa", 40, () -> {
            int explorados = com.nova3.client.movil.mapa.Explorado.explorados(mc.player.getBlockX(), mc.player.getBlockZ(), 48);
            com.nova3.Nova3.LOG.info("[PruebaCI] mapa: {} columnas exploradas alrededor; {}", explorados, com.nova3.client.movil.mapa.Explorado.resumen());
            PruebaCI.comprobar("alrededor del jugador casi no hay nada explorado: " + explorados, explorados > 97 * 97 / 2);
            var amiga = com.nova3.client.movil.mapa.MapaCliente.RECIBIDAS.get(persona("Ana"));
            PruebaCI.comprobar("no ha llegado la ubicación de Ana: " + amiga, amiga != null && amiga.hay() && amiga.directo());
            PruebaCI.comprobar("no han llegado mis puntos", com.nova3.client.movil.mapa.MapaCliente.PUNTOS.size() == 3);
            abrirApp("mapa");
        });
        paso("161_mapa_lejos", 30, () -> {
            PruebaCI.comprobar("el mapa no ha creado ninguna textura", com.nova3.client.movil.mapa.Explorado.enMemoria()[1] > 0);
            vistaMapa().rueda(w / 2.0, 100, -1);
            vistaMapa().rueda(w / 2.0, 100, -1);
        });
        // de vuelta a cerca y se toca un sitio del mapa: su tarjeta
        paso("162_mapa_sitio", 15, () -> {
            vistaMapa().rueda(w / 2.0, 100, 1);
            vistaMapa().rueda(w / 2.0, 100, 1);
            vistaMapa().rueda(w / 2.0, 100, 1);
            pantallaMovil().vista().clic(40, 70, 0);
            pantallaMovil().vista().soltar(40, 70, 0);
            PruebaCI.comprobar("tocar el mapa no marca el sitio: " + vistaMapa().elegido(), vistaMapa().elegido().equals("SITIO"));
        });
        // «Guardar» en la tarjeta: la pantalla del punto nuevo
        paso("163_mapa_nuevo_punto", 10, () -> {
            pantallaMovil().vista().clic(96, h - abajo - 44 - 4 + 26 + 6, 0);
            PruebaCI.comprobar("«Guardar» no abre el punto nuevo", pantallaMovil().vista() instanceof com.nova3.client.movil.mapa.VistaPunto);
            teclear("Cueva de hierro");
            ((com.nova3.client.movil.mapa.VistaPunto) pantallaMovil().vista()).color(5);
        });
        paso("164_mapa_punto_guardado", 20, () -> ((com.nova3.client.movil.mapa.VistaPunto) pantallaMovil().vista()).guardar());
        paso("165_mapa_amiga", 15, () -> {
            PruebaCI.comprobar("el punto nuevo no ha vuelto del servidor", com.nova3.client.movil.mapa.MapaCliente.PUNTOS.size() == 4
                    && puntoLlamado("Cueva de hierro").color() == 5);
            vistaMapa().enfocar(com.nova3.client.movil.mapa.MapaCliente.RECIBIDAS.get(persona("Ana")));
        });
        paso("166_mapa_mis_puntos", 10, () -> pantallaMovil().abrir(new com.nova3.client.movil.mapa.VistaPuntos(vistaMapa())));
        paso("167_mapa_ubicacion", 10, () -> {
            pantallaMovil().atras();
            vistaMapa().clicCabecera();
            PruebaCI.comprobar("la cabecera del mapa no abre la ubicación", pantallaMovil().vista() instanceof com.nova3.client.movil.mapa.VistaUbicacion);
        });
        // desde el chat con Ana: el botón de la cabecera
        paso("168_compartir_desde_chat", 20, () -> {
            abrirVista(new com.nova3.client.movil.chats.VistaChat(chatLlamado("Ana")));
            PruebaCI.comprobar("el chat con Ana no tiene el botón de compartir", pantallaMovil().vista().glifoCabecera() == com.nova3.client.movil.mapa.MapaCliente.G_PIN);
            pantallaMovil().vista().clicCabecera();
            PruebaCI.comprobar("el botón del chat no abre el compartir", pantallaMovil().vista() instanceof com.nova3.client.movil.mapa.VistaCompartir);
        });
        paso("169_compartiendo", 20, () -> {
            ((com.nova3.client.movil.mapa.VistaCompartir) pantallaMovil().vista()).compartir(30);
            pantallaMovil().abrir(new com.nova3.client.movil.mapa.VistaUbicacion(new com.nova3.client.movil.mapa.VistaMapa()));
        });
        // el GPS hacia la Base, con el móvil guardado
        paso("170_gps_hud", 20, () -> {
            PruebaCI.comprobar("no se comparte con Ana", com.nova3.client.movil.mapa.MapaCliente.mia(persona("Ana")) != null);
            enServidor(sp -> PruebaCI.comprobar("el servidor no tiene la ubicación compartida con Ana",
                    com.nova3.movil.mapa.DatosMapa.de(sp.server).compartida(sp.getUUID(), persona("Ana")) != null));
            com.nova3.client.movil.mapa.MapaCliente.irA(puntoLlamado("Base"));
            mc.setScreen(null);
        });
        paso("171_gps_otra_dimension", 15, () -> com.nova3.client.movil.mapa.MapaCliente.irA(puntoLlamado("Portal")));
        sin("gps_llegar", 25, () -> {
            com.nova3.client.movil.mapa.MapaCliente.irA(puntoLlamado("Base"));
            enServidor(sp -> {
                BlockPos o = origen(sp);
                sp.teleportTo(sp.serverLevel(), o.getX() + BASE_X + 0.5D, ALTURA, o.getZ() + BASE_Z + 0.5D, 180.0F, 20.0F);
            });
        });
        paso("172_gps_llegado", 5, () -> PruebaCI.comprobar("al llegar no se quita el GPS", com.nova3.client.movil.mapa.MapaCliente.destino == null));
        sin("mapa_fin", 10, () -> enServidor(sp -> {
            com.nova3.movil.mapa.Ubicacion.parar(sp, com.nova3.movil.mapa.Ubicacion.TODOS);
            ServerPlayer ana = net.fabricmc.fabric.api.entity.FakePlayer.get(sp.serverLevel(), new com.mojang.authlib.GameProfile(persona("Ana"), "Ana"));
            com.nova3.movil.mapa.Ubicacion.parar(ana, com.nova3.movil.mapa.Ubicacion.TODOS);
            BlockPos o = new BlockPos(sp.getBlockX() - BASE_X, ALTURA, sp.getBlockZ() - BASE_Z);
            sp.teleportTo(sp.serverLevel(), o.getX() + 0.5D, ALTURA, o.getZ() + 0.5D, 180.0F, 20.0F);
        }));
    }

    /** Lo que se le pide al mapa tras la revisión: texturas estables muy lejos, el Nether sin rayos X y el GPS con jefes. */
    private static final long[] texturasAntes = {0};
    /** Dónde se monta la prueba del Nether, y dónde estaba el jugador antes (para volver). */
    private static final int NETHER_X = 40, NETHER_Z = -40;
    private static final int[] antesDelNether = new int[2];

    private static void mapaRevision() {
        Minecraft mc = Minecraft.getInstance();

        // muy lejos y con muchas regiones a la vista: las texturas no se sueltan y rehacen sin parar
        sin("mapa_lejos_abrir", 20, () -> {
            // de pie en el escenario, en creativo y con el móvil (el paso del GPS de antes puede dejarle cayendo)
            enServidor(sp -> {
                sp.setGameMode(GameType.CREATIVE);
                sp.getInventory().clearContent();
                sp.getInventory().setItem(0, new ItemStack(Movil.MOVIL));
            });
            PruebaCI.comprobar("dos mundos que solo cambian en mayúsculas y acentos van a la misma carpeta",
                    !com.nova3.client.movil.mapa.Explorado.nombreCarpeta("mundo_Árbol").equals(com.nova3.client.movil.mapa.Explorado.nombreCarpeta("mundo_arbol")));
            abrirApp("mapa");
        });
        sin("mapa_lejos_regiones", 100, () -> {
            int puestas = com.nova3.client.movil.mapa.Explorado.regionesDePrueba(2, 2);
            com.nova3.Nova3.LOG.info("[PruebaCI] mapa: {} regiones de prueba; {}", puestas, com.nova3.client.movil.mapa.Explorado.resumen());
            for (int i = 0; i < 3; i++) vistaMapa().rueda(com.nova3.client.movil.Vista.W / 2.0, 100, -1);
            PruebaCI.comprobar("el mapa no llega al zoom más lejano: " + vistaMapa().escalaActual(), vistaMapa().escalaActual() == 0.125F);
        });
        sin("mapa_lejos_contar", 100, () -> {
            texturasAntes[0] = com.nova3.client.movil.mapa.Explorado.texturasHechas();
            com.nova3.Nova3.LOG.info("[PruebaCI] mapa lejos (antes): {} visibles={}", com.nova3.client.movil.mapa.Explorado.resumen(),
                    com.nova3.client.movil.mapa.Explorado.visibles());
        });
        paso("175_mapa_muy_lejos", 20, () -> {
            long hechas = com.nova3.client.movil.mapa.Explorado.texturasHechas();
            int vivas = com.nova3.client.movil.mapa.Explorado.enMemoria()[1], visibles = com.nova3.client.movil.mapa.Explorado.visibles();
            com.nova3.Nova3.LOG.info("[PruebaCI] mapa lejos (después): {} visibles={}", com.nova3.client.movil.mapa.Explorado.resumen(), visibles);
            PruebaCI.comprobar("con el mapa quieto se siguen haciendo texturas: " + texturasAntes[0] + " -> " + hechas, hechas == texturasAntes[0]);
            PruebaCI.comprobar("hay más texturas vivas que el tope: " + vivas, vivas <= com.nova3.client.movil.mapa.Explorado.MAX_TEXTURAS);
            PruebaCI.comprobar("se ven pocas regiones (" + visibles + ") o alguna sin textura (" + vivas + ")", visibles >= 9 && vivas >= visibles);
        });

        // el Nether: una sala escondida bajo la roca no sale en el mapa; la cueva en la que se está, sí
        sin("nether_preparar", 200, () -> {
            mc.setScreen(null);
            enServidor(sp -> {
                antesDelNether[0] = sp.getBlockX();
                antesDelNether[1] = sp.getBlockZ();
                ServerLevel nether = sp.server.getLevel(net.minecraft.world.level.Level.NETHER);
                BlockPos o = new BlockPos(NETHER_X, 80, NETHER_Z);
                for (int x = -20; x <= 20; x++)
                    for (int z = -20; z <= 20; z++)
                        for (int y = -20; y <= 20; y++)
                            nether.setBlock(o.offset(x, y, z), Blocks.NETHERRACK.defaultBlockState(), 2);
                // la cueva del jugador
                for (int x = -1; x <= 1; x++)
                    for (int z = -1; z <= 1; z++)
                        for (int y = 0; y <= 2; y++) nether.setBlock(o.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
                // la sala escondida, más abajo y separada por roca, con suelo de oro
                for (int x = 8; x <= 14; x++)
                    for (int z = -3; z <= 3; z++) {
                        nether.setBlock(o.offset(x, -11, z), Blocks.GOLD_BLOCK.defaultBlockState(), 2);
                        for (int y = -10; y <= -6; y++) nether.setBlock(o.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
                    }
                sp.teleportTo(nether, o.getX() + 0.5D, o.getY(), o.getZ() + 0.5D, 180.0F, 20.0F);
            });
        });
        paso("176_mapa_nether", 30, () -> {
            int sala = com.nova3.client.movil.mapa.Explorado.color(NETHER_X + 11, NETHER_Z), cueva = com.nova3.client.movil.mapa.Explorado.color(NETHER_X, NETHER_Z);
            com.nova3.Nova3.LOG.info("[PruebaCI] nether: dim={} sala={} cueva={} {}", com.nova3.client.movil.mapa.Explorado.dimension(), sala, cueva,
                    com.nova3.client.movil.mapa.Explorado.resumen());
            PruebaCI.comprobar("el mapa no está en el Nether: " + com.nova3.client.movil.mapa.Explorado.dimension(),
                    "minecraft:the_nether".equals(com.nova3.client.movil.mapa.Explorado.dimension()));
            PruebaCI.comprobar("no se ha pintado la cueva en la que estoy", cueva != 0);
            PruebaCI.comprobar("encima de la sala escondida no se ha pintado nada", sala != 0);
            PruebaCI.comprobar("el mapa enseña la sala escondida bajo la roca (oro)", (sala >> 2) != net.minecraft.world.level.material.MapColor.GOLD.id);
            PruebaCI.comprobar("encima de la sala escondida no sale la roca: " + (sala >> 2), (sala >> 2) == net.minecraft.world.level.material.MapColor.NETHER.id);
            abrirApp("mapa");
        });
        sin("nether_volver", 40, () -> {
            mc.setScreen(null);
            enServidor(sp -> sp.teleportTo(sp.server.overworld(), antesDelNether[0] + 0.5D, ALTURA, antesDelNether[1] + 0.5D, 180.0F, 20.0F));
        });

        // el GPS con una barra de jefe: va debajo; sin móvil no sale
        paso("177_gps_jefe", 20, () -> {
            enServidor(sp -> {
                net.minecraft.server.bossevents.CustomBossEvent jefe = sp.server.getCustomBossEvents()
                        .create(com.nova3.Nova3.id("prueba_gps"), net.minecraft.network.chat.Component.literal("Jefe de prueba"));
                jefe.addPlayer(sp);
            });
            com.nova3.client.movil.mapa.MapaCliente.irA(puntoLlamado("Portal"));
        });
        sin("gps_sin_movil", 20, () -> {
            int y = com.nova3.client.movil.mapa.Gps.ultimaY;
            PruebaCI.comprobar("el GPS tapa la barra de jefe (y = " + y + ")", y >= 12 + 5);
            enServidor(sp -> {
                var jefe = sp.server.getCustomBossEvents().get(com.nova3.Nova3.id("prueba_gps"));
                if (jefe != null) {
                    jefe.removeAllPlayers();
                    sp.server.getCustomBossEvents().remove(jefe);
                }
                sp.getInventory().clearContent();
            });
        });
        sin("gps_fin", 10, () -> {
            PruebaCI.comprobar("el GPS sale sin llevar el móvil", com.nova3.client.movil.mapa.Gps.ultimaY == -1);
            com.nova3.client.movil.mapa.MapaCliente.destino = null;
            enServidor(sp -> sp.getInventory().setItem(0, new ItemStack(Movil.MOVIL)));
        });
    }

    // ------------------------------------------------------------------ el selfie de la cámara (capturas 200 a 219)

    /** Un móvil rosa (para ver que en la mano sale el móvil de cada uno, de su color). */
    private static ItemStack movilRosa() {
        ItemStack m = new ItemStack(Movil.MOVIL);
        m.getOrCreateTag().putInt(MovilItem.COLOR, MovilItem.colorDeTinte(net.minecraft.world.item.DyeColor.PINK));
        return m;
    }

    /** Dónde está ahora la cámara del juego. */
    private static net.minecraft.world.phys.Vec3 camaraDelJuego() {
        return Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
    }

    /** Dónde se monta lo del selfie (el origen del escenario al empezar). */
    private static volatile BlockPos origenSelfie = BlockPos.ZERO;

    /** Pone a otro jugador de mentira (solo en este cliente) tres bloques al sur del jugador, mirándole. */
    private static net.minecraft.client.player.RemotePlayer delante(int id, java.util.UUID uuid, String nombre, double dx) {
        Minecraft mc = Minecraft.getInstance();
        net.minecraft.client.player.RemotePlayer otro = new net.minecraft.client.player.RemotePlayer(mc.level,
                new com.mojang.authlib.GameProfile(uuid, nombre));
        otro.setId(id);
        otro.absMoveTo(mc.player.getX() + dx, mc.player.getY(), mc.player.getZ() + 3.0D, 180.0F, 0.0F);
        otro.setYHeadRot(180.0F);
        otro.setYBodyRot(180.0F);
        mc.level.addPlayer(id, otro);
        return otro;
    }

    private static void selfie() {
        Minecraft mc = Minecraft.getInstance();
        final java.util.UUID ana = persona("Ana"), beto = persona("Beto");
        // de espaldas a las columnas de colores (mirando al sur), con un móvil rosa en la mano y una espada en la otra
        sin("selfie_preparar", 30, () -> {
            mc.setScreen(null);
            com.nova3.client.movil.fotos.CamaraCliente.selfie = false;
            enServidor(sp -> {
                BlockPos o = origen(sp);
                origenSelfie = o;
                sp.getInventory().setItem(0, movilRosa());
                // el palo selfie, para poder pasar al palo con P
                sp.getInventory().setItem(1, new ItemStack(com.nova3.movil.fotos.PaloSelfie.PALO));
                sp.getInventory().selected = 0;
                sp.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD));
                sp.teleportTo(sp.serverLevel(), o.getX() + 0.5D, ALTURA, o.getZ() - 1.5D, 0.0F, 0.0F);
            });
        });
        // con la mano: cara y hombros, el fondo detrás y la ayuda del selfie
        paso("200_selfie_mano", 40, () -> {
            abrirApp("camara");
            pantallaMovil().keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_R, 0, 0);
        });
        paso("201_selfie_palo", 30, () -> {
            PruebaCI.comprobar("con R no se pasa al selfie con la mano", com.nova3.client.movil.fotos.CamaraCliente.modoSelfie() == com.nova3.movil.fotos.Selfies.MANO
                    && mc.options.getCameraType() == CameraType.THIRD_PERSON_FRONT);
            var c = camaraDelJuego();
            double d = c.distanceTo(mc.player.getEyePosition(1.0F));
            PruebaCI.comprobar("con la mano la cámara está a " + d + " de los ojos", d > 0.7D && d < 1.3D);
            PruebaCI.comprobar("con la mano la cámara no está delante de la cara: " + c, c.z > mc.player.getZ() + 0.4D);
            pantallaMovil().keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_P, 0, 0);
        });
        // la rueda: un paso más lejos
        paso("202_selfie_palo_rueda", 30, () -> {
            PruebaCI.comprobar("con P no se pasa al palo", com.nova3.client.movil.fotos.CamaraCliente.modoSelfie() == com.nova3.movil.fotos.Selfies.PALO);
            double d = camaraDelJuego().distanceTo(mc.player.getEyePosition(1.0F));
            PruebaCI.comprobar("con el palo la cámara está a " + d + " de los ojos", d > 1.6D && d < 2.4D);
            PruebaCI.comprobar("con el palo la cámara no está más alta que los ojos", camaraDelJuego().y > mc.player.getEyeY() + 0.4D);
            pantallaMovil().mouseScrolled(0, 0, -1);
            PruebaCI.comprobar("la rueda no aleja el móvil", Math.abs(com.nova3.client.movil.fotos.CamaraCliente.distancia
                    - com.nova3.client.movil.fotos.CamaraCliente.DIST_PALO - com.nova3.client.movil.fotos.CamaraCliente.PASO_DISTANCIA) < 1.0E-6D);
        });
        sin("selfie_palo_foto", 6, () -> pantallaMovil().keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE, 0, 0));
        sin("selfie_palo_guardada", 80, () -> {
        });
        sin("selfie_palo_comprobar", 5, () -> {
            PruebaCI.comprobar("el servidor no ha guardado el selfie con palo", com.nova3.client.movil.fotos.CamaraCliente.guardadas == 3);
            comprobarUltimaFoto(10, "203_foto_selfie_palo", 10);
        });
        // con el palo y una pared a un bloque y medio de la cara: la cámara se acerca y no se mete en los ladrillos
        paso("204_selfie_pared", 30, () -> enServidor(sp -> {
            BlockPos o = origenSelfie;
            for (int x = -3; x <= 3; x++)
                for (int y = 0; y < 5; y++) sp.serverLevel().setBlockAndUpdate(o.offset(x, y, 0), Blocks.BRICKS.defaultBlockState());
        }));
        // con la mano y la cara a medio bloque de la pared
        paso("205_selfie_pared_mano", 30, () -> {
            var c = camaraDelJuego();
            double pared = Math.floor(mc.player.getZ()) + 2.0D;
            PruebaCI.comprobar("la cámara del selfie se mete en la pared: z " + c.z + ", la pared empieza en " + pared, c.z < pared - 0.05D);
            PruebaCI.comprobar("con la pared delante la cámara no se acerca: z " + c.z, c.z < mc.player.getZ() + 1.45D);
            pantallaMovil().keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_P, 0, 0);
            enServidor(sp -> {
                BlockPos o = origenSelfie;
                sp.teleportTo(sp.serverLevel(), o.getX() + 0.5D, ALTURA, o.getZ() - 0.55D, 0.0F, 0.0F);
            });
        });
        sin("selfie_pared_mano_comprobar", 2, () -> {
            var c = camaraDelJuego();
            double pared = Math.floor(mc.player.getZ()) + 1.0D;
            PruebaCI.comprobar("con la mano la cámara se mete en la pared: z " + c.z + ", la pared empieza en " + pared, c.z < pared - 0.05D);
        });
        // al salir, todo como estaba
        sin("selfie_salir", 10, () -> pantallaMovil().keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0, 0));
        sin("selfie_otros_preparar", 20, () -> {
            PruebaCI.comprobar("al salir del selfie no vuelve todo como estaba", mc.options.getCameraType() == CameraType.FIRST_PERSON
                    && com.nova3.client.movil.fotos.CamaraCliente.modoSelfie() == com.nova3.movil.fotos.Selfies.NADA
                    && com.nova3.client.movil.fotos.CamaraCliente.distancia == com.nova3.client.movil.fotos.CamaraCliente.DIST_MANO);
            com.nova3.client.movil.fotos.CamaraCliente.selfie = false;
            mc.setScreen(null);
            enServidor(sp -> {
                BlockPos o = origenSelfie;
                for (int x = -3; x <= 3; x++)
                    for (int y = 0; y < 5; y++) sp.serverLevel().setBlockAndUpdate(o.offset(x, y, 0), Blocks.AIR.defaultBlockState());
                // la foto del palo, fuera (las pruebas de después cuentan con las fotos de antes)
                var d = com.nova3.movil.fotos.DatosFotos.de(sp.server);
                com.nova3.movil.fotos.Fotos.borrar(sp, d.pagina(sp.getUUID(), Long.MAX_VALUE, 1).get(0).id);
                sp.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
                // mirando al sur, a la parte vacía de la plataforma
                sp.teleportTo(sp.serverLevel(), o.getX() + 0.5D, ALTURA, o.getZ() + 0.5D, 0.0F, 8.0F);
            });
        });
        // vistos por otro: Ana con su móvil rosa en la mano, Beto (con una espada) con el palo; así se les ve cuando el
        // servidor avisa de que se están haciendo un selfie
        paso("206_selfie_visto_por_otros", 30, () -> {
            mc.options.hideGui = true;
            delante(900007, ana, "Ana", -0.9D).setItemSlot(EquipmentSlot.MAINHAND, movilRosa());
            delante(900008, beto, "Beto", 0.9D).setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD));
            com.nova3.client.movil.fotos.SelfiesCliente.recibir(ana, com.nova3.movil.fotos.Selfies.MANO);
            com.nova3.client.movil.fotos.SelfiesCliente.recibir(beto, com.nova3.movil.fotos.Selfies.PALO);
        });
        // de lado
        paso("207_selfie_visto_de_lado", 30, () -> enServidor(sp -> {
            BlockPos o = origenSelfie;
            sp.teleportTo(sp.serverLevel(), o.getX() + 4.0D, ALTURA, o.getZ() + 1.0D, 55.0F, 10.0F);
        }));
        sin("selfie_fin", 5, () -> {
            com.nova3.client.movil.fotos.SelfiesCliente.recibir(ana, com.nova3.movil.fotos.Selfies.NADA);
            com.nova3.client.movil.fotos.SelfiesCliente.recibir(beto, com.nova3.movil.fotos.Selfies.NADA);
            mc.level.removeEntity(900007, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
            mc.level.removeEntity(900008, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
            mc.options.hideGui = false;
            enServidor(sp -> {
                BlockPos o = origenSelfie;
                sp.teleportTo(sp.serverLevel(), o.getX() + 0.5D, ALTURA, o.getZ() + 0.5D, 180.0F, 8.0F);
            });
        });
    }

    // ------------------------------------------------------------------ el palo selfie (capturas 220 a 239)

    private static void paloSelfie() {
        Minecraft mc = Minecraft.getInstance();
        final java.util.UUID beto = persona("Beto"), cris = persona("Cris");
        // el objeto en la mano, en primera persona y en tercera, y su icono en el inventario
        sin("palo_preparar", 20, () -> {
            mc.setScreen(null);
            mc.player.getInventory().selected = 1;
            enServidor(sp -> {
                BlockPos o = origenSelfie;
                sp.getInventory().clearContent();
                sp.getInventory().setItem(0, movilRosa());
                sp.getInventory().setItem(1, new ItemStack(com.nova3.movil.fotos.PaloSelfie.PALO));
                sp.getInventory().selected = 1;
                // mirando a las columnas de colores
                sp.teleportTo(sp.serverLevel(), o.getX() + 0.5D, ALTURA, o.getZ() - 1.5D, 180.0F, 10.0F);
            });
        });
        paso("220_palo_en_la_mano", 20, () -> PruebaCI.comprobar("no tengo el palo selfie en la mano",
                mc.player.getMainHandItem().is(com.nova3.movil.fotos.PaloSelfie.PALO)));
        // de frente, con las columnas detrás
        paso("221_palo_en_la_mano_tercera", 30, () -> {
            mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            enServidor(sp -> {
                BlockPos o = origenSelfie;
                sp.teleportTo(sp.serverLevel(), o.getX() + 0.5D, ALTURA, o.getZ() - 1.5D, 20.0F, 0.0F);
            });
        });
        paso("222_palo_inventario", 20, () -> {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
            mc.setScreen(new InventoryScreen(mc.player));
        });

        // sin palo: la ayuda dice que hace falta, P avisa y la rueda no pasa de la mano
        sin("palo_quitar", 20, () -> {
            mc.setScreen(null);
            mc.player.getInventory().selected = 0;
            enServidor(sp -> {
                BlockPos o = origenSelfie;
                sp.getInventory().setItem(1, ItemStack.EMPTY);
                sp.getInventory().selected = 0;
                sp.teleportTo(sp.serverLevel(), o.getX() + 0.5D, ALTURA, o.getZ() - 1.5D, 0.0F, 0.0F);
            });
        });
        paso("223_selfie_sin_palo", 40, () -> {
            PruebaCI.comprobar("el cliente cree que llevo un palo selfie", !com.nova3.client.movil.fotos.CamaraCliente.tienePalo());
            com.nova3.client.movil.fotos.CamaraCliente.selfie = false;
            abrirApp("camara");
            pantallaMovil().keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_R, 0, 0);
        });
        paso("224_selfie_sin_palo_p", 20, () -> {
            pantallaMovil().keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_P, 0, 0);
            PruebaCI.comprobar("sin palo, P pasa al palo", com.nova3.client.movil.fotos.CamaraCliente.modoSelfie() == com.nova3.movil.fotos.Selfies.MANO);
            for (int i = 0; i < 8; i++) pantallaMovil().mouseScrolled(0, 0, -1);
            PruebaCI.comprobar("sin palo, la rueda aleja el móvil hasta " + com.nova3.client.movil.fotos.CamaraCliente.distancia,
                    com.nova3.client.movil.fotos.CamaraCliente.distancia <= com.nova3.client.movil.fotos.CamaraCliente.DIST_MAX_MANO + 1.0E-6D
                            && com.nova3.client.movil.fotos.CamaraCliente.modoSelfie() == com.nova3.movil.fotos.Selfies.MANO);
            PruebaCI.comprobar("sin palo, P no avisa de que hace falta", com.nova3.client.movil.fotos.CamaraCliente.aviso.equals("movil.nova3.camara.sin_palo"));
        });

        // con el palo: se ve saliendo de la mano hacia la cámara, y la foto igual
        sin("palo_dar", 60, () -> enServidor(sp -> sp.getInventory().setItem(1, new ItemStack(com.nova3.movil.fotos.PaloSelfie.PALO))));
        paso("225_selfie_con_palo", 40, () -> {
            PruebaCI.comprobar("el cliente no ve el palo que me ha dado el servidor", com.nova3.client.movil.fotos.CamaraCliente.tienePalo());
            com.nova3.client.movil.fotos.CamaraCliente.distancia = com.nova3.client.movil.fotos.CamaraCliente.DIST_MANO;
            pantallaMovil().keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_P, 0, 0);
            PruebaCI.comprobar("con palo, P no pasa al palo", com.nova3.client.movil.fotos.CamaraCliente.modoSelfie() == com.nova3.movil.fotos.Selfies.PALO);
        });
        sin("palo_foto", 6, () -> pantallaMovil().keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE, 0, 0));
        sin("palo_guardada", 80, () -> {
        });
        sin("palo_comprobar", 5, () -> {
            PruebaCI.comprobar("el servidor no ha guardado el selfie con el palo selfie", com.nova3.client.movil.fotos.CamaraCliente.guardadas == 4);
            comprobarUltimaFoto(10, "226_foto_selfie_con_palo", 10);
        });
        // lo más lejos: el palo entero estirado
        paso("227_selfie_palo_largo", 30, () -> {
            for (int i = 0; i < 8; i++) pantallaMovil().mouseScrolled(0, 0, -1);
            PruebaCI.comprobar("con palo la rueda no llega a lo más lejos: " + com.nova3.client.movil.fotos.CamaraCliente.distancia,
                    Math.abs(com.nova3.client.movil.fotos.CamaraCliente.distancia - com.nova3.client.movil.fotos.CamaraCliente.DIST_MAX) < 1.0E-6D);
        });
        // lo suelta con el palo puesto: vuelve a la mano y avisa
        paso("228_selfie_palo_soltado", 30, () -> enServidor(sp -> sp.getInventory().setItem(1, ItemStack.EMPTY)));
        sin("palo_soltado_comprobar", 2, () -> {
            PruebaCI.comprobar("al soltar el palo sigue el selfie con palo", com.nova3.client.movil.fotos.CamaraCliente.modoSelfie() == com.nova3.movil.fotos.Selfies.MANO);
            double d = camaraDelJuego().distanceTo(mc.player.getEyePosition(1.0F));
            PruebaCI.comprobar("al soltar el palo la cámara sigue lejos: " + d, d < 1.4D);
        });
        sin("palo_salir", 10, () -> pantallaMovil().keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE, 0, 0));

        // vistos por otro: Beto (con una espada) y Cris (con su móvil rosa) con el palo, de frente, de lado y por detrás
        sin("palo_otros_preparar", 20, () -> {
            PruebaCI.comprobar("al salir del selfie no vuelve todo como estaba", mc.options.getCameraType() == CameraType.FIRST_PERSON
                    && com.nova3.client.movil.fotos.CamaraCliente.modoSelfie() == com.nova3.movil.fotos.Selfies.NADA);
            com.nova3.client.movil.fotos.CamaraCliente.selfie = false;
            mc.setScreen(null);
            enServidor(sp -> {
                BlockPos o = origenSelfie;
                var d = com.nova3.movil.fotos.DatosFotos.de(sp.server);
                com.nova3.movil.fotos.Fotos.borrar(sp, d.pagina(sp.getUUID(), Long.MAX_VALUE, 1).get(0).id);
                sp.teleportTo(sp.serverLevel(), o.getX() + 0.5D, ALTURA, o.getZ() + 0.5D, 0.0F, 8.0F);
            });
        });
        paso("229_palo_visto_de_frente", 30, () -> {
            mc.options.hideGui = true;
            delante(900009, beto, "Beto", 0.9D).setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD));
            delante(900010, cris, "Cris", -0.9D).setItemSlot(EquipmentSlot.MAINHAND, movilRosa());
            com.nova3.client.movil.fotos.SelfiesCliente.recibir(beto, com.nova3.movil.fotos.Selfies.PALO);
            com.nova3.client.movil.fotos.SelfiesCliente.recibir(cris, com.nova3.movil.fotos.Selfies.PALO);
        });
        paso("230_palo_visto_de_lado", 30, () -> enServidor(sp -> {
            BlockPos o = origenSelfie;
            sp.teleportTo(sp.serverLevel(), o.getX() + 4.5D, ALTURA, o.getZ() + 3.0D, 90.0F, 12.0F);
        }));
        paso("231_palo_visto_por_detras", 30, () -> enServidor(sp -> {
            BlockPos o = origenSelfie;
            sp.teleportTo(sp.serverLevel(), o.getX() + 2.0D, ALTURA + 0.5D, o.getZ() + 6.5D, 160.0F, 18.0F);
        }));
        sin("palo_fin", 5, () -> {
            com.nova3.client.movil.fotos.SelfiesCliente.recibir(beto, com.nova3.movil.fotos.Selfies.NADA);
            com.nova3.client.movil.fotos.SelfiesCliente.recibir(cris, com.nova3.movil.fotos.Selfies.NADA);
            mc.level.removeEntity(900009, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
            mc.level.removeEntity(900010, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
            mc.options.hideGui = false;
            enServidor(sp -> {
                BlockPos o = origenSelfie;
                sp.teleportTo(sp.serverLevel(), o.getX() + 0.5D, ALTURA, o.getZ() + 0.5D, 180.0F, 8.0F);
            });
        });
    }

    // ------------------------------------------------------------------ vídeos cortos (capturas 270–299)

    private static volatile String videoId = "";
    private static volatile long videoInicio, videoFin, videoPub = -1;
    private static int videoPos0;
    private static long videoT0;

    /** Prepara delante del jugador columnas de colores (lo que se graba) y deja a Ana con móvil. */
    private static void escenarioVideo(ServerPlayer sp) {
        ServerLevel l = sp.serverLevel();
        // la plataforma en el aire, por si los pasos de antes han dejado al jugador en otro sitio
        sp.setGameMode(GameType.CREATIVE);
        sp.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        sp.fallDistance = 0;
        BlockPos o = origen(sp);
        for (int x = -12; x <= 12; x++)
            for (int z = -12; z <= 12; z++) {
                l.setBlockAndUpdate(o.offset(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState());
                for (int y = 0; y < 7; y++) l.setBlockAndUpdate(o.offset(x, y, z), Blocks.AIR.defaultBlockState());
            }
        net.minecraft.world.level.block.Block[] lanas = {Blocks.RED_WOOL, Blocks.ORANGE_WOOL, Blocks.YELLOW_WOOL, Blocks.LIME_WOOL,
                Blocks.CYAN_WOOL, Blocks.LIGHT_BLUE_WOOL, Blocks.BLUE_WOOL, Blocks.PURPLE_WOOL, Blocks.MAGENTA_WOOL, Blocks.PINK_WOOL,
                Blocks.WHITE_WOOL, Blocks.BLACK_WOOL, Blocks.GREEN_WOOL, Blocks.BROWN_WOOL};
        for (int i = 0; i < lanas.length; i++)
            for (int y = 0; y < 1 + (i * 7) % 5; y++) l.setBlockAndUpdate(o.offset(i - 7, y, -6), lanas[i].defaultBlockState());
        for (int x = -3; x <= 3; x++) l.setBlockAndUpdate(o.offset(x, 0, -4), Blocks.GRASS_BLOCK.defaultBlockState());
        l.setBlockAndUpdate(o.offset(-1, 1, -4), Blocks.POPPY.defaultBlockState());
        l.setBlockAndUpdate(o.offset(1, 1, -4), Blocks.DANDELION.defaultBlockState());
        l.setDayTime(6000L);
        sp.getInventory().clearContent();
        sp.getInventory().setItem(0, new ItemStack(Movil.MOVIL));
        com.nova3.movil.chats.Agenda.revisar(sp);
        deMentira(sp, "Ana");
        mirar(sp, 8.0F);
        com.nova3.movil.fotos.Fotos.enviarEstado(sp, com.nova3.movil.fotos.Fotos.CAMARA.id());
        com.nova3.movil.fotos.Fotos.enviarEstado(sp, com.nova3.movil.fotos.Fotos.APP.id());
    }

    /**
     * Comprueba en el servidor el último vídeo guardado: que es un vídeo, que dura lo que se grabó, que sus fotogramas
     * no son negros ni lisos y que cambian (el jugador gira mientras graba). Deja entre las capturas una tira con
     * fotogramas repartidos por todo el vídeo, y el primero y el último a tamaño real.
     */
    private static void comprobarVideo(int duracionCliente) {
        java.io.File carpeta = new java.io.File(Minecraft.getInstance().gameDirectory, "screenshots");
        enServidor(sp -> {
            com.nova3.movil.fotos.DatosFotos d = com.nova3.movil.fotos.DatosFotos.de(sp.server);
            com.nova3.movil.fotos.DatosFotos.Foto f = d.pagina(sp.getUUID(), Long.MAX_VALUE, 1).get(0);
            PruebaCI.comprobar("lo último de la galería no es un vídeo", f.video());
            videoId = f.id;
            try {
                byte[] datos = java.nio.file.Files.readAllBytes(com.nova3.movil.fotos.Fotos.archivoVideo(sp.server, f.id));
                com.nova3.movil.fotos.VideoArchivo.Indice ix = com.nova3.movil.fotos.VideoArchivo.leer(datos, com.nova3.movil.fotos.Videos.limites());
                PruebaCI.comprobar("el vídeo guardado dura " + ix.duracion + " ms y se grabaron " + duracionCliente, ix.duracion == duracionCliente && f.duracion == ix.duracion);
                int n = ix.n();
                java.awt.image.BufferedImage primero = null, ultimo = null;
                int tiras = Math.min(8, n), minColores = Integer.MAX_VALUE;
                java.awt.image.BufferedImage tira = new java.awt.image.BufferedImage(tiras * (ix.ancho + 4), ix.alto + 4, java.awt.image.BufferedImage.TYPE_INT_RGB);
                for (int k = 0; k < tiras; k++) {
                    int i = tiras == 1 ? 0 : k * (n - 1) / (tiras - 1);
                    java.awt.image.BufferedImage img = com.nova3.movil.fotos.Imagenes.leerJpeg(ix.fotograma(datos, i), com.nova3.movil.fotos.Videos.MAX_LADO);
                    int[] v = variedad(img);
                    minColores = Math.min(minColores, v[0]);
                    com.nova3.Nova3.LOG.info("[PruebaCI] vídeo, fotograma {} (a los {} ms): {} colores, brillo {}", i, ix.tiempos[i], v[0], v[1]);
                    PruebaCI.comprobar("el fotograma " + i + " del vídeo ha salido negro o casi liso: " + v[0] + " colores, brillo " + v[1],
                            v[0] >= 60 && v[1] > 25 && v[1] < 245);
                    tira.getGraphics().drawImage(img, 2 + k * (ix.ancho + 4), 2, null);
                    if (k == 0) primero = img;
                    ultimo = img;
                }
                // el jugador ha girado mientras grababa: el primero y el último no pueden ser iguales
                int[] a = com.nova3.movil.fotos.Imagenes.enteros(primero), b = com.nova3.movil.fotos.Imagenes.enteros(ultimo);
                long dif = 0;
                for (int i = 0; i < a.length; i++)
                    dif += Math.abs(((a[i] >> 16) & 0xFF) - ((b[i] >> 16) & 0xFF)) + Math.abs(((a[i] >> 8) & 0xFF) - ((b[i] >> 8) & 0xFF)) + Math.abs((a[i] & 0xFF) - (b[i] & 0xFF));
                double media = dif / (3.0D * a.length);
                StringBuilder tiempos = new StringBuilder();
                for (int i = 0; i < n; i++) tiempos.append(i == 0 ? "" : ",").append(ix.tiempos[i]);
                com.nova3.Nova3.LOG.info("[PruebaCI] vídeo {}: {}x{}, {} fotogramas en {} ms, {} KB, diferencia primero-último {}; tiempos: {}",
                        f.id, ix.ancho, ix.alto, n, ix.duracion, datos.length / 1024, String.format("%.1f", media), tiempos);
                PruebaCI.comprobar("el vídeo tiene muy pocos fotogramas: " + n, n >= 3);
                PruebaCI.comprobar("el primer y el último fotograma son iguales (¿vídeo congelado?): diferencia " + media, media > 4);
                PruebaCI.comprobar("el vídeo no tiene el formato del visor (3:4): " + ix.ancho + "x" + ix.alto, Math.abs(ix.ancho * 4 - ix.alto * 3) <= 8);
                carpeta.mkdirs();
                javax.imageio.ImageIO.write(tira, "png", new java.io.File(carpeta, "272_video_tira.png"));
                javax.imageio.ImageIO.write(primero, "png", new java.io.File(carpeta, "273_video_primer_fotograma.png"));
                javax.imageio.ImageIO.write(ultimo, "png", new java.io.File(carpeta, "274_video_ultimo_fotograma.png"));
            } catch (Exception e) {
                throw new IllegalStateException("no se puede leer el vídeo " + f.id + ": " + e);
            }
        });
    }

    /**
     * Mira en lo último que se ha dibujado que las fotos (y vídeos) de las burbujas del chat abierto se ven de verdad:
     * cuenta sus colores, como con los fotogramas de un vídeo. Un rectángulo oscuro con un glifo encima tiene dos o tres.
     */
    private static void comprobarFotosDelChat(String captura) {
        if (!(pantallaMovil().vista() instanceof com.nova3.client.movil.chats.VistaChat v))
            throw new IllegalStateException("no está abierto un chat sino " + pantallaMovil().vista());
        java.util.List<int[]> zonas = v.zonasFotos();
        PruebaCI.comprobar("en " + captura + " no se ve entera ninguna foto en el chat", !zonas.isEmpty());
        try (com.mojang.blaze3d.platform.NativeImage img = net.minecraft.client.Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget())) {
            for (int[] z : zonas) {
                int[] r = pantallaMovil().enVentana(z[0], z[1], z[2], z[3]);
                boolean[] visto = new boolean[1 << 15];
                int distintos = 0;
                for (int y = Math.max(0, r[1] + 2); y < Math.min(img.getHeight(), r[3] - 2); y++)
                    for (int x = Math.max(0, r[0] + 2); x < Math.min(img.getWidth(), r[2] - 2); x++) {
                        int c = img.getPixelRGBA(x, y), k = (((c & 0xFF) >> 3) << 10) | ((((c >> 8) & 0xFF) >> 3) << 5) | (((c >> 16) & 0xFF) >> 3);
                        if (!visto[k]) {
                            visto[k] = true;
                            distintos++;
                        }
                    }
                com.nova3.Nova3.LOG.info("[PruebaCI] {}: foto de burbuja en ({}, {}) {}x{}: {} colores", captura, z[0], z[1], z[2], z[3], distintos);
                PruebaCI.comprobar("en " + captura + " una foto del chat sale lisa (" + distintos + " colores): no se ve la foto", distintos >= 40);
            }
        }
    }

    /** Un vídeo que está en el índice pero sin su archivo (con la miniatura de otro): el servidor no lo puede mandar. */
    private static final String VIDEO_SIN_ARCHIVO = "fedcba9876543210";

    private static void videos() {
        final int w = com.nova3.client.movil.Vista.W, h = com.nova3.client.movil.Vista.H, arriba = com.nova3.client.movil.Vista.ARRIBA;
        sin("video_preparar", 60, () -> {
            Minecraft.getInstance().setScreen(null);
            com.nova3.client.movil.fotos.CamaraCliente.video = false;
            com.nova3.client.movil.fotos.CamaraCliente.selfie = false;
            com.nova3.client.movil.fotos.CamaraCliente.filtro = com.nova3.client.movil.fotos.Filtro.NORMAL;
            enServidor(Pasos::escenarioVideo);
        });
        // V cambia la cámara a vídeo: el selector de abajo lo dice y el disparador se pone rojo
        paso("270_video_modo", 20, () -> {
            abrirApp("camara");
            pantallaMovil().keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_V, 0, 0);
            PruebaCI.comprobar("V no pasa la cámara a vídeo", com.nova3.client.movil.fotos.CamaraCliente.video);
        });
        sin("video_empezar", 2, () -> {
            PruebaCI.comprobar("no se puede empezar a grabar", com.nova3.client.movil.fotos.GrabadoraCliente.listo());
            // un clic con la mira puesta empieza a grabar (y no se suelta: se para con otro clic)
            pantallaMovil().mouseClicked(0, 0, 0);
            videoInicio = System.currentTimeMillis();
            PruebaCI.comprobar("el clic no empieza a grabar", com.nova3.client.movil.fotos.GrabadoraCliente.grabando());
        });
        // mientras graba, el jugador va girando (para que los fotogramas cambien)
        for (int i = 0; i < 6; i++) {
            Runnable girar = () -> {
                var p = Minecraft.getInstance().player;
                p.setYRot(p.getYRot() + 9.0F);
                PruebaCI.comprobar("la grabación se ha parado sola", com.nova3.client.movil.fotos.GrabadoraCliente.grabando());
            };
            if (i == 3) paso("271_video_grabando", 8, girar);
            else sin("video_girar_" + i, 8, girar);
        }
        sin("video_parar", 5, () -> {
            pantallaMovil().mouseClicked(0, 0, 0);
            videoFin = System.currentTimeMillis();
            PruebaCI.comprobar("el segundo clic no para de grabar", !com.nova3.client.movil.fotos.GrabadoraCliente.grabando());
        });
        sin("video_subiendo", 120, () -> {});
        sin("video_comprobar", 5, () -> {
            var r = com.nova3.client.movil.fotos.GrabadoraCliente.ultimo;
            PruebaCI.comprobar("no se ha grabado el vídeo", r != null);
            long real = videoFin - videoInicio;
            com.nova3.Nova3.LOG.info("[PruebaCI] vídeo en el cliente: {}x{}, {} fotogramas, {} ms grabados de {} ms de reloj, {} KB, {} huecos saltados, juego a {} FPS, "
                            + "colores mín {}, brillo {}, copia {} ms de media ({} máx), lectura {} ms ({} máx)",
                    r.ancho(), r.alto(), r.fotogramas(), r.duracion(), real, r.bytes() / 1024, r.saltados(), r.fpsJuego(), r.coloresMin(), r.brilloMedio(),
                    String.format("%.2f", r.msCopiaMedia()), String.format("%.2f", r.msCopiaMax()), String.format("%.2f", r.msLecturaMedia()), String.format("%.2f", r.msLecturaMax()));
            PruebaCI.comprobar("el servidor no ha guardado el vídeo", com.nova3.client.movil.fotos.GrabadoraCliente.guardados == 1);
            PruebaCI.comprobar("al parar de grabar no se suelta lo de la tarjeta gráfica", !com.nova3.client.movil.fotos.GrabadoraCliente.tieneRecursos());
            // empieza en el primer fotograma dibujado tras el clic: puede quedarse corto en lo que tarda uno
            PruebaCI.comprobar("el vídeo dura " + r.duracion() + " ms y se grabó durante " + real + " ms", r.duracion() <= real + 150 && r.duracion() >= real - 1000);
            PruebaCI.comprobar("el vídeo ha salido negro o liso en el cliente: " + r.coloresMin() + " colores, brillo " + r.brilloMedio(),
                    r.coloresMin() >= 60 && r.brilloMedio() > 25 && r.brilloMedio() < 245);
            comprobarVideo(r.duracion());
        });
        // en la galería: con su icono y lo que dura
        paso("275_galeria_con_video", 60, () -> {
            Minecraft.getInstance().setScreen(null);
            abrirApp("fotos");
        });
        paso("276_video_reproduciendo", 30, () -> {
            var primero = com.nova3.client.movil.fotos.FotosCliente.GALERIA.values().iterator().next();
            PruebaCI.comprobar("lo primero de la galería no es el vídeo", primero.video() && primero.id().equals(videoId));
            pantallaMovil().vista().clic(20, arriba + 12 + 20, 0);
            PruebaCI.comprobar("tocar el vídeo no lo abre", pantallaMovil().vista() instanceof com.nova3.client.movil.fotos.VistaFoto v && v.duracion > 0);
        });
        // se reproduce a su velocidad: lo que avanza es lo que pasa en el reloj
        sin("video_medir", 2, () -> {
            var rep = com.nova3.client.movil.fotos.VideosCliente.hay("vista:" + videoId);
            PruebaCI.comprobar("el vídeo no ha llegado o no se reproduce", rep != null && rep.listo() && !rep.roto());
            rep.ir(0);
            if (!rep.reproduciendo()) rep.alternar();
            videoPos0 = rep.posicion();
            videoT0 = net.minecraft.Util.getMillis();
        });
        paso("277_video_a_mitad", 16, () -> {});
        sin("video_medido", 2, () -> {
            var rep = com.nova3.client.movil.fotos.VideosCliente.hay("vista:" + videoId);
            long reloj = net.minecraft.Util.getMillis() - videoT0;
            int avanzado = rep.posicion() - videoPos0;
            com.nova3.Nova3.LOG.info("[PruebaCI] reproducción: {} ms de vídeo en {} ms de reloj, {} fotogramas distintos enseñados", avanzado, reloj, rep.cambios());
            if (rep.reproduciendo())
                PruebaCI.comprobar("el vídeo va a otra velocidad: " + avanzado + " ms de vídeo en " + reloj + " ms", Math.abs(avanzado - reloj) <= 200 + reloj / 8);
            PruebaCI.comprobar("el vídeo no cambia de fotograma al reproducirse", rep.cambios() >= 3);
        });
        // pausa con el botón de abajo a la izquierda
        paso("278_video_pausa", 10, () -> {
            var v = (com.nova3.client.movil.fotos.VistaFoto) pantallaMovil().vista();
            int y = h - com.nova3.client.movil.Vista.ABAJO - 18 - 8 - 16 + 2;
            v.clic(10, y + 6, 0);
            PruebaCI.comprobar("el botón de pausa no para el vídeo", !v.reproductor().reproduciendo());
        });
        // mandarlo a un chat, como una foto
        paso("279_chat_con_video", 50, () -> {
            pantallaMovil().vista().clic(w / 2.0, h - com.nova3.client.movil.Vista.ABAJO - 10, 0);
            PruebaCI.comprobar("no se abre la lista de chats para mandar el vídeo", pantallaMovil().vista() instanceof com.nova3.client.movil.fotos.VistaElegirChat);
            ((com.nova3.client.movil.fotos.VistaElegirChat) pantallaMovil().vista()).mandar(chatLlamado("Ana"));
        });
        sin("video_en_chat", 2, () -> {
            var conv = com.nova3.client.movil.chats.ChatsCliente.conversacion(chatLlamado("Ana"));
            var m = conv.mensajes.lastEntry().getValue();
            PruebaCI.comprobar("en el chat no está mi vídeo", m.tipoAdjunto().equals("foto") && m.adjunto().getString("id").equals(videoId)
                    && m.adjunto().getInt("duracion") > 0);
            // lo que se ha visto en la captura 279: la miniatura del vídeo, con su insignia, no un rectángulo liso
            comprobarFotosDelChat("279_chat_con_video");
            enServidor(sp -> {
                com.nova3.movil.minegram.Minegram.reiniciarTopes();
                String motivo = com.nova3.movil.minegram.Minegram.publicar(sp, videoId, "Mi primer vídeo en Minegram");
                PruebaCI.comprobar("no puedo publicar mi vídeo: " + motivo, motivo == null);
                videoPub = com.nova3.movil.minegram.DatosMinegram.de(sp.server).deFoto(videoId).n;
            });
        });
        // en Minegram, abierto, se ve en bucle
        paso("280_minegram_video", 60, () -> {
            PruebaCI.comprobar("no se ha publicado el vídeo", videoPub >= 0);
            Minecraft.getInstance().setScreen(null);
            abrirVista(new com.nova3.client.movil.minegram.VistaPublicacion(videoPub));
        });
        paso("281_minegram_video_bucle", 110, () -> {
            var rep = com.nova3.client.movil.fotos.VideosCliente.hay("pub:" + videoPub);
            PruebaCI.comprobar("en Minegram el vídeo no se reproduce", rep != null && rep.listo() && rep.bucle);
            // casi al final: en lo que queda de paso tiene que acabar y volver a empezar
            rep.ir(0.85D);
        });
        sin("video_bucle", 2, () -> {
            var rep = com.nova3.client.movil.fotos.VideosCliente.hay("pub:" + videoPub);
            PruebaCI.comprobar("en Minegram el vídeo no vuelve a empezar al acabar", rep != null && rep.vueltas() >= 1 && rep.reproduciendo());
        });
        paso("282_minegram_inicio_video", 60, () -> {
            Minecraft.getInstance().setScreen(null);
            abrirApp("minegram");
        });
        // en la lista de chats, lo último con Ana es un vídeo: «Vídeo», no «Foto»
        paso("283_chats_lista_video", 20, () -> {
            Minecraft.getInstance().setScreen(null);
            abrirApp("chats");
            var r = com.nova3.client.movil.chats.ChatsCliente.CHATS.get(chatLlamado("Ana"));
            PruebaCI.comprobar("en la lista de chats lo último con Ana no sale como vídeo: " + (r == null ? null : r.ultimoTipo()),
                    r != null && r.ultimoTipo().equals(com.nova3.movil.fotos.Videos.TIPO));
        });
        // un vídeo que el servidor no puede mandar: «no se puede ver», sin quedarse esperando para siempre
        sin("video_sin_archivo", 5, () -> enServidor(sp -> {
            com.nova3.movil.fotos.DatosFotos d = com.nova3.movil.fotos.DatosFotos.de(sp.server);
            java.nio.file.Path carpeta = com.nova3.movil.fotos.DatosFotos.carpeta(sp.server);
            try {
                java.nio.file.Files.copy(carpeta.resolve(videoId + ".min.jpg"), carpeta.resolve(VIDEO_SIN_ARCHIVO + ".min.jpg"),
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (java.io.IOException e) {
                throw new IllegalStateException("no se puede copiar la miniatura: " + e);
            }
            com.nova3.movil.fotos.DatosFotos.Foto v = d.foto(videoId);
            d.nueva(VIDEO_SIN_ARCHIVO, sp.getUUID(), System.currentTimeMillis(), 200_000, v.ancho, v.alto, v.duracion);
        }));
        paso("284_video_no_se_puede_ver", 40, () -> abrirVista(new com.nova3.client.movil.fotos.VistaFoto(VIDEO_SIN_ARCHIVO, 360, 480,
                System.currentTimeMillis(), true, "", 3000)));
        sin("video_sin_archivo_fin", 2, () -> {
            var rep = com.nova3.client.movil.fotos.VideosCliente.hay("vista:" + VIDEO_SIN_ARCHIVO);
            PruebaCI.comprobar("de un vídeo que el servidor no puede mandar no se dice nada", rep != null && rep.roto()
                    && com.nova3.client.movil.fotos.FotosCliente.sinVideo(VIDEO_SIN_ARCHIVO));
            Minecraft.getInstance().setScreen(null);
            enServidor(sp -> {
                com.nova3.movil.fotos.DatosFotos d = com.nova3.movil.fotos.DatosFotos.de(sp.server);
                com.nova3.movil.fotos.DatosFotos.Foto v = d.foto(VIDEO_SIN_ARCHIVO);
                if (v != null) d.quitar(v);
                try {
                    java.nio.file.Files.deleteIfExists(com.nova3.movil.fotos.DatosFotos.carpeta(sp.server).resolve(VIDEO_SIN_ARCHIVO + ".min.jpg"));
                } catch (java.io.IOException ignorada) {
                }
            });
        });
        sin("videos_fin", 5, () -> Minecraft.getInstance().setScreen(null));
    }
}
