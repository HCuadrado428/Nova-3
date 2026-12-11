package com.nova3.tienda;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;

import java.util.UUID;

/**
 * Una línea del historial de ventas de la tienda (es también el historial de compras de cada jugador).
 *
 * @param n         su número (crece con cada venta; sirve para pedir páginas)
 * @param cuando    la hora de verdad
 * @param comprador quién compró, y cómo se llamaba entonces
 * @param producto  el número del producto (puede que ya no exista)
 * @param objeto    el id del objeto ({@code minecraft:diamond})
 * @param nombre    su nombre puesto a mano ({@code ""} si no tenía)
 * @param unidades  cuántas unidades se llevó
 * @param total     lo que pagó en total, comisión incluida
 * @param comision  la parte del total que era comisión
 * @param pedido    el número que puso su móvil a esa compra (para no cobrar dos veces el mismo paquete)
 * @param otros     lo que traía el archivo y esta versión no entiende (no viaja al cliente)
 */
public record Venta(long n, long cuando, UUID comprador, String compradorNombre, long producto, String objeto, String nombre, int unidades,
                    long total, long comision, long pedido, CompoundTag otros) {

    private static final String[] CONOCIDAS = {"n", "cuando", "comprador", "comprador_nombre", "producto", "objeto", "nombre", "unidades",
            "total", "comision", "pedido"};

    public CompoundTag guardar() {
        CompoundTag t = otros == null ? new CompoundTag() : otros.copy();
        t.putLong("n", n);
        t.putLong("cuando", cuando);
        t.putUUID("comprador", comprador);
        t.putString("comprador_nombre", compradorNombre);
        t.putLong("producto", producto);
        t.putString("objeto", objeto);
        t.putString("nombre", nombre);
        t.putInt("unidades", unidades);
        t.putLong("total", total);
        t.putLong("comision", comision);
        t.putLong("pedido", pedido);
        return t;
    }

    /** @return la venta, o null si ese trozo no se entiende */
    public static Venta cargar(CompoundTag t) {
        if (!t.contains("n", CompoundTag.TAG_LONG) || !t.hasUUID("comprador")) return null;
        CompoundTag resto = t.copy();
        for (String clave : CONOCIDAS) resto.remove(clave);
        return new Venta(t.getLong("n"), t.getLong("cuando"), t.getUUID("comprador"), t.getString("comprador_nombre"), t.getLong("producto"),
                t.getString("objeto"), t.getString("nombre"), t.getInt("unidades"), t.getLong("total"), t.getLong("comision"),
                t.getLong("pedido"), resto.isEmpty() ? null : resto);
    }

    /** Para el móvil o el panel ({@code conComprador}: el panel, que ve quién compró). */
    public void escribir(FriendlyByteBuf b, boolean conComprador) {
        b.writeVarLong(n);
        b.writeLong(cuando);
        b.writeUtf(conComprador ? compradorNombre : "");
        b.writeUtf(objeto);
        b.writeUtf(nombre);
        b.writeVarInt(unidades);
        b.writeVarLong(total);
        b.writeVarLong(comision);
    }
}
