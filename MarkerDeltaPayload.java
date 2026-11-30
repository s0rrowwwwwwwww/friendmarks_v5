package dev.friendmarks;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * Delta-синхронизация меток (S → C).
 *
 * action:
 *   0 = FULL   — markers содержит полный список, остальное игнорируется
 *   1 = ADD    — одна метка (marker), добавить или заменить
 *   2 = REMOVE — owner + name, удалить
 *   3 = CLEAR  — owner, удалить все метки этого владельца
 *
 * В одном пакете может быть несколько операций (ops).
 */
public record MarkerDeltaPayload(List<Op> ops) implements CustomPayload {

    public static final byte FULL = 0;
    public static final byte ADD = 1;
    public static final byte REMOVE = 2;
    public static final byte CLEAR = 3;

    public static final Id<MarkerDeltaPayload> ID = new Id<>(Identifier.of("friendmarks", "marker_delta"));

    public record Op(byte action, Marker marker, String owner, String name) {
        public static Op full(List<Marker> list) {
            // FULL хранит список в marker=null, owner="", name="", а сами метки
            // передаём отдельным полем через специальный конструктор пакета.
            // Для простоты FULL шлём как одну Op с action=FULL и marker=null,
            // а список кладём в MarkersPayload. Здесь FULL используется редко.
            return new Op(FULL, null, "", "");
        }

        public static Op add(Marker m) {
            return new Op(ADD, m, m.owner(), m.name());
        }

        public static Op remove(String owner, String name) {
            return new Op(REMOVE, null, owner, name);
        }

        public static Op clear(String owner) {
            return new Op(CLEAR, null, owner, "");
        }
    }

    public static final PacketCodec<ByteBuf, Op> OP_CODEC = new PacketCodec<>() {
        @Override
        public Op decode(ByteBuf buf) {
            byte action = buf.readByte();
            Marker marker = null;
            String owner = "";
            String name = "";
            if (action == ADD) {
                marker = Marker.CODEC.decode(buf);
                owner = marker.owner();
                name = marker.name();
            } else if (action == REMOVE) {
                owner = PacketCodecs.STRING.decode(buf);
                name = PacketCodecs.STRING.decode(buf);
            } else if (action == CLEAR) {
                owner = PacketCodecs.STRING.decode(buf);
            }
            // FULL в этом payload не используется (для FULL оставлен MarkersPayload)
            return new Op(action, marker, owner, name);
        }

        @Override
        public void encode(ByteBuf buf, Op op) {
            buf.writeByte(op.action());
            if (op.action() == ADD) {
                Marker.CODEC.encode(buf, op.marker());
            } else if (op.action() == REMOVE) {
                PacketCodecs.STRING.encode(buf, op.owner());
                PacketCodecs.STRING.encode(buf, op.name());
            } else if (op.action() == CLEAR) {
                PacketCodecs.STRING.encode(buf, op.owner());
            }
        }
    };

    public static final PacketCodec<ByteBuf, MarkerDeltaPayload> CODEC =
            OP_CODEC.collect(PacketCodecs.toList()).xmap(MarkerDeltaPayload::new, MarkerDeltaPayload::ops);

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }

    public static MarkerDeltaPayload of(Op... ops) {
        return new MarkerDeltaPayload(List.of(ops));
    }

    public static MarkerDeltaPayload of(List<Op> ops) {
        return new MarkerDeltaPayload(new ArrayList<>(ops));
    }
}
