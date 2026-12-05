package com.example.aicompanion.agent;

import java.util.Locale;

/**
 * Быстрый «спинной мозг»: простые просьбы игрока (иди за мной / ко мне / стой / свободен) разбираются локально,
 * за один тик, без ожидания ответа Gemini. Всё остальное, как и раньше, решает Gemini.
 */
public final class Reflex {
    private Reflex() {}

    public enum Intent { FOLLOW, COME, STOP, RELEASE }

    private static String norm(String raw) {
        return raw.toLowerCase(Locale.ROOT).replace('ё', 'е')
                .replaceAll("[^\\p{L}\\p{N} ]", " ").replaceAll("\\s+", " ").trim();
    }

    /** Слово или фраза начинается с одного из образцов (по границе слова). */
    private static boolean has(String t, String... pats) {
        String s = " " + t;
        for (String p : pats) if (s.contains(" " + p)) return true;
        return false;
    }

    public static Intent classify(String raw) {
        String t = norm(raw);
        if (t.isEmpty() || t.length() > 70) return null;      // длинное — это разговор, его разбирает Gemini
        if (has(t, "не ")) return null;                        // «не иди за мной», «не стой» — пусть решает Gemini
        if (has(t, "свободен", "делай что хочешь", "занимайся своими", "гуляй", "можешь заниматься", "отбой")) return Intent.RELEASE;
        if (has(t, "стой", "стоп", "остановись", "замри", "хватит", "подожди", "погоди")) return Intent.STOP;
        if (has(t, "ко мне", "иди сюда", "подойди", "подходи", "беги сюда", "приходи", "иди ка сюда", "подойди сюда"))
            return Intent.COME;
        if (t.equals("сюда")) return Intent.COME;
        if (has(t, "за мной", "следуй", "иди со мной", "идем со мной", "пошли со мной", "пойдем со мной",
                "пойдем за", "пошли за", "иди за", "идем за", "сопровождай", "держись рядом"))
            return Intent.FOLLOW;
        if (t.equals("пошли") || t.equals("пойдем") || t.equals("идем") || t.equals("погнали")) return Intent.FOLLOW;
        return null;
    }

    /** Срочность: «быстро», «сейчас» — бросаем текущее дело немедленно, даже если оно почти доделано. */
    public static boolean urgent(String raw) {
        String t = norm(raw);
        return has(t, "быстро", "срочно", "скорее", "скорей", "сейчас", "немедленно", "бегом", "живо", "сразу", "помоги", "быстрее");
    }
}
