package com.nova3.client.admin.eventos.carrera;

import com.nova3.admin.eventos.carrera.Competicion;
import com.nova3.client.admin.eventos.EventosCliente;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.List;

/** Lo último que el servidor ha contado de la búsqueda o de la carrera (lo que escribe {@code Competicion.estado}). */
public final class EstadoCompeticion {

    /** Algo marcado en el mundo: tipo ({@code Competicion.SALIDA}...), dimensión, sitio y si ya está hecho. */
    public record Marca(int tipo, String dimension, BlockPos pos, boolean hecho) {}

    public record Puesto(String nombre, int tics) {}

    public Competicion.Fase fase = Competicion.Fase.NADA;
    public int quedan, total, cuenta, espera, maxMinutos = 30, maxObjetos = 16, maxDinero = 1000, participantes, fuera;
    public final List<String> permitidos = new ArrayList<>();
    public final List<Puesto> podio = new ArrayList<>();
    public final List<Marca> marcas = new ArrayList<>();
    /** Cuándo llegó (en tics del cliente), para descontar el tiempo que ha pasado desde entonces. */
    private int recibido;

    void leer(FriendlyByteBuf b) {
        fase = Competicion.Fase.values()[Math.min(b.readVarInt(), Competicion.Fase.values().length - 1)];
        quedan = b.readVarInt();
        total = b.readVarInt();
        cuenta = b.readVarInt();
        espera = b.readVarInt();
        maxMinutos = b.readVarInt();
        maxObjetos = b.readVarInt();
        maxDinero = b.readVarInt();
        permitidos.clear();
        int n = b.readVarInt();
        for (int i = 0; i < n; i++) permitidos.add(b.readUtf());
        participantes = b.readVarInt();
        fuera = b.readVarInt();
        podio.clear();
        n = b.readVarInt();
        for (int i = 0; i < n; i++) podio.add(new Puesto(b.readUtf(), b.readVarInt()));
        marcas.clear();
        n = b.readVarInt();
        for (int i = 0; i < n; i++) marcas.add(new Marca(b.readVarInt(), b.readUtf(), b.readBlockPos(), b.readBoolean()));
        recibido = EventosCliente.tics;
    }

    public boolean enMarcha() {
        return fase != Competicion.Fase.NADA;
    }

    private int pasado() {
        return Math.max(0, EventosCliente.tics - recibido);
    }

    /** Los tics que le quedan, descontando lo que ha pasado desde que el servidor lo dijo. */
    public int quedanAhora() {
        return fase == Competicion.Fase.MARCHA ? Math.max(0, quedan - pasado()) : quedan;
    }

    /** Los tics que faltan para poder lanzar otra. */
    public int esperaAhora() {
        return Math.max(0, espera - pasado());
    }

    /** Cuántas marcas de ese tipo hay. */
    public int cuantas(int tipo) {
        return (int) marcas.stream().filter(m -> m.tipo() == tipo).count();
    }
}
