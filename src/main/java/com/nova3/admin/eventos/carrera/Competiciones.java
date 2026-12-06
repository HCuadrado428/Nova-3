package com.nova3.admin.eventos.carrera;

import com.nova3.Nova3;
import com.nova3.admin.Panel;
import com.nova3.admin.PanelRed;
import com.nova3.admin.Rangos;
import com.nova3.admin.eventos.Eventos;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * La búsqueda del tesoro y la carrera: registra el cofre del tesoro (solo el bloque: no tiene objeto), las opciones de
 * la configuración y lo que se puede hacer desde la sección Eventos del panel además de lanzar y parar (poner y quitar
 * cofres, mandar pistas, marcar el recorrido). Como todo lo del panel, solo llega si el jugador puede usar la sección
 * ({@code Panel.puede}), y aun así se mira lo que trae.
 */
public final class Competiciones {

    private Competiciones() {}

    public static CofreTesoro COFRE;

    /** Lo llama {@code Eventos.registrar()}, después de apuntar los dos eventos. */
    public static void registrar() {
        COFRE = Registry.register(BuiltInRegistries.BLOCK, Nova3.id("cofre_tesoro"), new CofreTesoro(BlockBehaviour.Properties.of()
                .mapColor(MapColor.GOLD).strength(-1.0F, 3600000.0F).noLootTable().pushReaction(PushReaction.BLOCK)
                .sound(SoundType.WOOD).noOcclusion().lightLevel(s -> 7)));
        Premio.alRegistrar();
        com.nova3.config.Config.SERVIDOR.definirEntero(Competicion.MAX_MINUTOS, 30, 1, 180,
                "Búsqueda y carrera: cuántos minutos pueden durar como mucho");
        Busqueda.EVENTO.alRegistrar();
        Carrera.EVENTO.alRegistrar();
        // el cofre del tesoro solo lo rompe, en creativo, quien tiene la sección Eventos
        PlayerBlockBreakEvents.BEFORE.register((mundo, jugador, pos, estado, be) ->
                !(estado.getBlock() instanceof CofreTesoro) || CofreTesoro.puedeRomper(jugador));

        PanelRed.alRecibir(Panel.EVENTOS, "busqueda_poner", (j, b) -> {
            String mal = Busqueda.EVENTO.poner(j);
            contestar(j, Busqueda.ID, mal);
            Eventos.sincronizar(j.server);
            Rangos.exigir(mal == null, "no se pone el cofre: " + mal);
        });
        PanelRed.alRecibir(Panel.EVENTOS, "busqueda_quitar", (j, b) -> {
            int n = Busqueda.EVENTO.quitar(j, b.readBoolean());
            contestar(j, Busqueda.ID, n > 0 ? null : "evento.nova3.busqueda.nada_que_quitar");
            Eventos.sincronizar(j.server);
            Rangos.exigir(n > 0, "no había cofres que quitar");
        });
        PanelRed.alRecibir(Panel.EVENTOS, "busqueda_pista", (j, b) -> {
            String texto = Rangos.limpiar(b.readUtf(Busqueda.MAX_PISTA * 4), Busqueda.MAX_PISTA, false);
            if (texto == null) contestar(j, Busqueda.ID, "evento.nova3.busqueda.pista_no_vale");
            Rangos.exigir(texto != null, "la pista no vale");
            String mal = Busqueda.EVENTO.pista(j, texto);
            contestar(j, Busqueda.ID, mal);
            Rangos.exigir(mal == null, "no se manda la pista: " + mal);
        });
        PanelRed.alRecibir(Panel.EVENTOS, "carrera_marcar", (j, b) -> {
            String mal = Carrera.EVENTO.marcar(j, b.readVarInt());
            contestar(j, Carrera.ID, mal);
            Eventos.sincronizar(j.server);
            Rangos.exigir(mal == null, "no se marca el punto: " + mal);
        });
        PanelRed.alRecibir(Panel.EVENTOS, "carrera_borrar", (j, b) -> {
            boolean hecho = Carrera.EVENTO.borrar(j);
            contestar(j, Carrera.ID, hecho ? null : "evento.nova3.carrera.nada_que_borrar");
            Eventos.sincronizar(j.server);
            Rangos.exigir(hecho, "no había recorrido que borrar");
        });
    }

    /** Le dice al panel de quien lo pidió cómo ha ido (lo enseña la vista del evento, como el resultado de lanzarlo). */
    private static void contestar(net.minecraft.server.level.ServerPlayer j, String id, String motivo) {
        PanelRed.enviar(j, Panel.EVENTOS, "resultado", b -> {
            b.writeUtf(id);
            b.writeUtf(motivo == null ? "" : motivo);
        });
    }
}
