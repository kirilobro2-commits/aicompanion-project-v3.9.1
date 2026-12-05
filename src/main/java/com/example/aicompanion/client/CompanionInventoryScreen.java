package com.example.aicompanion.client;

import com.example.aicompanion.network.InvPackets;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;

/** Окно «инвентарь ИИ»: только просмотр (здоровье, броня, руки, 36 слотов). Ничего перемещать нельзя. */
public class CompanionInventoryScreen extends Screen {
    private static final int W = 204, H = 236;

    private static final Identifier HEART_BG = Identifier.ofVanilla("hud/heart/container");
    private static final Identifier HEART_FULL = Identifier.ofVanilla("hud/heart/full");
    private static final Identifier HEART_HALF = Identifier.ofVanilla("hud/heart/half");
    private static final Identifier ARMOR_BG = Identifier.ofVanilla("hud/armor_empty");
    private static final Identifier ARMOR_FULL = Identifier.ofVanilla("hud/armor_full");
    private static final Identifier ARMOR_HALF = Identifier.ofVanilla("hud/armor_half");

    // новогодняя палитра
    private static final int C_PANEL = 0xFF0E1A30, C_TITLE = 0xFF8E1B24, C_ACCENT = 0xFFE8B84A;
    private static final int C_SLOT = 0xFF0A1220, C_SLOT_EDGE = 0xFF2B4A6B, C_HOVER = 0x60FFFFFF;
    private static final int C_GOLD = 0xFFE8B84A, C_HOTBAR = 0xFF2F7A3E;
    private static final int C_TEXT = 0xFFF2F4FA, C_DIM = 0xFF9FB0CC;
    private static final int C_RED = 0xFFD32F2F, C_WHITE = 0xFFF5F5F5, C_SNOW = 0xFFE3ECF8;
    private static final int[] LIGHTS = {0xFFFF3B3B, 0xFFFFD84A, 0xFF4AB8FF, 0xFFFF8A3B, 0xFF5BE06B};

    /** Пиксельная ёлка 14×14 клеток: Y — звезда, G — хвоя, T — ствол. */
    private static final String[] TREE = {
            "......YY......",
            ".....YYYY.....",
            "......GG......",
            ".....GGGG.....",
            "....GGGGGG....",
            ".....GGGG.....",
            "....GGGGGG....",
            "...GGGGGGGG...",
            "....GGGGGG....",
            "...GGGGGGGG...",
            "..GGGGGGGGGG..",
            ".GGGGGGGGGGGG.",
            "......TT......",
            "......TT......"};
    /** Шары на ёлке: колонка, строка, номер цвета. */
    private static final int[][] BALLS = {
            {6, 3, 0}, {4, 6, 1}, {7, 6, 2}, {5, 8, 3}, {9, 8, 0}, {3, 10, 2}, {7, 10, 1}, {10, 10, 3},
            {2, 11, 1}, {5, 11, 0}, {9, 11, 4}};

    /** Последний снимок, пришедший с сервера (обновляется клиентом). */
    static InvPackets.Snapshot latest = InvPackets.Snapshot.none();

    private int left, top, tick;

    // слоты текущего кадра — для подсказки при наведении
    private final List<int[]> hitboxes = new ArrayList<>();
    private final List<ItemStack> hitStacks = new ArrayList<>();

    public CompanionInventoryScreen() {
        super(Text.literal("Инвентарь ИИ"));
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
    }

    @Override
    public boolean shouldPause() { return false; }

    @Override
    public void tick() {
        // обновляем данные 4 раза в секунду
        if (++tick % 5 == 0) ClientPlayNetworking.send(new InvPackets.Request());
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (AICompanionClient.OPEN_KEY.matchesKey(keyCode, scanCode) || mc.options.inventoryKey.matchesKey(keyCode, scanCode)) {
            close();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    // ------------------------------------------------------------ рисование

    @Override
    public void render(DrawContext g, int mouseX, int mouseY, float delta) {
        super.render(g, mouseX, mouseY, delta); // затемнённый фон
        hitboxes.clear();
        hitStacks.clear();
        InvPackets.Snapshot s = latest;
        long now = System.currentTimeMillis();
        int oy = top + 12; // содержимое начинается ниже гирлянды

        // --- фон панели, снег, шапка, сугроб
        g.fill(left, top + 2, left + W, top + H - 2, C_PANEL);
        g.fill(left + 2, top, left + W - 2, top + H, C_PANEL);
        snow(g, left + 2, top + 2, W - 4, H - 4, 34, 0, now);
        g.fill(left + 2, oy, left + W - 2, oy + 16, C_TITLE);
        g.fill(left + 2, oy + 16, left + W - 2, oy + 17, C_ACCENT);
        ground(g, now);
        String title = "Инвентарь: " + (s.found() ? s.name() : "—");
        g.drawTextWithShadow(textRenderer, title, left + 8, oy + 4, C_TEXT);
        String hint = "H — закрыть";
        g.drawTextWithShadow(textRenderer, hint, left + W - 8 - textRenderer.getWidth(hint), oy + 4, 0xFFFFE9B0);
        garland(g, now);
        candyBorder(g);

        if (!s.found()) {
            g.drawCenteredTextWithShadow(textRenderer, "Компаньона нет. Создай его: /companion spawn",
                    left + W / 2, top + H / 2 - 4, C_DIM);
            return;
        }

        // броня слева (голова → ботинки), золотая рамка
        for (int i = 0; i < 4; i++) slot(g, left + 14, oy + 22 + i * 18, s.gear().get(i), mouseX, mouseY, C_GOLD);

        // превью: ИИ стоит перед ёлкой
        int px1 = left + 36, py1 = oy + 22, px2 = left + 104, py2 = oy + 94;
        g.fill(px1 - 1, py1 - 1, px2 + 1, py2 + 1, C_SLOT_EDGE);
        g.fill(px1, py1, px2, py2, 0xFF071022);
        stars(g, px1, py1, px2 - px1, 40, now);
        tree(g, px1 + 6, py1 + 14, now);
        g.fill(px1, py2 - 6, px2, py2, C_SNOW);
        snow(g, px1, py1, px2 - px1, py2 - py1, 8, 7, now);
        Entity e = client != null && client.world != null ? client.world.getEntityById(s.entityId()) : null;
        if (e instanceof LivingEntity le) {
            InventoryScreen.drawEntity(g, px1, py1, px2, py2, 30, 0.0625f, mouseX, mouseY, le);
        } else {
            g.drawCenteredTextWithShadow(textRenderer, "далеко", (px1 + px2) / 2, (py1 + py2) / 2 - 4, C_DIM);
        }

        // правая колонка: здоровье, броня, руки
        int rx = left + 110;
        g.drawTextWithShadow(textRenderer, "Здоровье " + Math.round(s.health()) + "/" + Math.round(s.maxHealth()), rx, oy + 22, 0xFFFF6B6B);
        hearts(g, rx, oy + 33, s.health(), s.maxHealth());
        g.drawTextWithShadow(textRenderer, "Броня " + s.armor(), rx, oy + 46, 0xFFB8C4DA);
        armorBar(g, rx, oy + 57, s.armor());
        g.drawTextWithShadow(textRenderer, "В руках", rx, oy + 70, C_DIM);
        slot(g, rx, oy + 79, s.gear().get(4), mouseX, mouseY, C_GOLD);
        slot(g, rx + 22, oy + 79, s.gear().get(5), mouseX, mouseY, C_GOLD);

        // полоса состояния
        int sx1 = left + 14, sx2 = left + W - 14;
        g.fill(sx1, oy + 100, sx2, oy + 131, 0x66000000);
        int maxW = sx2 - sx1 - 8;
        String act = s.action().isEmpty() ? "ничего не делает" : s.action();
        g.drawTextWithShadow(textRenderer, textRenderer.trimToWidth("Действие: " + act + "  (очередь: " + s.queue() + ")", maxW), sx1 + 4, oy + 102, C_TEXT);
        String goal = s.goal().isEmpty() ? "-" : s.goal();
        g.drawTextWithShadow(textRenderer, textRenderer.trimToWidth("Цель: " + goal, maxW), sx1 + 4, oy + 112, C_TEXT);
        String state;
        int col;
        if (s.paused()) { state = "● Пауза"; col = 0xFFFFC857; }
        else if (s.thinking()) { state = "● Думает"; col = 0xFF6BCBFF; }
        else { state = "● Ждёт"; col = 0xFF6BE08A; }
        g.drawTextWithShadow(textRenderer, state, sx1 + 4, oy + 122, col);

        // инвентарь: 27 слотов + хотбар (слоты 0–8, зелёная рамка)
        int gx = left + (W - 162) / 2, gy = oy + 136;
        for (int r = 0; r < 3; r++)
            for (int c = 0; c < 9; c++)
                slot(g, gx + c * 18, gy + r * 18, s.inv().get(9 + r * 9 + c), mouseX, mouseY, C_SLOT_EDGE);
        for (int c = 0; c < 9; c++)
            slot(g, gx + c * 18, gy + 58, s.inv().get(c), mouseX, mouseY, C_HOTBAR);

        // подсказка при наведении (всегда последней)
        for (int i = 0; i < hitboxes.size(); i++) {
            int[] b = hitboxes.get(i);
            if (mouseX >= b[0] && mouseX < b[0] + 18 && mouseY >= b[1] && mouseY < b[1] + 18) {
                ItemStack st = hitStacks.get(i);
                if (!st.isEmpty()) g.drawItemTooltip(textRenderer, st, mouseX, mouseY);
                break;
            }
        }
    }

    // ------------------------------------------------------------ новогодний декор (всё из квадратиков)

    private static int dim(int c) {
        return 0xFF000000 | ((c >> 1) & 0x7F7F7F);
    }

    /** Мигающая гирлянда: провисающий провод и лампочки с мягким свечением. */
    private void garland(DrawContext g, long now) {
        for (int x = 0; x < W; x += 2) {
            double u = (x % 34) / 34.0;
            int wy = top + 2 + (int) Math.round(4 * Math.sin(Math.PI * u));
            g.fill(left + x, wy, left + x + 2, wy + 2, 0xFF2C6B34);
        }
        for (int k = 1; k < 12; k++) {
            int x = 17 * k;
            double u = (x % 34) / 34.0;
            int wy = top + 2 + (int) Math.round(4 * Math.sin(Math.PI * u));
            int c = LIGHTS[k % LIGHTS.length];
            boolean lit = ((now / 450 + k * 2L) % 3) != 0;
            int bx = left + x, by = wy + 2;
            if (lit) g.fill(bx - 3, by, bx + 4, by + 8, (0x30 << 24) | (c & 0xFFFFFF));
            g.fill(bx - 1, by, bx + 2, by + 1, 0xFF303030);
            g.fill(bx - 1, by + 1, bx + 2, by + 5, lit ? c : dim(c));
            if (lit) g.fill(bx - 1, by + 1, bx, by + 2, 0xFFFFFFFF);
        }
    }

    /** Рамка «леденцовая палочка»: красно-белые полоски по краю. */
    private void candyBorder(DrawContext g) {
        for (int i = 2; i < W - 2; i += 4) {
            int c = ((i / 4) % 2 == 0) ? C_RED : C_WHITE;
            int e = Math.min(i + 4, W - 2);
            g.fill(left + i, top, left + e, top + 2, c);
            g.fill(left + i, top + H - 2, left + e, top + H, c);
        }
        for (int j = 2; j < H - 2; j += 4) {
            int c = ((j / 4) % 2 == 0) ? C_RED : C_WHITE;
            int e = Math.min(j + 4, H - 2);
            g.fill(left, top + j, left + 2, top + e, c);
            g.fill(left + W - 2, top + j, left + W, top + e, c);
        }
    }

    /** Падающий снег: квадратики 1×1 и 2×2. */
    private void snow(DrawContext g, int x0, int y0, int w, int h, int count, int seed, long now) {
        for (int i = 0; i < count; i++) {
            int size = (i % 3 == 0) ? 2 : 1;
            int fx = x0 + (int) (((i * 47L + seed * 13L) % w + w + Math.sin(now / 700.0 + i) * 2) % w);
            long speed = 30 + (i % 3) * 15;
            int fy = y0 + (int) ((now / speed + i * 29L + seed * 11L) % h);
            fx = Math.max(x0, Math.min(x0 + w - size, fx));
            g.fill(fx, fy, fx + size, fy + size, size == 2 ? 0xCCFFFFFF : 0x99DDEBFF);
        }
    }

    /** Мерцающие звёздочки в «небе» превью. */
    private void stars(DrawContext g, int x0, int y0, int w, int h, long now) {
        for (int i = 0; i < 9; i++) {
            int sx = x0 + 3 + (i * 29) % (w - 6);
            int sy = y0 + 2 + (i * 17) % h;
            boolean bright = ((now / 600 + i) % 3) != 0;
            g.fill(sx, sy, sx + 1, sy + 1, bright ? 0xFFFFF2B0 : 0xFF5A6682);
        }
    }

    /** Пиксельная ёлка: клетка 4×4 пикселя экрана, шары мигают. */
    private void tree(DrawContext g, int x0, int y0, long now) {
        final int u = 4;
        for (int r = 0; r < TREE.length; r++) {
            String row = TREE[r];
            for (int c = 0; c < row.length(); c++) {
                char ch = row.charAt(c);
                if (ch == '.') continue;
                int col;
                if (ch == 'Y') col = ((now / 500) % 2 == 0) ? 0xFFFFE066 : 0xFFFFF4A8;
                else if (ch == 'T') col = 0xFF6B3F1D;
                else col = ((r + c) % 2 == 0) ? 0xFF1E7A34 : 0xFF166528;
                g.fill(x0 + c * u, y0 + r * u, x0 + (c + 1) * u, y0 + (r + 1) * u, col);
            }
        }
        for (int i = 0; i < BALLS.length; i++) {
            int[] b = BALLS[i];
            int c = LIGHTS[b[2]];
            boolean lit = ((now / 400 + i) % 3) != 0;
            int bx = x0 + b[0] * u, by = y0 + b[1] * u;
            g.fill(bx, by, bx + u, by + u, lit ? c : dim(c));
            if (lit) g.fill(bx, by, bx + 1, by + 1, 0xFFFFFFFF);
        }
    }

    /** Сугроб внизу окна с подарками и надписью. */
    private void ground(DrawContext g, long now) {
        int gy = top + 224;
        g.fill(left + 2, gy + 2, left + W - 2, top + H - 2, C_SNOW);
        for (int x = 4; x < W - 6; x += 6) g.fill(left + x, gy, left + x + 4, gy + 2, C_SNOW);
        gift(g, left + 8, gy - 1, 0xFFD32F2F, 0xFFFFD84A);
        gift(g, left + W - 18, gy - 1, 0xFF2F9E4F, 0xFFF5F5F5);
        String msg = "С Новым годом!";
        g.drawText(textRenderer, msg, left + (W - textRenderer.getWidth(msg)) / 2, gy + 3, 0xFFB3262E, false);
    }

    /** Подарок 10×9: коробка, ленточка крест-накрест и бантик. */
    private void gift(DrawContext g, int x, int y, int box, int ribbon) {
        g.fill(x, y + 3, x + 10, y + 9, box);
        g.fill(x, y + 3, x + 10, y + 4, ribbon == 0 ? box : (0xFF000000 | ((box >> 1) & 0x7F7F7F)));
        g.fill(x + 4, y + 3, x + 6, y + 9, ribbon);
        g.fill(x, y + 5, x + 10, y + 6, ribbon);
        g.fill(x + 2, y + 1, x + 5, y + 3, ribbon);
        g.fill(x + 5, y + 1, x + 8, y + 3, ribbon);
        g.fill(x + 4, y + 2, x + 6, y + 3, 0xFF000000 | ((ribbon >> 1) & 0x7F7F7F));
    }

    private void slot(DrawContext g, int x, int y, ItemStack st, int mx, int my, int edge) {
        g.fill(x, y, x + 18, y + 18, edge);
        g.fill(x + 1, y + 1, x + 17, y + 17, C_SLOT);
        if (!st.isEmpty()) {
            g.drawItem(st, x + 1, y + 1);
            g.drawItemInSlot(textRenderer, st, x + 1, y + 1);
        }
        if (mx >= x && mx < x + 18 && my >= y && my < y + 18) {
            g.fill(x + 1, y + 1, x + 17, y + 17, C_HOVER);
        }
        hitboxes.add(new int[]{x, y});
        hitStacks.add(st);
    }

    private void hearts(DrawContext g, int x, int y, float hp, float max) {
        int n = (int) Math.ceil(max / 2f);
        for (int i = 0; i < n; i++) {
            int hx = x + i * 8;
            g.drawGuiTexture(HEART_BG, hx, y, 9, 9);
            if (hp >= i * 2 + 2) g.drawGuiTexture(HEART_FULL, hx, y, 9, 9);
            else if (hp >= i * 2 + 1) g.drawGuiTexture(HEART_HALF, hx, y, 9, 9);
        }
    }

    private void armorBar(DrawContext g, int x, int y, int armor) {
        for (int i = 0; i < 10; i++) {
            int ax = x + i * 8;
            g.drawGuiTexture(ARMOR_BG, ax, y, 9, 9);
            if (armor >= i * 2 + 2) g.drawGuiTexture(ARMOR_FULL, ax, y, 9, 9);
            else if (armor >= i * 2 + 1) g.drawGuiTexture(ARMOR_HALF, ax, y, 9, 9);
        }
    }

    // Кликать и таскать нельзя: клики ничего не делают (Screen по умолчанию их не обрабатывает).
}
