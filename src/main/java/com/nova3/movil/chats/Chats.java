package com.nova3.movil.chats;

import com.nova3.movil.AppMovil;
import com.nova3.movil.Apps;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;

/** Los chats del móvil (por hacer: de momento solo está lo justo para que las pruebas compilen). */
public final class Chats {

    private Chats() {}

    public static final AppMovil APP = Apps.registrar(new AppMovil("chats", 1));

    public static final int POR_PAGINA = 25, MAX_NOMBRE_GRUPO = 24, RESUMEN_TEXTO = 40;
    public static final String LARGO = "movil.chats.mensaje_largo", HISTORIAL = "movil.chats.mensajes_por_chat",
            GENTE = "movil.chats.gente_por_grupo", GRUPOS = "movil.chats.grupos_por_jugador";

    public static BiPredicate<ServerPlayer, UUID> permisoAbrir = (quien, aQuien) -> true;

    public static void registrar() {}

    public static boolean puedeAbrirChat(ServerPlayer a, UUID b) {
        return false;
    }

    public static Chat abrirPrivado(ServerPlayer a, UUID b) {
        return null;
    }

    public static Chat crearGrupo(ServerPlayer a, String nombre, List<UUID> gente) {
        return null;
    }

    public static boolean enviar(ServerPlayer a, int chat, String texto) {
        return false;
    }

    public static Mensaje escribir(MinecraftServer servidor, Chat c, UUID autor, String nombreAutor, String texto, CompoundTag adjunto) {
        return null;
    }

    public static boolean salir(ServerPlayer a, int chat) {
        return false;
    }

    public static boolean anadir(ServerPlayer a, int chat, UUID quien) {
        return false;
    }

    public static boolean quitar(ServerPlayer a, int chat, UUID quien) {
        return false;
    }

    public static boolean marcarLeido(ServerPlayer a, int chat) {
        return false;
    }

    public static boolean enviarPagina(ServerPlayer a, int chat, long antesDe) {
        return false;
    }

    public static boolean enviarMiembros(ServerPlayer a, int chat) {
        return false;
    }

    public static void alEntrar(ServerPlayer j) {}

    public static String limpiar(String texto) {
        return texto;
    }
}
