package com.nova3.banco;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

import java.util.UUID;

/**
 * Una línea del historial de una cuenta.
 *
 * @param n        su número dentro de la cuenta (crece con cada movimiento; sirve para pedir páginas)
 * @param cuando   la hora de verdad
 * @param tipo     qué fue: {@link #INGRESO}, {@link #RETIRADA}, {@link #ENVIADO}, {@link #RECIBIDO}, {@link #AJUSTE} o
 *                 {@link #COMPRA} (lo que se paga en la tienda del servidor).
 *                 Es un texto para que un tipo de una versión más nueva se conserve tal cual
 * @param otro     en un Bizum, la otra persona; si no, null
 * @param nombre   cómo se llamaba la otra persona en ese momento ({@code ""} si no hay)
 * @param cantidad cuánto cambió el saldo: positivo si entró dinero, negativo si salió
 * @param saldo    el saldo que quedó
 * @param concepto el concepto del Bizum o el motivo del ajuste ({@code ""} si no hay)
 * @param otros    lo que traía el archivo y esta versión no entiende (no viaja al cliente)
 */
public record Movimiento(long n, long cuando, String tipo, UUID otro, String nombre, long cantidad, long saldo, String concepto,
                         CompoundTag otros) {

    public static final String INGRESO = "ingreso", RETIRADA = "retirada", ENVIADO = "enviado", RECIBIDO = "recibido", AJUSTE = "ajuste",
            COMPRA = "compra";

    private static final String[] CONOCIDAS = {"n", "cuando", "tipo", "otro", "nombre", "cantidad", "saldo", "concepto"};

    public CompoundTag guardar() {
        CompoundTag t = otros == null ? new CompoundTag() : otros.copy();
        t.putLong("n", n);
        t.putLong("cuando", cuando);
        t.putString("tipo", tipo);
        if (otro != null) t.putUUID("otro", otro);
        t.putString("nombre", nombre);
        t.putLong("cantidad", cantidad);
        t.putLong("saldo", saldo);
        t.putString("concepto", concepto);
        return t;
    }

    /** @return el movimiento, o null si ese trozo no es un movimiento que se entienda */
    public static Movimiento cargar(CompoundTag t) {
        if (!t.contains("n", CompoundTag.TAG_LONG) || !t.contains("cantidad", CompoundTag.TAG_LONG)) return null;
        return new Movimiento(t.getLong("n"), t.getLong("cuando"), t.getString("tipo"), t.hasUUID("otro") ? t.getUUID("otro") : null,
                t.getString("nombre"), t.getLong("cantidad"), t.getLong("saldo"), t.getString("concepto"), DatosBanco.sobrante(t, CONOCIDAS));
    }

    public void escribir(FriendlyByteBuf b) {
        b.writeLong(n);
        b.writeLong(cuando);
        b.writeUtf(tipo.length() > 32 ? tipo.substring(0, 32) : tipo, 32);
        b.writeBoolean(otro != null);
        if (otro != null) b.writeUUID(otro);
        b.writeUtf(nombre);
        b.writeLong(cantidad);
        b.writeLong(saldo);
        b.writeUtf(concepto);
    }

    public static Movimiento leer(FriendlyByteBuf b) {
        long n = b.readLong(), cuando = b.readLong();
        String tipo = b.readUtf(32);
        UUID otro = b.readBoolean() ? b.readUUID() : null;
        return new Movimiento(n, cuando, tipo, otro, b.readUtf(), b.readLong(), b.readLong(), b.readUtf(), null);
    }
}
