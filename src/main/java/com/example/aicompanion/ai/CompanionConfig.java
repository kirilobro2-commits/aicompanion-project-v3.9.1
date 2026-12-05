package com.example.aicompanion.ai;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;

/** Настройки мода: файл config/aicompanion.json */
public class CompanionConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("aicompanion.json");
    private static CompanionConfig instance = new CompanionConfig();

    public String apiKey = "";                      // ключ Gemini
    public String model = "gemini-flash-latest";    // модель
    public String companionName = "Крис";
    public String persona = "";                     // доп. описание характера, например: "саркастичный, любит шутить"
    public int configVersion = 0;                   // служебное: для переноса старых настроек на новые значения
    public int thinkIntervalMs = 500;               // пауза между ответом Gemini и следующим запросом (0.3-2 с = быстро, но упирается в лимиты API)
    public int thinkingBudget = 0;                  // 0 = Gemini не «раздумывает» перед ответом (заметно быстрее); -1 = как решит модель
    public int finishWindowMs = 3000;               // просьба игрока: если текущее дело закончится быстрее этого — ИИ его дожимает, иначе бросает сразу
    public boolean sendImage = true;                // слать Gemini кадр «глазами игрока» (картинка) вместе с описанием
    public int frameWidth = 160;                    // разрешение кадра в лучах (шире = чётче, но тяжелее серверу)
    public int frameHeight = 90;
    public int frameScale = 3;                      // во сколько раз увеличить кадр перед отправкой (128x72 -> 384x216)
    public int raysPerTick = 900;                   // сколько лучей за тик тратим на кадр (кадр обновляется каждые ~13 тиков)
    public double fov = 85;                         // вертикальный угол обзора, как в настройках игры
    public double viewDistance = 56;                // дальность зрения, блоков
    public float maxTurnPerTick = 25f;              // макс. поворот головы за тик, градусов (25 = быстрый взмах мышью)
    public boolean mobsAttackCompanion = true;      // враждебные мобы замечают и атакуют компаньона, как игрока
    public boolean saveView = false;                // писать последний кадр в config/aicompanion_view.png (отладка: что видит Gemini)
    public boolean infiniteBlocks = false;          // true = строит без расхода блоков (как в творчестве)
    public boolean allowDigging = true;             // может прокапывать туннели к цели
    public boolean autoSprint = true;               // автопилот бежит на длинных маршрутах
    public boolean sprintHops = false;              // прыгать на бегу (bunny-hop): быстрее, но выглядит как «скорость 3»
    public double reach = 4.4;                      // дальность рук в блоках
    public boolean debug = false;                   // показывать мысли персонажа в чате владельца

    public static CompanionConfig get() { return instance; }

    public static void load() {
        try {
            if (Files.exists(FILE)) {
                CompanionConfig c = GSON.fromJson(Files.readString(FILE), CompanionConfig.class);
                if (c != null) instance = c;
            }
            migrate();
            if ((instance.apiKey == null || instance.apiKey.isBlank()) && System.getenv("GEMINI_API_KEY") != null) {
                instance.apiKey = System.getenv("GEMINI_API_KEY");
            }
            save();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /** Старый конфиг (до 3.9) → быстрый отклик и лучшее зрение; свои, изменённые значения не трогаем. */
    private static void migrate() {
        CompanionConfig c = instance;
        if (c.configVersion >= 2) return;
        if (c.thinkIntervalMs >= 1500) c.thinkIntervalMs = 500;
        if (c.frameWidth == 128 && c.frameHeight == 72) { c.frameWidth = 160; c.frameHeight = 90; }
        if (c.raysPerTick == 700) c.raysPerTick = 900;
        if (c.fov == 70) c.fov = 85;
        if (c.viewDistance == 48) c.viewDistance = 56;
        c.configVersion = 2;
    }

    public static void save() {
        try { Files.writeString(FILE, GSON.toJson(instance)); } catch (Exception e) { e.printStackTrace(); }
    }
}
