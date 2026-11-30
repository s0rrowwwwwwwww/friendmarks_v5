package dev.friendmarks;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

import java.util.List;

/** Сервер -> клиент: полный список меток, которые этот игрок имеет право видеть. */
public record MarkersPayload(List<Marker> markers) implements CustomPayload {

    public static final Id<MarkersPayload> ID = new Id<>(Identifier.of("friendmarks", "markers"));

    public static final PacketCodec<ByteBuf, MarkersPayload> CODEC =
            Marker.CODEC.collect(PacketCodecs.toList()).xmap(MarkersPayload::new, MarkersPayload::markers);

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
