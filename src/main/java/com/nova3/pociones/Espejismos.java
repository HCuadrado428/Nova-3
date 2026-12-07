package com.nova3.pociones;

import com.nova3.admin.Panel;
import com.nova3.admin.Vanish;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/**
 * Espejismo: quien lo lleva se ve, para los demás, como otro jugador conectado elegido al azar (su piel y el nombre de
 * encima de la cabeza; el chat y el tabulador no cambian). Lo elige el servidor y lo reparte en el estado
 * ({@link EstadoPociones#ESPEJO}). Solo para jugadores. Nadie se disfraza de un admin (op o con un rango que da alguna
 * sección del panel) ni de alguien en vanish (si entra en vanish, se deja de imitar al momento), y un admin en vanish
 * no se disfraza (ya está escondido de otra manera).
 */
public final class Espejismos {

    private Espejismos() {}

    /** Cada cuántos tics se mira si el imitado sigue valiendo (si se ha ido, entra en vanish...). */
    public static final int REVISAR = 20;

    /** Quién está conectado. Solo se cambia en las pruebas. */
    public static Function<MinecraftServer, Collection<ServerPlayer>> conectados = s -> s.getPlayerList().getPlayers();

    /** A quién imita en este tic (o null): el de antes si sigue valiendo, o uno nuevo al azar. */
    static UUID decidir(LivingEntity e, DatosPociones datos) {
        if (!(e instanceof ServerPlayer j) || !TicPociones.tiene(j, Pociones.ESPEJISMO) || Vanish.esta(j)) return null;
        UUID antes = EstadoPociones.espejo(j);
        // si el imitado entra en vanish (o se va), se deja de imitar en el mismo tic, sin esperar a la revisión
        if (antes != null && !sigueValiendo(j, antes)) antes = null;
        if (antes != null && datos.esperaEspejismo-- > 0) return antes;
        datos.esperaEspejismo = REVISAR;
        List<ServerPlayer> validos = validos(j);
        for (ServerPlayer o : validos)
            if (o.getUUID().equals(antes)) return antes;
        return validos.isEmpty() ? null : validos.get(j.getRandom().nextInt(validos.size())).getUUID();
    }

    /** De quién se puede disfrazar: otro jugador conectado, que no esté en vanish ni de espectador y que no sea admin. */
    public static List<ServerPlayer> validos(ServerPlayer j) {
        List<ServerPlayer> l = new ArrayList<>();
        if (j.server == null) return l;
        for (ServerPlayer o : conectados.apply(j.server))
            if (vale(j, o)) l.add(o);
        return l;
    }

    /** Si ese puede ser el imitado: ni él mismo, ni en vanish, ni espectador, ni op, ni con un rango que dé el panel. */
    private static boolean vale(ServerPlayer j, ServerPlayer o) {
        return !o.getUUID().equals(j.getUUID()) && !Vanish.esta(o) && !o.isSpectator() && !Panel.esOp.test(o) && Panel.secciones(o).isEmpty();
    }

    /** Si el que imita ahora sigue conectado y sin vanish (barato: se mira en cada tic). */
    private static boolean sigueValiendo(ServerPlayer j, UUID imitado) {
        if (j.server == null) return false;
        for (ServerPlayer o : conectados.apply(j.server))
            if (o.getUUID().equals(imitado)) return !Vanish.esta(o) && !o.isSpectator();
        return false;
    }
}
