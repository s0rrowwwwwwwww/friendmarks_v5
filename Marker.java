package dev.friendmarks;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;

/** Метка, как её видит клиент. color = ARGB, цвет выбирает владелец метки. */
public record Marker(String owner, String name, String dimension, int x, int y, int z, boolean isPublic, int color) {

    public static final PacketCodec<ByteBuf, Marker> CODEC = new PacketCodec<>() {
        @Override
        public Marker decode(ByteBuf buf) {
            return new Marker(
                    PacketCodecs.STRING.decode(buf),
                    PacketCodecs.STRING.decode(buf),
                    PacketCodecs.STRING.decode(buf),
                    PacketCodecs.INTEGER.decode(buf),
                    PacketCodecs.INTEGER.decode(buf),
                    PacketCodecs.INTEGER.decode(buf),
                    PacketCodecs.BOOLEAN.decode(buf),
                    PacketCodecs.INTEGER.decode(buf));
        }

        @Override
        public void encode(ByteBuf buf, Marker m) {
            PacketCodecs.STRING.encode(buf, m.owner());
            PacketCodecs.STRING.encode(buf, m.name());
            PacketCodecs.STRING.encode(buf, m.dimension());
            PacketCodecs.INTEGER.encode(buf, m.x());
            PacketCodecs.INTEGER.encode(buf, m.y());
            PacketCodecs.INTEGER.encode(buf, m.z());
            PacketCodecs.BOOLEAN.encode(buf, m.isPublic());
            PacketCodecs.INTEGER.encode(buf, m.color());
        }
    };
}
