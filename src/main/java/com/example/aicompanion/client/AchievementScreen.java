package com.example.aicompanion.client;

import com.example.aicompanion.achievement.Achievement;
import com.example.aicompanion.achievement.Sprite;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/** Окно со всеми 30 новогодними достижениями ИИ (клавиша J). Наведи мышь на игрушку, чтобы увидеть условие. */
public class AchievementScreen extends Screen {
    private static final int COLS = 6, CELL = 42, SCALE = 3;
    private static final int C_PANEL = 0xFF0E1A30, C_TITLE = 0xFF8E1B24, C_GOLD = 0xFFE8B84A;

    private int left, top, pw, ph;

    public AchievementScreen() {
        super(Text.literal("Новогодние достижения ИИ"));
    }

    @Override
    protected void init() {
        int rows = (Achievement.COUNT + COLS - 1) / COLS;
        pw = COLS * CELL + 16;
        ph = rows * CELL + 40;
        left = (width - pw) / 2;
        top = (height - ph) / 2;
    }

    @Override
    public boolean shouldPause() { return false; }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (AICompanionClient.ACH_KEY != null && AICompanionClient.ACH_KEY.matchesKey(keyCode, scanCode)) {
            close();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void render(DrawContext g, int mouseX, int mouseY, float delta) {
        super.render(g, mouseX, mouseY, delta);
        long now = System.currentTimeMillis();

        g.fill(left, top + 2, left + pw, top + ph - 2, C_PANEL);
        g.fill(left + 2, top, left + pw - 2, top + ph, C_PANEL);
        // снег
        for (int i = 0; i < 40; i++) {
            long seed = i * 7919L;
            int sx = left + 3 + (int) (((seed % (pw - 6)) + Math.round(Math.sin(now / 900.0 + i) * 3) + (pw - 6)) % (pw - 6));
            int sy = top + 3 + (int) ((now / (25 + (i % 4) * 8) + seed) % (ph - 6));
            g.fill(sx, sy, sx + 1, sy + 1, 0x88FFFFFF);
        }
        g.fill(left + 2, top + 2, left + pw - 2, top + 20, C_TITLE);
        g.fill(left + 2, top + 20, left + pw - 2, top + 21, C_GOLD);
        String t = "Новогодние достижения ИИ  " + AchievementHud.earnedCount() + "/" + Achievement.COUNT;
        g.drawTextWithShadow(textRenderer, t, left + 8, top + 7, 0xFFF2F4FA);

        int hover = -1;
        for (int i = 0; i < Achievement.COUNT; i++) {
            int cx = left + 8 + (i % COLS) * CELL + (CELL - Sprite.SIZE * SCALE) / 2;
            int cy = top + 30 + (i / COLS) * CELL + 4;
            int hx = left + 8 + (i % COLS) * CELL, hy = top + 28 + (i / COLS) * CELL;
            boolean over = mouseX >= hx && mouseX < hx + CELL && mouseY >= hy && mouseY < hy + CELL;
            if (over) {
                hover = i;
                g.fill(hx + 1, hy + 1, hx + CELL - 1, hy + CELL - 1, 0x40FFFFFF);
            }
            // нитка и крючок
            g.fill(cx + Sprite.SIZE * SCALE / 2, hy, cx + Sprite.SIZE * SCALE / 2 + 1, cy, 0xFFFFD54F);
            AchievementHud.drawOrnament(g, Achievement.values()[i], cx, cy, SCALE, AchievementHud.earned(i), now);
        }
        if (!AchievementHud.known()) {
            g.drawCenteredTextWithShadow(textRenderer, "Компаньона нет — создай его: /companion spawn",
                    left + pw / 2, top + ph - 12, 0xFF9FB0CC);
        }
        if (hover >= 0) tooltip(g, Achievement.values()[hover], AchievementHud.earned(hover), mouseX, mouseY);
    }

    private void tooltip(DrawContext g, Achievement a, boolean got, int mx, int my) {
        String l1 = a.title;
        String l2 = a.hint;
        String l3 = got ? "Получено" : "Ещё не получено";
        int w = Math.max(textRenderer.getWidth(l1), Math.max(textRenderer.getWidth(l2), textRenderer.getWidth(l3))) + 10;
        int h = 38;
        int x = Math.min(mx + 10, width - w - 2), y = Math.min(my + 10, height - h - 2);
        g.fill(x, y, x + w, y + h, 0xF0100A18);
        g.fill(x, y, x + w, y + 1, C_GOLD);
        g.fill(x, y + h - 1, x + w, y + h, C_GOLD);
        g.fill(x, y, x + 1, y + h, C_GOLD);
        g.fill(x + w - 1, y, x + w, y + h, C_GOLD);
        g.drawTextWithShadow(textRenderer, l1, x + 5, y + 4, got ? 0xFFFFD54F : 0xFFCFD8E8);
        g.drawTextWithShadow(textRenderer, l2, x + 5, y + 15, 0xFFFFFFFF);
        g.drawTextWithShadow(textRenderer, l3, x + 5, y + 26, got ? 0xFF7CE08A : 0xFF8A97B0);
    }
}
