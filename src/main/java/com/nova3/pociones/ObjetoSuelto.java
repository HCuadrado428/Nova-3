package com.nova3.pociones;

import java.util.UUID;

/**
 * Lo que el imán necesita de un objeto suelto ({@code ItemEntity}, gracias a {@code ObjetoSueltoMixin}): de quién es
 * (quien lo tiró, para quién es y, si lo soltó alguien al morir, quién) y si quien lleva el imán lo ve (se mira cada
 * {@link Rarezas#VISTA_IMAN} tics y se guarda aquí). Nada de esto se guarda en disco.
 */
public interface ObjetoSuelto {

    /** Quien lo tiró (el «Thrower» del juego), o null. */
    UUID nova3$lanzador();

    /** Para quién es (el «Owner» del juego: solo él lo puede coger), o null. */
    UUID nova3$para();

    /** Quien lo soltó al morir, o null. */
    UUID nova3$deMuerto();

    void nova3$deMuerto(UUID quien);

    /** Imán: cuándo se miró por última vez si se ve, quién lo miró y qué salió. */
    long nova3$vistoEn();

    int nova3$vistoPor();

    boolean nova3$visto();

    void nova3$visto(long en, int por, boolean ve);
}
