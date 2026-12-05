package com.example.aicompanion.achievement;

import com.example.aicompanion.entity.CompanionEntity;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.World;

import java.util.function.Consumer;

/**
 * Свои достижения ИИ (не игрока). Условия проверяются на сервере: часть — опросом каждые 10 тиков
 * (инвентарь, высота, броня, здоровье, ночь, пройденный путь), часть — событиями из Agent (еда, стройка, бой, чат).
 * Получил достижение → вызывается onUnlock: ИИ получает сообщение в ленту событий, владельцу уходит «игрушка» на экран.
 */
public final class Achievements {
    private static final int EAT = 0, TORCH = 1, PLACED = 2, SAID = 3, KILL_HOSTILE = 4, KILL_ANIMAL = 5;

    private final CompanionEntity mob;
    private final Consumer<Achievement> onUnlock;
    private AchievementStore.Data data;
    private boolean nightSeen, lowHp;
    private double lastX, lastZ;
    private boolean haveLast;

    public Achievements(CompanionEntity mob, Consumer<Achievement> onUnlock) {
        this.mob = mob;
        this.onUnlock = onUnlock;
    }

    private AchievementStore.Data data() {
        if (data == null) {
            if (mob.getOwnerId() == null) return null;
            MinecraftServer s = mob.getWorld().getServer();
            if (s == null) return null;
            data = AchievementStore.get(s, mob.getOwnerId());
        }
        return data;
    }

    public long mask() {
        AchievementStore.Data d = data();
        return d == null ? 0 : d.mask;
    }

    public boolean has(Achievement a) { return (mask() & a.bit()) != 0; }

    public int count() { return Long.bitCount(mask()); }

    private void unlock(Achievement a) {
        AchievementStore.Data d = data();
        if (d == null || (d.mask & a.bit()) != 0) return;
        d.mask |= a.bit();
        AchievementStore.markDirty();
        AchievementStore.flush();
        onUnlock.accept(a);
        // «Новый год наступил!» — когда собраны все остальные
        long all = 0;
        for (Achievement x : Achievement.values()) if (x != Achievement.MASTER) all |= x.bit();
        if ((d.mask & all) == all) unlock(Achievement.MASTER);
    }

    private int bump(int idx) {
        AchievementStore.Data d = data();
        if (d == null) return 0;
        AchievementStore.markDirty();
        return ++d.ctr[idx];
    }

    // ------------------------------------------------------------ предметы

    /** Предмет попал в инвентарь (подобрал, скрафтил, достал из печи) — или просто лежит там. */
    public void onGain(ItemStack s) {
        if (s == null || s.isEmpty()) return;
        Item it = s.getItem();
        if (s.isIn(ItemTags.LOGS)) unlock(Achievement.LOG);
        else if (it == Items.CRAFTING_TABLE) unlock(Achievement.TABLE);
        else if (it == Items.WOODEN_PICKAXE) unlock(Achievement.WOOD_PICK);
        else if (it == Items.STONE_PICKAXE) unlock(Achievement.STONE_PICK);
        else if (it == Items.COAL || it == Items.CHARCOAL) unlock(Achievement.COAL);
        else if (it == Items.IRON_INGOT) unlock(Achievement.IRON);
        else if (it == Items.GOLD_INGOT || it == Items.RAW_GOLD) unlock(Achievement.GOLD);
        else if (it == Items.DIAMOND) unlock(Achievement.DIAMOND);
        else if (it == Items.GLASS) unlock(Achievement.GLASS);
    }

    // ------------------------------------------------------------ события из Agent

    public void onPlaced(Block b) {
        if (data() == null) return;
        if (b == Blocks.FURNACE) unlock(Achievement.FURNACE);
        if (b == Blocks.CHEST) unlock(Achievement.CHEST);
        if (b == Blocks.CRAFTING_TABLE) unlock(Achievement.TABLE);
        if (b == Blocks.TORCH || b == Blocks.WALL_TORCH || b == Blocks.SOUL_TORCH || b == Blocks.SOUL_WALL_TORCH) {
            if (bump(TORCH) >= 5) unlock(Achievement.TORCH);
        }
        if (bump(PLACED) >= 100) unlock(Achievement.BUILD100);
    }

    public void onEat() {
        if (data() == null) return;
        unlock(Achievement.EAT1);
        if (bump(EAT) >= 15) unlock(Achievement.EAT15);
    }

    public void onSay() {
        if (data() == null) return;
        unlock(Achievement.SAY);
        if (bump(SAID) >= 10) unlock(Achievement.CHAT10);
    }

    public void onGive() { unlock(Achievement.GIVE); }

    public void onShelter() { unlock(Achievement.SHELTER); }

    public void onKill(LivingEntity e) {
        if (data() == null) return;
        if (e instanceof Monster) {
            unlock(Achievement.HOSTILE);
            if (bump(KILL_HOSTILE) >= 10) unlock(Achievement.KILLS10);
        } else if (e instanceof AnimalEntity) {
            if (bump(KILL_ANIMAL) >= 5) unlock(Achievement.ANIMALS);
        }
    }

    // ------------------------------------------------------------ опрос (каждые 10 тиков)

    public void poll(long tick) {
        AchievementStore.Data d = data();
        if (d == null) return;

        for (int i = 0; i < mob.inventory.size(); i++) onGain(mob.inventory.getStack(i));

        int worn = 0;
        for (EquipmentSlot sl : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            if (!mob.getEquippedStack(sl).isEmpty()) worn++;
        }
        if (worn >= 1) unlock(Achievement.ARMOR_ANY);
        if (worn >= 4) unlock(Achievement.ARMOR_FULL);

        boolean overworld = mob.getWorld().getRegistryKey() == World.OVERWORLD;
        int y = mob.getBlockY();
        if (y >= 100) unlock(Achievement.HEIGHT);
        if (y < 0 && overworld) unlock(Achievement.DEPTH);

        float hp = mob.getHealth();
        if (hp <= 4f) lowHp = true;
        else if (lowHp && hp >= 14f) { lowHp = false; unlock(Achievement.CLOSECALL); }

        if (overworld) {
            long t = mob.getWorld().getTimeOfDay() % 24000;
            if (t >= 14000 && t <= 22000) nightSeen = true;
            else if (nightSeen && t < 2000) { nightSeen = false; unlock(Achievement.NIGHT); }
            else if (t >= 2000 && t < 13000) nightSeen = false;
        }

        double x = mob.getX(), z = mob.getZ();
        if (haveLast) {
            double dd = Math.hypot(x - lastX, z - lastZ);
            if (dd < 8) {   // телепорт/смена мира не считаются
                d.dist += dd;
                AchievementStore.markDirty();
                if (d.dist >= 1000) unlock(Achievement.DIST);
            }
        }
        lastX = x;
        lastZ = z;
        haveLast = true;

        if (tick % 600 == 0) AchievementStore.flush();
    }
}
