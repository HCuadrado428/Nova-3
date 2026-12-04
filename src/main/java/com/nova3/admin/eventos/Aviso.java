package com.nova3.admin.eventos;

import com.nova3.Nova3;
import com.nova3.admin.Rangos;
import net.minecraft.ChatFormatting;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * «Aviso a todos»: un texto corto que les sale en grande en la pantalla a todos los conectados, y además se queda
 * en el chat. Si el texto es muy corto va de título; si no, de subtítulo bajo la palabra «Aviso» (un título largo no
 * cabe en la pantalla).
 */
public final class Aviso implements Evento {

    public static final String ID = "aviso";
    /** Lo máximo que mide un aviso, y hasta qué largo sale como título. */
    public static final int MAX_TEXTO = 32, MAX_TITULO = 14;
    /** Tics que tienen que pasar entre un aviso y el siguiente. */
    public static final int ESPERA = 40;

    private int ultimo = -ESPERA;

    @Override
    public String id() {
        return ID;
    }

    @Override
    public int orden() {
        return 20;
    }

    @Override
    public String lanzar(ServerPlayer quien, FriendlyByteBuf datos) {
        // el texto pasa el mismo filtro que los nombres de rango: sin colores, sin saltos y con algo que se vea
        String texto = Rangos.limpiar(datos.readUtf(MAX_TEXTO * 4), MAX_TEXTO, false);
        if (texto == null) return "evento.nova3.aviso.no_vale";
        MinecraftServer s = quien.server;
        int ahora = s.getTickCount();
        if (ahora - ultimo >= 0 && ahora - ultimo < ESPERA) return "evento.nova3.aviso.espera";
        ultimo = ahora;

        boolean grande = texto.length() <= MAX_TITULO;
        Component titulo = grande ? Component.literal(texto).withStyle(ChatFormatting.GOLD)
                : Component.translatable("evento.nova3.aviso.titulo").withStyle(ChatFormatting.GOLD);
        Component debajo = grande ? Component.translatable("evento.nova3.aviso.de_la_administracion").withStyle(ChatFormatting.GRAY)
                : Component.literal(texto);
        Component enChat = Component.translatable("evento.nova3.aviso.chat", texto).withStyle(ChatFormatting.GOLD);
        for (ServerPlayer j : Eventos.conectados.apply(s)) {
            Eventos.titulo(j, titulo, debajo, 10, 80, 20);
            j.sendSystemMessage(enChat);
        }
        Nova3.LOG.info("Evento: {} ha mandado el aviso «{}»", quien.getGameProfile().getName(), texto);
        return null;
    }

    @Override
    public void alCerrar(MinecraftServer s) {
        ultimo = -ESPERA;
    }
}
