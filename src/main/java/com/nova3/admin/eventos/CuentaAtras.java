package com.nova3.admin.eventos;

import com.nova3.Nova3;
import com.nova3.config.Config;
import net.minecraft.ChatFormatting;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;

/**
 * «Cuenta atrás»: tantos segundos a la vista de todos. Arriba sale una barra con lo que queda; los últimos segundos
 * salen además en grande, uno a uno, y al llegar a cero, «¡Ya!». Lanzar otra sustituye a la que hubiera, pero no en
 * ráfaga: como con el aviso, entre un lanzamiento y el siguiente hay que esperar un momento ({@link #ESPERA}).
 */
public final class CuentaAtras implements Evento {

    public static final String ID = "cuenta";
    public static final CuentaAtras EVENTO = new CuentaAtras();
    /** Lo mínimo que dura una cuenta atrás y cuántos segundos del final salen en grande. */
    public static final int MINIMO = 3, EN_GRANDE = 5;

    /** Tics que tienen que pasar entre una cuenta atrás y la siguiente. */
    public static final int ESPERA = 40;

    private static final String MAXIMO = "eventos.cuenta.maximo";

    private int quedan, total;
    /** Los tics que faltan para poder lanzar otra. */
    private int espera;
    private ServerBossEvent barra;

    private CuentaAtras() {}

    @Override
    public String id() {
        return ID;
    }

    @Override
    public int orden() {
        return 30;
    }

    void alRegistrar() {
        Config.SERVIDOR.definirEntero(MAXIMO, 300, 10, 3600, "Cuenta atrás: cuántos segundos puede durar como mucho");
    }

    /** Lo máximo que puede durar, en segundos. */
    public static int maximo() {
        return Config.SERVIDOR.entero(MAXIMO);
    }

    public boolean enMarcha() {
        return quedan > 0;
    }

    /** Los tics que quedan. */
    public int quedan() {
        return quedan;
    }

    @Override
    public String lanzar(ServerPlayer quien, FriendlyByteBuf datos) {
        int segundos = datos.readVarInt();
        if (segundos < MINIMO || segundos > maximo()) return "evento.nova3.cuenta.no_vale";
        if (espera > 0) return "evento.nova3.cuenta.espera";
        espera = ESPERA;
        MinecraftServer s = quien.server;
        quitarBarra();
        total = quedan = segundos * 20;
        barra = new ServerBossEvent(textoBarra(), BossEvent.BossBarColor.WHITE, BossEvent.BossBarOverlay.PROGRESS);
        for (ServerPlayer j : Eventos.conectados.apply(s)) barra.addPlayer(j);
        Nova3.LOG.info("Evento: {} ha lanzado una cuenta atrás de {} s", quien.getGameProfile().getName(), segundos);
        return null;
    }

    @Override
    public boolean parar(ServerPlayer quien) {
        if (quedan <= 0) return false;
        quedan = 0;
        quitarBarra();
        return true;
    }

    @Override
    public void alCerrar(MinecraftServer s) {
        quedan = 0;
        espera = 0;
        quitarBarra();
    }

    private void quitarBarra() {
        if (barra != null) barra.removeAllPlayers();
        barra = null;
    }

    private Component textoBarra() {
        return Component.translatable("evento.nova3.cuenta.barra", (quedan + 19) / 20);
    }

    @Override
    public void tic(MinecraftServer s) {
        if (espera > 0) espera--;
        if (quedan <= 0) return;
        quedan--;
        if (quedan % 20 != 0) return;
        int segundos = quedan / 20;
        if (segundos == 0) {
            quitarBarra();
            Component ya = Component.translatable("evento.nova3.cuenta.ya").withStyle(ChatFormatting.GREEN);
            for (ServerPlayer j : Eventos.conectados.apply(s)) {
                Eventos.titulo(j, ya, null, 0, 30, 15);
                j.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.MASTER, 0.8F, 1.0F);
            }
            return;
        }
        barra.setName(textoBarra());
        barra.setProgress(Math.max(0F, Math.min(1F, quedan / (float) total)));
        Component numero = segundos <= EN_GRANDE ? Component.literal(String.valueOf(segundos)).withStyle(ChatFormatting.YELLOW) : null;
        for (ServerPlayer j : Eventos.conectados.apply(s)) {
            barra.addPlayer(j);
            if (numero == null) continue;
            Eventos.titulo(j, numero, null, 0, 25, 5);
            j.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.MASTER, 0.6F, 1.0F);
        }
    }

    @Override
    public void estado(FriendlyByteBuf b) {
        b.writeVarInt(maximo());
        b.writeVarInt(quedan);
    }

    @Override
    public int firma() {
        return (quedan + 19) / 20;
    }
}
