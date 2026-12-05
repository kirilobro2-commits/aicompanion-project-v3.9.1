package com.example.aicompanion.client;

import com.example.aicompanion.achievement.Achievement;
import com.example.aicompanion.achievement.Sprite;
import com.example.aicompanion.network.AchPackets;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvents;

import java.util.ArrayDeque;

/**
 * Новогодние достижения ИИ в левом верхнем углу: гирлянда из 30 ёлочных игрушек.
 * Полученные — яркие и мерцают, остальные — тёмные силуэты. Новое достижение «падает» на ниточке под гирляндой.
 * Каждое достижение выглядит как сама игрушка (шар, звезда, подарок, колокольчик), а не как табличка.
 */
public final class AchievementHud {
    private AchievementHud() {}

    private static final int COLS = 10, CELL_W = 13, ROW_H = 16;
    private static final int X0 = 4, Y0 = 4;
    private static final long TOAST_MS = 6500;

    static long mask;
    private static String who = "ИИ";
    private static long lastUpdate = 0;

    private static final ArrayDeque<Integer> queue = new ArrayDeque<>();
    private static int toastIdx = -1;
    private static long toastStart;

    public static void onState(AchPackets.State s) {
        mask = s.mask();
        who = s.who().isEmpty() ? "ИИ" : s.who();
        lastUpdate = System.currentTimeMillis();
        if (s.fresh() >= 0 && s.fresh() < Achievement.COUNT) queue.add(s.fresh());
    }

    static boolean known() { return System.currentTimeMillis() - lastUpdate < 15000; }

    static boolean earned(int idx) { return (mask & (1L << idx)) != 0; }

    static int earnedCount() { return Long.bitCount(mask); }

    // ------------------------------------------------------------ рисование игрушки

    /** Рисует игрушку: scale — размер клетки в пикселях. Полученная — цветная и мерцает, нет — тёмный силуэт. */
    static void drawOrnament(DrawContext g, Achievement a, int x, int y, int scale, boolean got, long now) {
        for (int py = 0; py < Sprite.SIZE; py++) {
            for (int px = 0; px < Sprite.SIZE; px++) {
                int c = a.sprite.pixel(px, py, a.base, a.accent);
                if (c == 0) continue;
                if (!got) c = Sprite.locked(c);
                g.fill(x + px * scale, y + py * scale, x + (px + 1) * scale, y + (py + 1) * scale, c);
            }
        }
        if (got && ((now / 220 + a.ordinal() * 7) % 18 == 0)) {
            int sx = x + 3 * scale, sy = y + 3 * scale;   // блик-искорка
            g.fill(sx, sy, sx + scale, sy + scale, 0xFFFFFFFF);
            g.fill(sx - scale, sy, sx, sy + scale, 0xAAFFFFFF);
            g.fill(sx + scale, sy, sx + 2 * scale, sy + scale, 0xAAFFFFFF);
            g.fill(sx, sy - scale, sx + scale, sy, 0xAAFFFFFF);
            g.fill(sx, sy + scale, sx + scale, sy + 2 * scale, 0xAAFFFFFF);
        }
    }

    // ------------------------------------------------------------ HUD

    public static void render(DrawContext g) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.options.hudHidden || !known()) return;
        TextRenderer tr = mc.textRenderer;
        long now = System.currentTimeMillis();

        String title = "Ёлка ИИ  " + earnedCount() + "/" + Achievement.COUNT;
        g.drawTextWithShadow(tr, title, X0, Y0, 0xFFFFE9B0);

        int rows = (Achievement.COUNT + COLS - 1) / COLS;
        int top = Y0 + 11;
        for (int r = 0; r < rows; r++) {
            int baseY = top + r * ROW_H;
            // провисающая нить гирлянды
            for (int px = 0; px < COLS * CELL_W; px++) {
                int sag = (int) Math.round(2.0 * Math.sin(Math.PI * ((px % CELL_W) / (double) CELL_W)));
                int col = ((px / CELL_W) % 2 == 0) ? 0xFF2E7D32 : 0xFF8E1B24;
                g.fill(X0 + px, baseY + sag, X0 + px + 1, baseY + sag + 1, col);
            }
            for (int c = 0; c < COLS; c++) {
                int idx = r * COLS + c;
                if (idx >= Achievement.COUNT) break;
                int cx = X0 + c * CELL_W + (CELL_W - Sprite.SIZE) / 2;
                g.fill(cx + 4, baseY + 2, cx + 5, baseY + 4, 0xFFFFD54F);   // золотой крючок
                drawOrnament(g, Achievement.values()[idx], cx, baseY + 3, 1, earned(idx), now);
            }
        }
        renderToast(g, tr, now, top + rows * ROW_H + 6);
    }

    private static void renderToast(DrawContext g, TextRenderer tr, long now, int baseY) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (toastIdx < 0 && !queue.isEmpty()) {
            toastIdx = queue.poll();
            toastStart = now;
            mc.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.BLOCK_BELL_USE, 1.3f));
        }
        if (toastIdx < 0) return;
        long el = now - toastStart;
        if (el > TOAST_MS) { toastIdx = -1; return; }
        Achievement a = Achievement.values()[toastIdx];

        // падает на ниточке и покачивается
        double in = Math.min(1.0, el / 450.0);
        double ease = 1 - Math.pow(1 - in, 3);
        double out = el > TOAST_MS - 400 ? (el - (TOAST_MS - 400)) / 400.0 : 0;
        int dy = (int) Math.round(-70 * (1 - ease) - 40 * out);
        int sway = (int) Math.round(Math.sin(el / 180.0) * 2.0 * Math.max(0.0, 1.0 - el / 3500.0));

        String l1 = "Новое достижение ИИ!";
        String l2 = who + ": " + a.title;
        String l3 = a.hint;
        int tw = Math.max(tr.getWidth(l1), Math.max(tr.getWidth(l2), tr.getWidth(l3)));
        int scale = 3, ob = Sprite.SIZE * scale;
        int w = ob + tw + 22, h = ob + 14;
        int x = X0, y = baseY + dy;

        // нить сверху
        g.fill(x + 8 + sway, 0, x + 9 + sway, y + 4, 0xFFFFD54F);
        // «бирка» как у подарка
        g.fill(x + 2, y + 1, x + w - 2, y + h - 1, 0xFF0E1A30);
        g.fill(x, y + 3, x + w, y + h - 3, 0xFF0E1A30);
        g.fill(x, y + 3, x + w, y + 4, 0xFFE8B84A);
        g.fill(x, y + h - 4, x + w, y + h - 3, 0xFFE8B84A);
        g.fill(x + 1, y + 3, x + 2, y + h - 3, 0xFF8E1B24);
        g.fill(x + w - 2, y + 3, x + w - 1, y + h - 3, 0xFF8E1B24);
        drawOrnament(g, a, x + 6 + sway, y + 7, scale, true, now);
        int tx = x + ob + 14;
        g.drawTextWithShadow(tr, l1, tx, y + 6, 0xFFFFD54F);
        g.drawTextWithShadow(tr, l2, tx, y + 6 + 11, 0xFFFFFFFF);
        g.drawTextWithShadow(tr, l3, tx, y + 6 + 22, 0xFFB8C4DA);

        // искорки-снежинки вокруг
        for (int i = 0; i < 14; i++) {
            long ph = (el / 90 + i * 37L) % 23;
            int sx = x + (int) ((i * 53L + ph * 11) % Math.max(1, w));
            int sy = y + 2 + (int) ((i * 29L + ph * 7) % Math.max(1, h - 4));
            if ((el / 120 + i) % 3 != 0) g.fill(sx, sy, sx + 1, sy + 1, 0xCCFFFFFF);
        }
    }
}
