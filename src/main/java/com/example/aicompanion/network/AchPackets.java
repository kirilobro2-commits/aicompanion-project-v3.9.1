package com.example.aicompanion.network;

import com.example.aicompanion.AICompanionMod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/** Сервер → клиент: какие новогодние достижения у ИИ (битовая маска) и какое только что получено. */
public final class AchPackets {
    private AchPackets() {}

    /** fresh — номер только что полученного достижения или -1 (просто обновление состояния). */
    public record State(long mask, int fresh, String who) implements CustomPayload {
        public static final Id<State> ID = new Id<>(Identifier.of(AICompanionMod.ID, "ach_state"));
        public static final PacketCodec<RegistryByteBuf, State> CODEC = PacketCodec.of(State::write, State::read);

        private void write(RegistryByteBuf buf) {
            buf.writeLong(mask);
            buf.writeInt(fresh);
            buf.writeString(who);
        }

        private static State read(RegistryByteBuf buf) {
            long m = buf.readLong();
            int f = buf.readInt();
            String w = buf.readString();
            return new State(m, f, w);
        }

        @Override
        public Id<? extends CustomPayload> getId() { return ID; }
    }
}
