package com.nova3.movil.chats;

import com.nova3.movil.AppMovil;
import com.nova3.movil.Apps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/** La agenda del móvil (por hacer: de momento solo está lo justo para que las pruebas compilen). */
public final class Agenda {

    private Agenda() {}

    public static final AppMovil APP = Apps.registrar(new AppMovil("agenda", 3));

    public static void registrar() {}

    public static void revisar(ServerPlayer j) {}

    public static void sale(ServerPlayer j) {}

    public static boolean conMovil(MinecraftServer servidor, UUID quien) {
        return false;
    }

    public static boolean conectado(UUID quien) {
        return false;
    }

    public static void enviarLista(ServerPlayer j) {}
}
