package com.example.aicompanion.achievement;

/**
 * Пиксельные новогодние «предметы» 9×9. Достижение — это САМА игрушка (шар, звезда, подарок, колокольчик...),
 * а не табличка с новогодним оформлением.
 * Буквы: a — основной цвет, c — дополнительный, h — блик, o — тёмный контур (основной, затемнённый),
 * w — белый, k — чёрный, t — коричневый, g — золото, y — пламя, r — красный, '.' — пусто.
 */
public enum Sprite {
    BALL(
            "....c....",
            "...ccc...",
            ".ooaaaoo.",
            "oaahaaaao",
            "oahaaaaao",
            "oaaaaaaao",
            "oaaaaaaao",
            ".oaaaaao.",
            "..ooooo.."),
    STAR(
            "....a....",
            "....a....",
            "...aaa...",
            "aaaaaaaaa",
            ".aaahaaa.",
            "..aaaaa..",
            "..aaaaa..",
            ".aaa.aaa.",
            ".aa...aa."),
    GIFT(
            "..cc.cc..",
            ".c..c..c.",
            "..cc.cc..",
            "oooocoooo",
            "oaaacaaao",
            "oahacaaao",
            "oaaacaaao",
            "oaaacaaao",
            "ooooooooo"),
    TREE(
            "....g....",
            "...aaa...",
            "..aahaa..",
            "..aaaaa..",
            ".aaahcaa.",
            ".aaaaaaa.",
            "acaaaaaca",
            "....t....",
            "....t...."),
    SNOWFLAKE(
            "....a....",
            ".a..a..a.",
            "..a.a.a..",
            "...aaa...",
            "aaaahaaaa",
            "...aaa...",
            "..a.a.a..",
            ".a..a..a.",
            "....a...."),
    CANE(
            "..aaaa...",
            ".aw..wa..",
            ".a....w..",
            "......a..",
            "......w..",
            "......a..",
            "......w..",
            "......a..",
            "......w.."),
    BELL(
            "....c....",
            "...aaa...",
            "..aahaa..",
            "..aaaaa..",
            ".aaaaaaa.",
            ".aaaaaaa.",
            "aaaaaaaaa",
            "ooooooooo",
            "....g...."),
    CANDLE(
            "....y....",
            "...yyy...",
            "....k....",
            "...aaa...",
            "...aha...",
            "...aaa...",
            "...aha...",
            "...aaa...",
            "..ooooo.."),
    GINGER(
            "...aaa...",
            "...kak...",
            "...aaa...",
            ".aaaaaaa.",
            "aaaawaaaa",
            ".aaaaaaa.",
            "..aa.aa..",
            "..aa.aa..",
            "..aa.aa.."),
    SOCK(
            ".wwwww...",
            ".wwwww...",
            ".aaaaa...",
            ".aahaa...",
            ".aaaaa...",
            ".aaaaa...",
            ".aaaaaaa.",
            ".aaaaaaaa",
            ".ccccccc."),
    WREATH(
            "..aaaaa..",
            ".aahaaaa.",
            "aaa...aaa",
            "aa.....aa",
            "aa.....aa",
            "aaa...aaa",
            ".aaaaaaa.",
            "..aacaa..",
            "...c.c..."),
    SNOWMAN(
            "...kkk...",
            ".kkkkkkk.",
            "..wwwww..",
            "..wkwkw..",
            "..wwcww..",
            "..aaaaa..",
            ".wwwwwww.",
            ".wwwhwww.",
            "..wwwww..");

    public static final int SIZE = 9;
    private final String[] rows;

    Sprite(String... rows) { this.rows = rows; }

    /** Цвет клетки (ARGB) или 0, если клетка пустая. */
    public int pixel(int x, int y, int base, int accent) {
        char ch = rows[y].charAt(x);
        switch (ch) {
            case 'a': return base;
            case 'c': return accent;
            case 'h': return mix(base, 0xFFFFFFFF, 0.55);
            case 'o': return mix(base, 0xFF000000, 0.45);
            case 'w': return 0xFFF5F8FF;
            case 'k': return 0xFF202428;
            case 't': return 0xFF7A4B24;
            case 'g': return 0xFFFFC83D;
            case 'y': return 0xFFFFA000;
            case 'r': return 0xFFE53935;
            default: return 0;
        }
    }

    public static int mix(int a, int b, double t) {
        int r = (int) Math.round(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = (int) Math.round(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = (int) Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    /** Тёмный силуэт «ещё не получено». */
    public static int locked(int argb) {
        int r = (argb >> 16) & 255, g = (argb >> 8) & 255, b = argb & 255;
        int l = (int) ((r * 3 + g * 6 + b) / 10 * 0.35) + 22;
        return 0xFF000000 | (l << 16) | (l << 8) | Math.min(255, l + 10);
    }
}
