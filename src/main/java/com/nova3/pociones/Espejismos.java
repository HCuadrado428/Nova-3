package com.nova3.pociones;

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
 * ({@link EstadoPociones#ESPEJO}). Solo para jugadores. Con el vanish: nadie se disfraza de un admin en vanish, y un
 * admin en vanish no se disfraza (ya está escondido de otra manera).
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
        if (antes != null && datos.esperaEspejismo-- > 0) return antes;
        datos.esperaEspejismo = REVISAR;
        List<ServerPlayer> validos = validos(j);
        for (ServerPlayer o : validos)
            if (o.getUUID().equals(antes)) return antes;
        return validos.isEmpty() ? null : validos.get(j.getRandom().nextInt(validos.size())).getUUID();
    }

    /** De quién se puede disfrazar: otro jugador conectado, que no esté en vanish ni de espectador. */
    public static List<ServerPlayer> validos(ServerPlayer j) {
        List<ServerPlayer> l = new ArrayList<>();
        if (j.server == null) return l;
        for (ServerPlayer o : conectados.apply(j.server))
            if (!o.getUUID().equals(j.getUUID()) && !Vanish.esta(o) && !o.isSpectator()) l.add(o);
        return l;
    }
}
