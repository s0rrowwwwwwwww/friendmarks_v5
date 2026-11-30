package dev.friendmarks;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

/** Клиент -> сервер: поставить метку в точку, на которую указывает курсор. */
public record PlaceMarkerPayload(BlockPos pos, boolean isPublic) implements CustomPayload {

    public static final Id<PlaceMarkerPayload> ID = new Id<>(Identifier.of("friendmarks", "place"));

    public static final PacketCodec<ByteBuf, PlaceMarkerPayload> CODEC = PacketCodec.tuple(
            BlockPos.PACKET_CODEC, PlaceMarkerPayload::pos,
            PacketCodecs.BOOLEAN, PlaceMarkerPayload::isPublic,
            PlaceMarkerPayload::new);

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
