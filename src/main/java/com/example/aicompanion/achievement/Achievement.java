package com.example.aicompanion.achievement;

/** 30 новогодних достижений ИИ. Не имеют ничего общего с достижениями игрока: свои условия, свои «игрушки». */
public enum Achievement {
    LOG("Ёлка в лесу", "добыть первое бревно", Sprite.TREE, 0xFF2E9E4F, 0xFFFFD54F),
    TABLE("Мастерская Санты", "скрафтить верстак", Sprite.GIFT, 0xFFD32F2F, 0xFFFFD54F),
    WOOD_PICK("Посох Деда Мороза", "скрафтить деревянную кирку", Sprite.CANE, 0xFFE53935, 0xFFFFFFFF),
    STONE_PICK("Ледяной посох", "скрафтить каменную кирку", Sprite.CANE, 0xFF29B6F6, 0xFFFFFFFF),
    FURNACE("Тёплый камин", "поставить печь", Sprite.CANDLE, 0xFFF5E6C8, 0xFFFFD54F),
    COAL("Уголёк под ёлку", "добыть уголь", Sprite.SOCK, 0xFFC62828, 0xFF455A64),
    IRON("Серебряный колокольчик", "получить железный слиток", Sprite.BELL, 0xFFB0BEC5, 0xFFE53935),
    GOLD("Золотой шар", "получить золото", Sprite.BALL, 0xFFFFC107, 0xFFE0E0E0),
    DIAMOND("Алмазная снежинка", "найти алмаз", Sprite.SNOWFLAKE, 0xFF4DD0E1, 0xFFFFFFFF),
    GLASS("Хрустальный шар", "выплавить стекло", Sprite.BALL, 0xFF81D4FA, 0xFFFFFFFF),
    ARMOR_ANY("Щелкунчик", "надеть любую часть брони", Sprite.SNOWMAN, 0xFFD32F2F, 0xFFFF7043),
    ARMOR_FULL("Новогодний наряд", "надеть полный комплект брони", Sprite.WREATH, 0xFF2E7D32, 0xFFE53935),
    CHEST("Сундук с подарками", "поставить сундук", Sprite.GIFT, 0xFF2E7D32, 0xFFE53935),
    TORCH("Гирлянда", "поставить 5 факелов", Sprite.CANDLE, 0xFFE53935, 0xFFFFD54F),
    EAT1("Пряничный человечек", "впервые поесть", Sprite.GINGER, 0xFFB5651D, 0xFFFFFFFF),
    EAT15("Праздничный стол", "поесть 15 раз", Sprite.GIFT, 0xFF8E24AA, 0xFFFFD54F),
    ANIMALS("Оленья упряжка", "добыть 5 животных на охоте", Sprite.GINGER, 0xFF8D6E63, 0xFFFFFFFF),
    HOSTILE("Гроза Снежной королевы", "победить первого врага", Sprite.SNOWMAN, 0xFF1E88E5, 0xFFFF7043),
    KILLS10("Битва с Мышиным королём", "победить 10 врагов", Sprite.STAR, 0xFFE53935, 0xFFFFFFFF),
    NIGHT("Долгая ночь", "пережить целую ночь", Sprite.STAR, 0xFF5C6BC0, 0xFFFFFFFF),
    SHELTER("Тёплая избушка", "построить укрытие", Sprite.WREATH, 0xFF66BB6A, 0xFFFFD54F),
    BUILD100("Дом Деда Мороза", "поставить 100 блоков", Sprite.GIFT, 0xFF1E88E5, 0xFFFFFFFF),
    GIVE("Подарок другу", "отдать вещь игроку", Sprite.GIFT, 0xFFFFB300, 0xFFE53935),
    SAY("Новогоднее поздравление", "написать первое сообщение в чат", Sprite.BELL, 0xFFE53935, 0xFFFFD54F),
    CHAT10("Письмо Деду Морозу", "написать 10 сообщений", Sprite.SOCK, 0xFF2E7D32, 0xFFFFFFFF),
    DIST("Санный путь", "пройти 1000 блоков", Sprite.CANE, 0xFF43A047, 0xFFFFFFFF),
    HEIGHT("Звезда на макушке", "подняться на высоту 100", Sprite.STAR, 0xFFFFD54F, 0xFFFFFFFF),
    DEPTH("Подарок под ёлкой", "спуститься глубже уровня 0", Sprite.GIFT, 0xFF00897B, 0xFFFFD54F),
    CLOSECALL("Бенгальский огонь", "выжить на 4 здоровья и вылечиться", Sprite.SNOWFLAKE, 0xFFFFA726, 0xFFFFFFFF),
    MASTER("Новый год наступил!", "получить все остальные достижения", Sprite.TREE, 0xFF1B8A3A, 0xFFFF5252);

    public final String title;
    public final String hint;
    public final Sprite sprite;
    public final int base;
    public final int accent;

    Achievement(String title, String hint, Sprite sprite, int base, int accent) {
        this.title = title;
        this.hint = hint;
        this.sprite = sprite;
        this.base = base;
        this.accent = accent;
    }

    public String key() { return name().toLowerCase(java.util.Locale.ROOT); }

    public long bit() { return 1L << ordinal(); }

    public static final int COUNT = values().length;
}
