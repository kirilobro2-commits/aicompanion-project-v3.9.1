package com.example.aicompanion.agent;

import com.example.aicompanion.entity.CompanionEntity;
import com.google.gson.JsonObject;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

import java.util.Random;

/**
 * «Чувство окружения» вокруг тела: что в 8 направлениях (стена, уступ, обрыв, лава, вода, низкий потолок).
 * Это то, что игрок чувствует ногами и периферией: глаза смотрят вперёд, а за спиной тоже есть мир.
 * Нужно для ориентации и чтобы не застревать: и для текста Gemini, и для локальных манёвров (wiggle).
 */
public final class Senses {
    private Senses() {}

    private static final Random RND = new Random();
    private static final String[] NAMES = {"front", "front_right", "right", "back_right", "back", "back_left", "left", "front_left"};

    /** Результат прощупывания одного направления. */
    public static final class Probe {
        public String text = "";
        public int free;            // сколько клеток можно пройти до препятствия
        public boolean blocked;     // упёрлись (стена / низкий потолок / лава / обрыв / вода)
        public boolean danger;      // лава, обрыв, опасный блок
        public boolean step;        // впереди уступ на 1 блок — нужен прыжок
    }

    static boolean passable(ServerWorld w, BlockPos p) {
        BlockState st = w.getBlockState(p);
        return st.getCollisionShape(w, p).isEmpty();
    }

    private static boolean lava(ServerWorld w, BlockPos p) {
        return w.getFluidState(p).isIn(FluidTags.LAVA);
    }

    private static boolean hazard(BlockState st) {
        Block b = st.getBlock();
        return b == Blocks.FIRE || b == Blocks.SOUL_FIRE || b == Blocks.MAGMA_BLOCK || b == Blocks.CACTUS
                || b == Blocks.SWEET_BERRY_BUSH || b == Blocks.CAMPFIRE || b == Blocks.WITHER_ROSE;
    }

    /** Прощупывает до max клеток в направлении yaw (0 юг, 90 запад, 180 север, -90 восток). */
    public static Probe probe(ServerWorld w, double x, double z, int y, double yawDeg, int max) {
        Probe pr = new Probe();
        double rad = Math.toRadians(yawDeg);
        double dx = -Math.sin(rad), dz = Math.cos(rad);
        int cy = y;
        int lastX = (int) Math.floor(x), lastZ = (int) Math.floor(z);
        for (int s = 1; s <= max; s++) {
            int bx = (int) Math.floor(x + dx * s), bz = (int) Math.floor(z + dz * s);
            if (bx == lastX && bz == lastZ) continue;
            lastX = bx;
            lastZ = bz;
            BlockPos feet = new BlockPos(bx, cy, bz);
            if (lava(w, feet) || lava(w, feet.down())) {
                pr.text = "лава через " + s + " бл.";
                pr.blocked = pr.danger = true;
                return pr;
            }
            boolean f = passable(w, feet), h = passable(w, feet.up());
            if (f && h) {
                int d = 0;
                BlockPos fl = feet.down();
                while (d < 8 && passable(w, fl) && !lava(w, fl)) { d++; fl = fl.down(); }
                if (d >= 3) {
                    pr.text = "обрыв глубиной " + (d >= 8 ? "8+" : String.valueOf(d)) + " бл. через " + s + " бл.";
                    pr.blocked = pr.danger = true;
                    return pr;
                }
                if (lava(w, fl)) {
                    pr.text = "лава внизу через " + s + " бл.";
                    pr.blocked = pr.danger = true;
                    return pr;
                }
                BlockState below = w.getBlockState(fl);
                if (hazard(below) || hazard(w.getBlockState(feet))) {
                    pr.text = "опасный блок (" + Registries.BLOCK.getId(hazard(below) ? below.getBlock() : w.getBlockState(feet).getBlock()).getPath() + ") через " + s + " бл.";
                    pr.blocked = pr.danger = true;
                    return pr;
                }
                if (w.getFluidState(feet).isIn(FluidTags.WATER)) {
                    pr.text = "вода через " + s + " бл.";
                    pr.blocked = true;
                    return pr;
                }
                cy -= d;
                pr.free = s;
                continue;
            }
            if (!f) {
                if (passable(w, feet.up()) && passable(w, feet.up(2))) {
                    // уступ на 1 блок: перепрыгнуть
                    pr.step = true;
                    pr.free = s;
                    pr.text = "уступ вверх на 1 бл. через " + s + " бл. (нужен прыжок)";
                    cy += 1;
                    continue;
                }
                int hh = 0;
                BlockPos q = feet;
                while (hh < 4 && !passable(w, q)) { hh++; q = q.up(); }
                pr.text = "стена высотой " + (hh >= 4 ? "4+" : String.valueOf(hh)) + " бл. через " + s + " бл.";
                pr.blocked = true;
                return pr;
            }
            pr.text = "низкий потолок через " + s + " бл.";
            pr.blocked = true;
            return pr;
        }
        if (pr.text.isEmpty()) pr.text = "свободно " + max + "+ бл.";
        return pr;
    }

    /** Описание 8 направлений относительно взгляда + флаг «зажат со всех сторон». */
    public static JsonObject around(ServerWorld w, CompanionEntity mob) {
        JsonObject o = new JsonObject();
        double yaw = mob.getHeadYaw();
        int blockedAll = 0;
        for (int i = 0; i < 8; i++) {
            Probe p = probe(w, mob.getX(), mob.getZ(), mob.getBlockY(), yaw + i * 45.0, 5);
            o.addProperty(NAMES[i], p.text);
            if (p.blocked && p.free == 0) blockedAll++;
        }
        BlockPos me = mob.getBlockPos();
        if (blockedAll >= 7) o.addProperty("warning", "ЗАЖАТ: почти со всех сторон препятствия — копай (mine/digup), строй (pillar/bridge) или возвращайся по следам (backtrack)");
        else if (!passable(w, me.up(2)) && passable(w, me.up())) o.addProperty("note", "над головой потолок вплотную (2 бл. выше ног)");
        if (mob.isTouchingWater()) o.addProperty("water", "ты в воде: плыви вверх (jump) к берегу");
        return o;
    }

    /** Самое свободное направление (yaw) для манёвра, когда тело застряло. Чуть случайное, чтобы не ходить по кругу. */
    public static float escapeYaw(ServerWorld w, CompanionEntity mob, Float preferred) {
        double best = -1e9;
        float bestYaw = mob.getHeadYaw();
        for (int k = 0; k < 16; k++) {
            float yaw = k * 22.5f;
            Probe p = probe(w, mob.getX(), mob.getZ(), mob.getBlockY(), yaw, 5);
            double score = p.free * 10 + (p.step ? 4 : 0) + RND.nextDouble() * 6;
            if (p.danger) score -= 200;
            if (p.blocked && p.free == 0) score -= 30;
            if (preferred != null) {
                double diff = Math.abs(((yaw - preferred + 540f) % 360f) - 180f);   // 0 = точно туда, куда надо
                score += (180 - diff) / 12.0;
            }
            if (score > best) { best = score; bestYaw = yaw; }
        }
        return bestYaw;
    }
}
