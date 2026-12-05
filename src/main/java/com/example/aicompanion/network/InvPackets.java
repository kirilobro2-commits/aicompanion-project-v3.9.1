package com.example.aicompanion.network;

import com.example.aicompanion.AICompanionMod;
import com.example.aicompanion.entity.CompanionEntity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.item.ItemStack;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;

/** Пакеты для окна «инвентарь ИИ»: клиент просит снимок, сервер присылает его (только чтение). */
public final class InvPackets {
    private InvPackets() {}

    public static final int GEAR = 6; // голова, грудь, ноги, ботинки, правая рука, левая рука
    public static final int INV = 36;

    /** Клиент → сервер: «пришли состояние моего компаньона». */
    public record Request() implements CustomPayload {
        public static final Id<Request> ID = new Id<>(Identifier.of(AICompanionMod.ID, "inv_request"));
        public static final PacketCodec<RegistryByteBuf, Request> CODEC = PacketCodec.unit(new Request());

        @Override
        public Id<? extends CustomPayload> getId() { return ID; }
    }

    /** Сервер → клиент: снимок состояния компаньона. */
    public record Snapshot(boolean found, int entityId, String name, float health, float maxHealth, int armor,
                           boolean paused, boolean thinking, String goal, String action, int queue,
                           List<ItemStack> gear, List<ItemStack> inv) implements CustomPayload {
        public static final Id<Snapshot> ID = new Id<>(Identifier.of(AICompanionMod.ID, "inv_snapshot"));
        public static final PacketCodec<RegistryByteBuf, Snapshot> CODEC = PacketCodec.of(Snapshot::write, Snapshot::read);

        public static Snapshot none() {
            return new Snapshot(false, -1, "", 0, 20, 0, false, false, "", "", 0, empty(GEAR), empty(INV));
        }

        private static List<ItemStack> empty(int n) {
            List<ItemStack> l = new ArrayList<>(n);
            for (int i = 0; i < n; i++) l.add(ItemStack.EMPTY);
            return l;
        }

        public static Snapshot of(CompanionEntity c) {
            List<ItemStack> gear = new ArrayList<>(GEAR);
            gear.add(c.getEquippedStack(EquipmentSlot.HEAD).copy());
            gear.add(c.getEquippedStack(EquipmentSlot.CHEST).copy());
            gear.add(c.getEquippedStack(EquipmentSlot.LEGS).copy());
            gear.add(c.getEquippedStack(EquipmentSlot.FEET).copy());
            gear.add(c.getEquippedStack(EquipmentSlot.MAINHAND).copy());
            gear.add(c.getEquippedStack(EquipmentSlot.OFFHAND).copy());
            List<ItemStack> inv = new ArrayList<>(INV);
            for (int i = 0; i < INV; i++) inv.add(c.inventory.getStack(i).copy());
            return new Snapshot(true, c.getId(), c.getName().getString(), c.getHealth(), c.getMaxHealth(),
                    c.getArmor(), c.getAgent().isPaused(), c.getAgent().isThinking(), c.getAgent().getGoal(),
                    c.getAgent().actionName(), c.getAgent().queueSize(), gear, inv);
        }

        private void write(RegistryByteBuf buf) {
            buf.writeBoolean(found);
            buf.writeInt(entityId);
            buf.writeString(name);
            buf.writeFloat(health);
            buf.writeFloat(maxHealth);
            buf.writeInt(armor);
            buf.writeBoolean(paused);
            buf.writeBoolean(thinking);
            buf.writeString(goal);
            buf.writeString(action);
            buf.writeInt(queue);
            for (int i = 0; i < GEAR; i++) ItemStack.OPTIONAL_PACKET_CODEC.encode(buf, gear.get(i));
            for (int i = 0; i < INV; i++) ItemStack.OPTIONAL_PACKET_CODEC.encode(buf, inv.get(i));
        }

        private static Snapshot read(RegistryByteBuf buf) {
            boolean found = buf.readBoolean();
            int entityId = buf.readInt();
            String name = buf.readString();
            float health = buf.readFloat();
            float maxHealth = buf.readFloat();
            int armor = buf.readInt();
            boolean paused = buf.readBoolean();
            boolean thinking = buf.readBoolean();
            String goal = buf.readString();
            String action = buf.readString();
            int queue = buf.readInt();
            List<ItemStack> gear = new ArrayList<>(GEAR);
            for (int i = 0; i < GEAR; i++) gear.add(ItemStack.OPTIONAL_PACKET_CODEC.decode(buf));
            List<ItemStack> inv = new ArrayList<>(INV);
            for (int i = 0; i < INV; i++) inv.add(ItemStack.OPTIONAL_PACKET_CODEC.decode(buf));
            return new Snapshot(found, entityId, name, health, maxHealth, armor, paused, thinking, goal, action,
                    queue, gear, inv);
        }

        @Override
        public Id<? extends CustomPayload> getId() { return ID; }
    }
}
