package com.example.aicompanion.agent;

import com.example.aicompanion.ai.CompanionConfig;
import com.example.aicompanion.entity.CompanionEntity;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.mob.Angerable;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.registry.Registries;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

import java.util.*;

/**
 * Зрение компаньона — «глаза обычного игрока», работает КАЖДЫЙ тик (20 раз в секунду):
 *  - из глаз строится настоящий кадр от первого лица (перспектива, поле зрения как в настройках игры):
 *    для каждого пикселя пускается луч, цвет берётся с первого видимого блока/существа, с освещением и дымкой;
 *    сквозь стены не видно, всё что за спиной или вне поля зрения — не видно;
 *  - кадр рисуется по частям (raysPerTick лучей за тик), готовый кадр уходит в Gemini как картинка;
 *  - те же лучи наполняют текстовое описание: из чего состоит картина, какие руды/брёвна/вода видны;
 *  - каждый тик пишется лента событий: кто появился/пропал из виду, получен урон, что увидел нового;
 *  - увиденное помнится 5 секунд, дальше Gemini ведёт долгую память сам (notes).
 */
public class Vision {
    static final long MEMORY_TICKS = 200;
    private static final Vec3d UP = new Vec3d(0, 1, 0);

    private final CompanionEntity mob;
    private final EventLog log;

    // кадр
    private int W = 0, H = 0;
    private int[] buf = new int[0];
    private int[] done = null;
    private int cursor = 0;
    private long frames = 0;
    private Vec3d camEye = Vec3d.ZERO, camF = UP, camR = UP, camU = UP;
    private double tanH, tanV, range;
    private int skyRgb;
    private final List<Entity> frameEnts = new ArrayList<>();

    // сводка по кадру
    private int sweepRays = 0, sweepOpen = 0;
    private final Map<String, Integer> sweepAcc = new HashMap<>();
    private Map<String, Integer> lastSummary = new LinkedHashMap<>();
    private int lastOpenPercent = 0;
    private Set<String> lastKeys = new HashSet<>();

    private final Map<BlockPos, Long> seen = new HashMap<>();

    // что под прицелом
    private String lookName = "air";
    private BlockPos lookPos;
    private double lookDist = -1;

    private final Map<UUID, String> known = new HashMap<>();

    /** Память о выпавших предметах, которые компаньон видел: помнится, пока предмет не подобран/не исчез (или 5 мин). */
    private static final long ITEM_MEMORY_TICKS = 20L * 60 * 5;
    private static final double ITEM_NOTICE_NEAR = 3.0;   // совсем рядом замечаем и не глядя (под ногами, у рук)
    private static class ItemMem {
        String type;
        int count;
        Vec3d pos;
        long lastSeen;
    }
    private final Map<UUID, ItemMem> seenItems = new LinkedHashMap<>();
    private float lastHealth = -1;
    private boolean threat = false;

    public Vision(CompanionEntity mob, EventLog log) {
        this.mob = mob;
        this.log = log;
    }

    // ------------------------------------------------------------ готовый кадр (для Gemini)

    public int[] frame() { return done; }
    public int frameW() { return W; }
    public int frameH() { return H; }
    public long frameCount() { return frames; }

    private double aspect() { return H == 0 ? 16.0 / 9.0 : (double) W / H; }

    // ------------------------------------------------------------ обновление каждый тик

    public void update(ServerWorld w, long tick) {
        CompanionConfig cfg = CompanionConfig.get();
        int cw = Math.max(16, Math.min(320, cfg.frameWidth));
        int ch = Math.max(9, Math.min(180, cfg.frameHeight));
        if (cw != W || ch != H) {
            W = cw;
            H = ch;
            buf = new int[W * H];
            done = null;
            cursor = 0;
        }
        range = Math.max(8, Math.min(96, cfg.viewDistance));
        Vec3d eye = mob.getEyePos();
        float pitch = mob.getPitch();
        float yaw = mob.getHeadYaw();

        // центральный луч — «на что смотрю» (прицел)
        BlockHitResult c = w.raycast(new RaycastContext(eye, eye.add(Vec3d.fromPolar(pitch, yaw).multiply(range)),
                RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, mob));
        if (c.getType() == HitResult.Type.BLOCK) {
            lookPos = c.getBlockPos();
            lookName = Registries.BLOCK.getId(w.getBlockState(lookPos).getBlock()).getPath();
            lookDist = eye.distanceTo(c.getPos());
        } else {
            lookPos = null;
            lookName = "air";
            lookDist = -1;
        }

        // кадр: за тик рисуем часть пикселей
        int total = W * H;
        if (cursor == 0) beginFrame(w, eye, pitch, yaw);
        int n = Math.min(Math.max(50, cfg.raysPerTick), total - cursor);
        for (int k = 0; k < n; k++) {
            int idx = cursor + k;
            buf[idx] = shade(w, idx % W, idx / W, tick);
        }
        cursor += n;
        if (cursor >= total) {
            done = Arrays.copyOf(buf, total);
            drawCrosshair(done);
            frames++;
            cursor = 0;
            flushSweep(tick, w);
        }

        // забываем старое
        if (tick % 20 == 0) {
            seen.entrySet().removeIf(e -> tick - e.getValue() > MEMORY_TICKS);
        }

        // урон
        float hp = mob.getHealth();
        if (lastHealth >= 0 && hp < lastHealth - 0.01f) {
            threat = true;
            LivingEntity at = mob.getAttacker();
            String who = at == null ? "неизвестно кто" : Registries.ENTITY_TYPE.getId(at.getType()).getPath();
            log.add(tick, "получил урон " + (Math.round((lastHealth - hp) * 10f) / 10f) + " (" + who + "), здоровье " + Math.round(hp));
        }
        lastHealth = hp;

        // кто появился / пропал из поля зрения
        if (tick % 3 == 0) {
            trackEntities(w, tick);
            trackItems(w, tick);
        }
    }

    // ------------------------------------------------------------ выпавшие предметы

    private boolean itemVisible(ItemEntity e) {
        return visible(e) || mob.distanceTo(e) <= ITEM_NOTICE_NEAR;
    }

    private void trackItems(ServerWorld w, long tick) {
        // 1) новые/видимые предметы: запоминаем тип, количество и место
        List<ItemEntity> list = w.getEntitiesByClass(ItemEntity.class, mob.getBoundingBox().expand(range),
                e -> e.isAlive() && !e.getStack().isEmpty() && !e.getCommandTags().contains("companion_drop"));
        int announced = 0;
        for (ItemEntity e : list) {
            if (!itemVisible(e)) continue;
            ItemMem m = seenItems.get(e.getUuid());
            boolean fresh = m == null;
            if (fresh) { m = new ItemMem(); seenItems.put(e.getUuid(), m); }
            m.type = Registries.ITEM.getId(e.getStack().getItem()).getPath();
            m.count = e.getStack().getCount();
            m.pos = e.getPos();
            m.lastSeen = tick;
            if (fresh && announced++ < 3) {
                log.add(tick, "увидел предмет " + m.type + " x" + m.count + " на земле: x=" + e.getBlockX() + " y=" + e.getBlockY()
                        + " z=" + e.getBlockZ() + " (" + Math.round(mob.distanceTo(e)) + " бл.) — он лежит, его можно подобрать (collect)");
            }
        }
        // 2) забываем подобранное, исчезнувшее и очень старое
        Iterator<Map.Entry<UUID, ItemMem>> it = seenItems.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, ItemMem> en = it.next();
            ItemMem m = en.getValue();
            Entity ent = w.getEntity(en.getKey());
            boolean gone = ent == null || !ent.isAlive() || ent.isRemoved() || ent.getCommandTags().contains("companion_drop");
            if (gone || tick - m.lastSeen > ITEM_MEMORY_TICKS) it.remove();
        }
        while (seenItems.size() > 200) {
            Iterator<UUID> i2 = seenItems.keySet().iterator();
            i2.next();
            i2.remove();
        }
    }

    /** Предметы на земле, которые компаньон видел и они ещё лежат (для макроса collect): ближайшие первыми. */
    public List<ItemEntity> knownItemEntities(ServerWorld w, double maxDist) {
        List<ItemEntity> out = new ArrayList<>();
        for (UUID id : seenItems.keySet()) {
            Entity e = w.getEntity(id);
            if (e instanceof ItemEntity ie && ie.isAlive() && mob.distanceTo(ie) <= maxDist) out.add(ie);
        }
        out.sort(Comparator.comparingDouble(e -> e.squaredDistanceTo(mob)));
        return out;
    }

    public boolean hasKnownItems(ServerWorld w, double maxDist) {
        return !knownItemEntities(w, maxDist).isEmpty();
    }

    private void trackEntities(ServerWorld w, long tick) {
        Map<UUID, String> now = new HashMap<>();
        List<LivingEntity> list = w.getEntitiesByClass(LivingEntity.class, mob.getBoundingBox().expand(range),
                e -> e != mob && e.isAlive());
        for (LivingEntity e : list) {
            if (!visible(e)) continue;
            String type = Registries.ENTITY_TYPE.getId(e.getType()).getPath();
            now.put(e.getUuid(), type);
            if (!known.containsKey(e.getUuid())) {
                float[] t = turnTo(e.getEyePos());
                log.add(tick, "в поле зрения появился " + type + " (" + Math.round(mob.distanceTo(e)) + " бл., чтобы навести взгляд: dyaw "
                        + Math.round(t[0]) + ", dpitch " + Math.round(t[1]) + ")");
                if (e instanceof HostileEntity) threat = true;
            }
        }
        for (Map.Entry<UUID, String> k : known.entrySet()) {
            if (!now.containsKey(k.getKey())) log.add(tick, "пропал из виду: " + k.getValue());
        }
        known.clear();
        known.putAll(now);

        // «слух и периферия»: враг рядом, но не в кадре (сзади, сбоку, за углом) — сообщаем, с какой стороны
        Map<UUID, String> nowHeard = new HashMap<>();
        for (LivingEntity e : list) {
            if (!(e instanceof HostileEntity) || mob.distanceTo(e) > 14 || now.containsKey(e.getUuid())) continue;
            String type = Registries.ENTITY_TYPE.getId(e.getType()).getPath();
            nowHeard.put(e.getUuid(), type);
            if (!heard.containsKey(e.getUuid())) {
                float[] t = turnTo(e.getEyePos());
                log.add(tick, "слышу рядом " + type + " " + bearing(t[0]) + " (~" + Math.round(mob.distanceTo(e))
                        + " бл., чтобы повернуться к нему: dyaw " + Math.round(t[0]) + ")");
                threat = true;
            }
        }
        heard.clear();
        heard.putAll(nowHeard);
    }

    private final Map<UUID, String> heard = new HashMap<>();

    /** dyaw (+ вправо) → «спереди-вне-обзора / справа / слева / сзади». */
    static String bearing(float dyaw) {
        float a = Math.abs(dyaw);
        if (a <= 45) return "спереди";
        if (a >= 135) return "сзади";
        return dyaw > 0 ? "справа" : "слева";
    }

    // ------------------------------------------------------------ рендер кадра

    private void beginFrame(ServerWorld w, Vec3d eye, float pitch, float yaw) {
        CompanionConfig cfg = CompanionConfig.get();
        camEye = eye;
        camF = Vec3d.fromPolar(pitch, yaw);
        Vec3d r = camF.crossProduct(UP);
        if (r.lengthSquared() < 1e-8) r = new Vec3d(1, 0, 0);
        camR = r.normalize();
        camU = camR.crossProduct(camF).normalize();
        tanV = Math.tan(Math.toRadians(Math.max(30, Math.min(110, cfg.fov)) / 2.0));
        tanH = tanV * aspect();

        // небо
        if (w.getRegistryKey() == World.OVERWORLD) {
            long t = w.getTimeOfDay() % 24000;
            double k;
            if (t <= 12000) k = 1;
            else if (t < 13800) k = 1 - (t - 12000) / 1800.0;
            else if (t < 22200) k = 0;
            else k = (t - 22200) / 1800.0;
            if (w.isRaining()) k *= 0.7;
            skyRgb = mix(0x070812, 0x87ceeb, k);
        } else {
            skyRgb = 0x1c0e0e;
        }

        // существа, которые могут попасть в кадр
        frameEnts.clear();
        List<Entity> list = w.getEntitiesByClass(Entity.class, mob.getBoundingBox().expand(range),
                e -> e != mob && e.isAlive() && !e.isInvisible() && (e instanceof LivingEntity || e instanceof ItemEntity));
        list.sort(Comparator.comparingDouble(e -> e.squaredDistanceTo(mob)));
        for (int i = 0; i < list.size() && i < 24; i++) frameEnts.add(list.get(i));
    }

    private int shade(ServerWorld w, int px, int py, long tick) {
        double nx = ((px + 0.5) / W) * 2.0 - 1.0;
        double ny = 1.0 - ((py + 0.5) / H) * 2.0;
        Vec3d d = camF.add(camR.multiply(nx * tanH)).add(camU.multiply(ny * tanV)).normalize();
        Vec3d end = camEye.add(d.multiply(range));
        BlockHitResult h = w.raycast(new RaycastContext(camEye, end,
                RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.ANY, mob));
        boolean hitBlock = h.getType() == HitResult.Type.BLOCK;
        double bd = hitBlock ? camEye.distanceTo(h.getPos()) : Double.MAX_VALUE;

        Entity he = null;
        double ed = bd;
        for (Entity e : frameEnts) {
            Optional<Vec3d> o = e.getBoundingBox().raycast(camEye, end);
            if (o.isPresent()) {
                double dd = camEye.distanceTo(o.get());
                if (dd < ed) { ed = dd; he = e; }
            }
        }
        sweepRays++;
        if (he != null) {
            return fog(entityRgb(he), ed);
        }
        if (!hitBlock) {
            sweepOpen++;
            return skyRgb;
        }
        BlockPos bp = h.getBlockPos();
        BlockState st = w.getBlockState(bp);
        sweepAcc.merge(Registries.BLOCK.getId(st.getBlock()).getPath(), 1, Integer::sum);
        if (Agent.keyFor(st) != null) seen.put(bp.toImmutable(), tick);

        // лава светится сама, её видно даже в полной темноте
        if (st.isOf(Blocks.LAVA)) return fog(0xff7a18, bd);

        int rgb = st.getMapColor(w, bp).color;
        if (rgb == 0) rgb = 0x7f7f7f;
        Direction side = h.getSide();
        double face = switch (side) {
            case UP -> 1.0;
            case DOWN -> 0.5;
            case NORTH, SOUTH -> 0.8;
            default -> 0.65;
        };

        // координаты попадания внутри грани блока (0..1): нужны для границ блоков и крапинок руды
        Vec3d hp = h.getPos();
        double fx = hp.x - Math.floor(hp.x), fy = hp.y - Math.floor(hp.y), fz = hp.z - Math.floor(hp.z);
        double u, v;
        switch (side) {
            case UP: case DOWN: u = fx; v = fz; break;
            case NORTH: case SOUTH: u = fx; v = fy; break;
            default: u = fz; v = fy; break;
        }

        // руда: крапинки цвета руды на камне (издалека — просто оттенок), чтобы руду можно было ОТЛИЧИТЬ глазами
        String path = Registries.BLOCK.getId(st.getBlock()).getPath();
        if (path.endsWith("_ore")) {
            int oc = oreRgb(path);
            boolean speck = ((int) Math.floor(u * 4) + (int) Math.floor(v * 4)) % 2 == 0;
            rgb = bd < 10 ? (speck ? oc : rgb) : mix(rgb, oc, 0.45);
        }

        int light = w.getLightLevel(bp.offset(side));
        double lum = face * (0.18 + 0.82 * Math.min(15, light) / 15.0);
        // тёмные швы между блоками вблизи: видно сетку блоков, проще оценить расстояние и размер
        if (bd < 14 && (Math.min(u, 1 - u) < 0.06 || Math.min(v, 1 - v) < 0.06)) lum *= 0.78;
        return fog(scale(rgb, lum), bd);
    }

    private static int oreRgb(String path) {
        String p = path.replace("deepslate_", "").replace("nether_", "");
        if (p.startsWith("coal")) return 0x121212;
        if (p.startsWith("iron")) return 0xe0b89a;
        if (p.startsWith("copper")) return 0xd2692f;
        if (p.startsWith("gold")) return 0xfcee4b;
        if (p.startsWith("redstone")) return 0xff1a1a;
        if (p.startsWith("lapis")) return 0x2448d8;
        if (p.startsWith("diamond")) return 0x4aedd9;
        if (p.startsWith("emerald")) return 0x17dd62;
        if (p.startsWith("quartz")) return 0xf0ece4;
        return 0xffffff;
    }

    /** Белый прицел-крестик в центре кадра, как у игрока (с тёмной тенью, чтобы был виден на любом фоне). */
    private void drawCrosshair(int[] px) {
        int cx = W / 2, cy = H / 2;
        for (int d = 2; d <= 4; d++) {
            dot(px, cx - d, cy + 1, 0x000000); dot(px, cx - d, cy - 1, 0x000000);
            dot(px, cx + d, cy + 1, 0x000000); dot(px, cx + d, cy - 1, 0x000000);
            dot(px, cx + 1, cy - d, 0x000000); dot(px, cx - 1, cy - d, 0x000000);
            dot(px, cx + 1, cy + d, 0x000000); dot(px, cx - 1, cy + d, 0x000000);
        }
        for (int d = 2; d <= 4; d++) {
            dot(px, cx - d, cy, 0xFFFFFF); dot(px, cx + d, cy, 0xFFFFFF);
            dot(px, cx, cy - d, 0xFFFFFF); dot(px, cx, cy + d, 0xFFFFFF);
        }
    }

    private void dot(int[] px, int x, int y, int rgb) {
        if (x >= 0 && x < W && y >= 0 && y < H) px[y * W + x] = rgb;
    }

    private int fog(int rgb, double dist) {
        double f = Math.min(1.0, dist / range);
        return mix(rgb, skyRgb, f * f * 0.55);
    }

    private int entityRgb(Entity e) {
        if (e instanceof ItemEntity) return 0xffd23f;
        if (e instanceof HostileEntity) return 0xd23a2e;
        if (e instanceof net.minecraft.entity.player.PlayerEntity) return 0x3a6fe0;
        int hsh = Registries.ENTITY_TYPE.getId(e.getType()).getPath().hashCode();
        return mix(0xe8e8e8, 0x8bd16a, ((hsh >>> 3) & 7) / 7.0);
    }

    private static int scale(int rgb, double k) {
        int r = (int) Math.min(255, ((rgb >> 16) & 255) * k);
        int g = (int) Math.min(255, ((rgb >> 8) & 255) * k);
        int b = (int) Math.min(255, (rgb & 255) * k);
        return (r << 16) | (g << 8) | b;
    }

    private static int mix(int a, int b, double t) {
        t = Math.max(0, Math.min(1, t));
        int r = (int) Math.round(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = (int) Math.round(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = (int) Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return (r << 16) | (g << 8) | bl;
    }

    private void flushSweep(long tick, ServerWorld w) {
        List<Map.Entry<String, Integer>> es = new ArrayList<>(sweepAcc.entrySet());
        es.sort((a, b) -> b.getValue() - a.getValue());
        Map<String, Integer> out = new LinkedHashMap<>();
        for (int i = 0; i < es.size() && i < 6; i++) {
            out.put(es.get(i).getKey(), Math.round(100f * es.get(i).getValue() / Math.max(1, sweepRays)));
        }
        lastSummary = out;
        lastOpenPercent = Math.round(100f * sweepOpen / Math.max(1, sweepRays));
        sweepAcc.clear();
        sweepRays = 0;
        sweepOpen = 0;

        // что нового заметил
        Set<String> keys = new HashSet<>();
        for (BlockPos p : seen.keySet()) {
            String k = Agent.keyFor(w.getBlockState(p));
            if (k != null) keys.add(k);
        }
        for (String k : keys) {
            if (!lastKeys.contains(k)) log.add(tick, "заметил в кадре: " + k);
        }
        lastKeys = keys;
    }

    // ------------------------------------------------------------ видимость существ

    private boolean inFov(Entity e) {
        CompanionConfig cfg = CompanionConfig.get();
        Vec3d to = e.getBoundingBox().getCenter().subtract(mob.getEyePos());
        Vec3d f = Vec3d.fromPolar(mob.getPitch(), mob.getHeadYaw());
        Vec3d r = f.crossProduct(UP);
        if (r.lengthSquared() < 1e-8) r = new Vec3d(1, 0, 0);
        r = r.normalize();
        Vec3d u = r.crossProduct(f).normalize();
        double z = to.dotProduct(f);
        if (z <= 0.01) return false;
        double tv = Math.tan(Math.toRadians(Math.max(30, Math.min(110, cfg.fov)) / 2.0));
        double th = tv * aspect();
        return Math.abs(to.dotProduct(r) / z) <= th && Math.abs(to.dotProduct(u) / z) <= tv;
    }

    /** Видит ли компаньон это существо: в поле зрения, в пределах дальности и без стен на пути. */
    public boolean visible(Entity e) {
        if (e == null || e == mob || !e.isAlive()) return false;
        double r = range <= 0 ? CompanionConfig.get().viewDistance : range;
        if (mob.distanceTo(e) > r) return false;
        return inFov(e) && mob.canSee(e);
    }

    /** Ближайшее видимое существо такого типа (для look: {entity: "zombie"}). */
    public Entity nearestVisible(ServerWorld w, String type) {
        List<LivingEntity> list = w.getEntitiesByClass(LivingEntity.class, mob.getBoundingBox().expand(range <= 0 ? 48 : range),
                e -> e != mob && e.isAlive());
        list.sort(Comparator.comparingDouble(e -> e.squaredDistanceTo(mob)));
        for (LivingEntity e : list) {
            if (Registries.ENTITY_TYPE.getId(e.getType()).getPath().equals(type) && visible(e)) return e;
        }
        return null;
    }

    /** На сколько градусов (dyaw: + вправо, dpitch: + вниз) повернуть голову, чтобы смотреть в точку. */
    public float[] turnTo(Vec3d p) {
        float[] a = mob.getBody().anglesTo(p);
        return new float[]{MathHelper.wrapDegrees(a[0] - mob.getHeadYaw()), a[1] - mob.getPitch()};
    }

    /** Подсказка, что делать, если блок не достаёт: подойти ближе, подняться выше или спуститься. null — достаёт. */
    public String reachHint(BlockPos p) {
        double reach = CompanionConfig.get().reach;
        double dist = mob.getBody().distToBlock(p);
        if (dist <= reach - 0.2) return null;
        Vec3d eye = mob.getEyePos();
        double dy = p.getY() + 0.5 - eye.y;
        double hd = Math.hypot(p.getX() + 0.5 - eye.x, p.getZ() + 0.5 - eye.z);
        long need = Math.max(1, Math.round(dist - reach + 0.5));
        if (dy > reach - 1.0 && hd < 2.5) {
            return "блок высоко над головой (на " + Math.round(dy) + " бл. выше глаз) — отсюда не достать, стоять и смотреть бесполезно: поднимись выше (pillar столбом из блоков или по ступеням из блоков), либо сломай нижние блоки и подойди";
        }
        if (dy < -(reach - 1.0) && hd < 2.5) {
            return "блок глубоко внизу (на " + Math.round(-dy) + " бл. ниже глаз) — не достаёшь: спустись (descend) или подойди к краю и наклони взгляд вниз";
        }
        return "блок далеко (" + Math.round(dist * 10) / 10.0 + " бл., рука достаёт на " + reach + ") — стоять и смотреть бесполезно: подойди ближе минимум на " + need
                + " бл. (controls.move forward или goto)"
                + (dy > 1.5 ? ", и он выше тебя — подойди вплотную/поднимись" : "");
    }

    /** Короткое описание того, что под прицелом (для ленты траектории). */
    public String lookingAt() {
        return lookPos == null ? "ничего (воздух/далеко)" : lookName + " в " + String.format(Locale.ROOT, "%.1f", lookDist) + " бл.";
    }

    public boolean takeThreat() {
        boolean t = threat;
        threat = false;
        return t;
    }

    /** Бывают ли рядом враги, которых мы НЕ видим (слышим). */
    static boolean aggressive(LivingEntity e) {
        return e instanceof HostileEntity && !(e instanceof Angerable);
    }

    // ------------------------------------------------------------ то, что уходит в Gemini

    public JsonObject toJson(ServerWorld w, long tick) {
        JsonObject out = new JsonObject();
        BlockPos me = mob.getBlockPos();

        JsonObject head = new JsonObject();
        head.addProperty("yaw", Math.round(mob.getHeadYaw()));
        head.addProperty("pitch", Math.round(mob.getPitch()));
        out.add("head", head);

        JsonObject look = new JsonObject();
        look.addProperty("block", lookName);
        if (lookPos != null) {
            look.addProperty("x", lookPos.getX());
            look.addProperty("y", lookPos.getY());
            look.addProperty("z", lookPos.getZ());
            double reachCfg = CompanionConfig.get().reach;
            look.addProperty("distance", Math.round(lookDist * 10) / 10.0);
            look.addProperty("in_reach", lookDist <= reachCfg);
            if (lookDist > reachCfg) look.addProperty("move_closer_by", Math.round((lookDist - reachCfg + 0.3) * 10) / 10.0);
            String lh = reachHint(lookPos);
            if (lh != null) look.addProperty("hint", lh);
        }
        out.add("looking_at", look);

        JsonObject sum = new JsonObject();
        for (Map.Entry<String, Integer> e : lastSummary.entrySet()) sum.addProperty(e.getKey(), e.getValue());
        sum.addProperty("open_air_or_far", lastOpenPercent);
        out.add("view_percent", sum);

        // интересные блоки, которые реально видны (руды, брёвна, вода/лава, верстак, печь...)
        Map<String, BlockPos> nearest = new HashMap<>();
        Map<String, Double> nd = new HashMap<>();
        Map<String, Integer> cnt = new HashMap<>();
        Iterator<Map.Entry<BlockPos, Long>> it = seen.entrySet().iterator();
        while (it.hasNext()) {
            BlockPos p = it.next().getKey();
            String key = Agent.keyFor(w.getBlockState(p));
            if (key == null) { it.remove(); continue; }
            cnt.merge(key, 1, Integer::sum);
            double d = p.getSquaredDistance(me);
            Double old = nd.get(key);
            if (old == null || d < old) { nd.put(key, d); nearest.put(key, p); }
        }
        JsonObject blocks = new JsonObject();
        for (Map.Entry<String, BlockPos> e : nearest.entrySet()) {
            BlockPos p = e.getValue();
            JsonObject o = new JsonObject();
            o.addProperty("x", p.getX());
            o.addProperty("y", p.getY());
            o.addProperty("z", p.getZ());
            double bdist = mob.getBody().distToBlock(p);
            o.addProperty("distance", Math.round(bdist * 10) / 10.0);
            o.addProperty("in_reach", bdist <= CompanionConfig.get().reach - 0.2);
            o.addProperty("dy_from_eyes", Math.round(p.getY() + 0.5 - mob.getEyeY()));
            String bh = reachHint(p);
            if (bh != null) o.addProperty("hint", bh);
            o.addProperty("seen_blocks", cnt.get(e.getKey()));
            float[] t = turnTo(Vec3d.ofCenter(p));
            o.addProperty("turn_yaw", Math.round(t[0]));
            o.addProperty("turn_pitch", Math.round(t[1]));
            blocks.add(e.getKey(), o);
        }
        out.add("visible_blocks", blocks);

        // существа, которые видны
        List<LivingEntity> list = w.getEntitiesByClass(LivingEntity.class, mob.getBoundingBox().expand(range <= 0 ? 48 : range),
                e -> e != mob && e.isAlive());
        list.sort(Comparator.comparingDouble(e -> e.squaredDistanceTo(mob)));
        JsonArray ents = new JsonArray();
        int hiddenHostile = 0;
        for (LivingEntity e : list) {
            if (visible(e)) {
                if (ents.size() >= 12) continue;
                JsonObject eo = new JsonObject();
                eo.addProperty("type", Registries.ENTITY_TYPE.getId(e.getType()).getPath());
                eo.addProperty("distance", Math.round(e.distanceTo(mob) * 10) / 10.0);
                eo.addProperty("in_melee_reach", e.distanceTo(mob) <= 3.0);
                eo.addProperty("x", e.getBlockX());
                eo.addProperty("y", e.getBlockY());
                eo.addProperty("z", e.getBlockZ());
                float[] t = turnTo(e.getEyePos());
                eo.addProperty("turn_yaw", Math.round(t[0]));
                eo.addProperty("turn_pitch", Math.round(t[1]));
                if (e instanceof HostileEntity) eo.addProperty("hostile", true);
                ents.add(eo);
            } else if (e instanceof HostileEntity && mob.distanceTo(e) <= 8) {
                hiddenHostile++;
            }
        }
        out.add("visible_entities", ents);

        // выпавшие предметы, которые видел (рубка дерева, добыча, дроп мобов): где лежат, пока не подобраны
        JsonArray items = new JsonArray();
        List<Map.Entry<UUID, ItemMem>> mem = new ArrayList<>(seenItems.entrySet());
        mem.sort(Comparator.comparingDouble(en -> en.getValue().pos.squaredDistanceTo(mob.getPos())));
        for (Map.Entry<UUID, ItemMem> en : mem) {
            if (items.size() >= 15) break;
            ItemMem m = en.getValue();
            Entity ent = w.getEntity(en.getKey());
            boolean vis = ent instanceof ItemEntity ie && itemVisible(ie);
            Vec3d pos = vis ? ent.getPos() : m.pos;
            JsonObject io = new JsonObject();
            io.addProperty("item", m.type);
            io.addProperty("count", ent instanceof ItemEntity ie2 ? ie2.getStack().getCount() : m.count);
            io.addProperty("x", (int) Math.floor(pos.x));
            io.addProperty("y", (int) Math.floor(pos.y));
            io.addProperty("z", (int) Math.floor(pos.z));
            double dist = pos.distanceTo(mob.getPos());
            io.addProperty("distance", Math.round(dist * 10) / 10.0);
            io.addProperty("visible_now", vis);
            io.addProperty("seen_s_ago", Math.max(0, (tick - m.lastSeen) / 20));
            io.addProperty("will_pick_up_on_touch", dist <= 1.8);
            float[] t = turnTo(pos.add(0, 0.2, 0));
            io.addProperty("turn_yaw", Math.round(t[0]));
            io.addProperty("turn_pitch", Math.round(t[1]));
            items.add(io);
        }
        out.add("items_on_ground", items);
        // слух: рычание/шаги рядом, но ты их не видишь (позиции неизвестны)
        out.addProperty("hear_hostile_nearby_not_visible", hiddenHostile);

        // периферия 360°: все существа в 12 блоках, включая тех, что за спиной (глаза смотрят вперёд, но ты их чувствуешь)
        JsonArray around = new JsonArray();
        for (LivingEntity e : list) {
            if (around.size() >= 8) break;
            if (mob.distanceTo(e) > 12) continue;
            JsonObject ao = new JsonObject();
            ao.addProperty("type", Registries.ENTITY_TYPE.getId(e.getType()).getPath());
            ao.addProperty("distance", Math.round(e.distanceTo(mob) * 10) / 10.0);
            float[] t = turnTo(e.getEyePos());
            ao.addProperty("where", bearing(t[0]));
            ao.addProperty("turn_yaw", Math.round(t[0]));
            if (e instanceof HostileEntity) ao.addProperty("hostile", true);
            ao.addProperty("in_view", visible(e));
            around.add(ao);
        }
        out.add("nearby_all_around", around);

        // что вокруг ног в 8 направлениях: стена / уступ / обрыв / лава / вода (для ориентации и чтобы не застревать)
        out.add("surroundings", Senses.around(w, mob));
        return out;
    }
}
