package dev.friendmarks;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/** Клиент -> сервер: какими цветами рисовать мои метки (для друзей / для всех). */
public record SettingsPayload(int friendColor, int publicColor) implements CustomPayload {

    public static final Id<SettingsPayload> ID = new Id<>(Identifier.of("friendmarks", "settings"));

    public static final PacketCodec<ByteBuf, SettingsPayload> CODEC = PacketCodec.tuple(
            PacketCodecs.INTEGER, SettingsPayload::friendColor,
            PacketCodecs.INTEGER, SettingsPayload::publicColor,
            SettingsPayload::new);

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
