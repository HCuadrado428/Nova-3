package com.nova3.admin.eventos;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Un evento de los que se lanzan desde la sección «Eventos» del panel de admins. Cada evento es una clase aparte que
 * se apunta con {@link Eventos#registrar(Evento)}: no sabe nada de los demás ni de la pantalla.
 *
 * <p>Quien llega a {@link #lanzar} y {@link #parar} ya tiene permiso para usar la sección (lo ha comprobado la red del
 * panel), pero lo que trae dentro lo ha escrito un cliente: <b>hay que validarlo todo</b>.
 */
public interface Evento {

    /** Su nombre interno, en minúsculas ({@code pinata}): va en la red y en la configuración ({@code eventos.<id>.activo}). */
    String id();

    /** Dónde sale en la lista de eventos (de menor a mayor). */
    int orden();

    /**
     * Lo lanza con lo que manda el panel.
     *
     * @return null si se ha lanzado; si no, la clave de idioma del motivo, que el panel le enseña a quien lo pidió
     */
    String lanzar(ServerPlayer quien, FriendlyByteBuf datos);

    /** Lo para antes de tiempo. @return si había algo que parar */
    default boolean parar(ServerPlayer quien) {
        return false;
    }

    /** Una vez por tic del servidor. */
    default void tic(MinecraftServer servidor) {}

    /** El servidor se apaga: no puede quedar nada a medias. */
    default void alCerrar(MinecraftServer servidor) {}

    /** Lo que el panel enseña de cómo va (si está en marcha, cuánto queda...). Lo lee la vista del evento en el cliente. */
    default void estado(FriendlyByteBuf datos) {}

    /** Un número que cambia cuando cambia lo que escribe {@link #estado}: solo entonces se vuelve a mandar. */
    default int firma() {
        return 0;
    }
}
