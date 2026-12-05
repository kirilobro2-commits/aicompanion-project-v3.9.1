package com.example.aicompanion.achievement;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.WorldSavePath;

import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Достижения ИИ хранятся в папке мира (aicompanion_achievements.json), по владельцу:
 * если компаньон погибнул и ты создал нового — достижения остаются.
 */
public final class AchievementStore {
    private AchievementStore() {}

    public static final int COUNTERS = 8;

    public static final class Data {
        public long mask;
        public int[] ctr = new int[COUNTERS];
        public double dist;
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static MinecraftServer server;
    private static Path file;
    private static Map<String, Data> map = new HashMap<>();
    private static boolean dirty;

    public static synchronized Data get(MinecraftServer s, UUID owner) {
        if (s != server) load(s);
        Data d = map.computeIfAbsent(owner.toString(), k -> new Data());
        if (d.ctr == null || d.ctr.length < COUNTERS) d.ctr = Arrays.copyOf(d.ctr == null ? new int[0] : d.ctr, COUNTERS);
        return d;
    }

    private static void load(MinecraftServer s) {
        flush();
        server = s;
        map = new HashMap<>();
        dirty = false;
        try {
            file = s.getSavePath(WorldSavePath.ROOT).resolve("aicompanion_achievements.json");
            if (Files.exists(file)) {
                Type t = new TypeToken<Map<String, Data>>() {}.getType();
                Map<String, Data> m = GSON.fromJson(Files.readString(file), t);
                if (m != null) map = m;
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public static synchronized void markDirty() { dirty = true; }

    public static synchronized void flush() {
        if (!dirty || file == null) return;
        dirty = false;
        try {
            Files.writeString(file, GSON.toJson(map));
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
