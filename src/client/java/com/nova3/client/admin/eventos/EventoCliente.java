package com.nova3.client.admin.eventos;

import com.nova3.client.admin.VistaPanel;
import net.minecraft.network.FriendlyByteBuf;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Un evento del panel, visto desde el cliente.
 *
 * @param id       el mismo id que tiene en el servidor ({@code pinata}); su nombre está en los idiomas
 *                 ({@code evento.nova3.<id>})
 * @param abrir    crea su vista: lo que se ve a la derecha de la lista de eventos, con sus botones
 * @param alEstado lo que hace cuando el servidor cuenta cómo va (lee lo que el evento escribió en {@code estado})
 * @param enMarcha si ahora mismo está en marcha (para el puntito de la lista)
 */
public record EventoCliente(String id, Supplier<VistaPanel> abrir, Consumer<FriendlyByteBuf> alEstado, BooleanSupplier enMarcha) {
}
