package com.nova3.client.prueba;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

import java.util.Set;
import java.util.TreeSet;

/**
 * Un minimapa de mentira para la prueba en el juego: le pregunta al juego por los jugadores de las mismas maneras
 * que los minimapas de verdad. Como su nombre lleva «radar», Nova 3 lo toma por uno (ver {@code MapasCliente}) y no
 * debe enseñarle a quien está en vanish. Así se comprueba, con el juego de verdad, que lo de los minimapas está
 * enganchado y que al resto del juego se le sigue diciendo la verdad.
 */
final class FalsoRadar {

    private FalsoRadar() {}

    /** Los jugadores que salen al recorrer todo lo que hay a la vista. */
    static Set<String> porEntidades(ClientLevel mundo) {
        Set<String> l = new TreeSet<>();
        for (Entity e : mundo.entitiesForRendering())
            if (e instanceof Player p) l.add(p.getGameProfile().getName());
        return l;
    }

    /** Los jugadores de la lista de jugadores del mundo. */
    static Set<String> porJugadores(ClientLevel mundo) {
        Set<String> l = new TreeSet<>();
        for (Player p : mundo.players()) l.add(p.getGameProfile().getName());
        return l;
    }

    /** Los jugadores que salen al buscar por clase en una zona. */
    static Set<String> porClase(ClientLevel mundo, AABB zona) {
        Set<String> l = new TreeSet<>();
        for (Player p : mundo.getEntitiesOfClass(Player.class, zona)) l.add(p.getGameProfile().getName());
        return l;
    }

    /** Los jugadores que salen al buscar entidades en una zona. */
    static Set<String> porZona(ClientLevel mundo, AABB zona) {
        Set<String> l = new TreeSet<>();
        for (Entity e : mundo.getEntities((Entity) null, zona, x -> x instanceof Player))
            l.add(((Player) e).getGameProfile().getName());
        return l;
    }

    /** Lo que el juego le dice de esa entidad: si es invisible (de las dos maneras de preguntarlo) y si está agachada (ídem). */
    static String como(Entity e, Player quienMira) {
        return (e.isInvisibleTo(quienMira) ? "I" : "-") + (e.isInvisible() ? "I" : "-") + (e.isShiftKeyDown() ? "A" : "-") + (e.isCrouching() ? "A" : "-");
    }
}
