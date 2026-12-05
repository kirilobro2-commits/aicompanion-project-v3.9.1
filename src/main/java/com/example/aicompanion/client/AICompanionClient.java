package com.example.aicompanion.client;

import com.example.aicompanion.AICompanionMod;
import com.example.aicompanion.entity.CompanionEntity;
import com.example.aicompanion.network.AchPackets;
import com.example.aicompanion.network.InvPackets;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.entity.BipedEntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.feature.ArmorFeatureRenderer;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

public class AICompanionClient implements ClientModInitializer {
    /** Клавиша H (физическая — на русской раскладке это «Р»). Меняется в настройках управления. */
    public static KeyBinding OPEN_KEY;

    /** Клавиша J: окно с новогодними достижениями ИИ. */
    public static KeyBinding ACH_KEY;

    /** Ждём ответ сервера, чтобы открыть окно (а не просто обновить уже открытое). */
    private static boolean opening;

    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(AICompanionMod.COMPANION, CompanionRenderer::new);

        OPEN_KEY = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.aicompanion.inventory", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_H, "category.aicompanion"));

        ACH_KEY = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.aicompanion.achievements", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_J, "category.aicompanion"));

        // гирлянда достижений в левом верхнем углу
        HudRenderCallback.EVENT.register((drawContext, tickCounter) -> AchievementHud.render(drawContext));
        ClientPlayNetworking.registerGlobalReceiver(AchPackets.State.ID,
                (payload, ctx) -> ctx.client().execute(() -> AchievementHud.onState(payload)));

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (ACH_KEY.wasPressed()) {
                if (mc.player != null && mc.currentScreen == null) mc.setScreen(new AchievementScreen());
            }
            while (OPEN_KEY.wasPressed()) {
                if (mc.player != null && mc.currentScreen == null) {
                    opening = true;
                    ClientPlayNetworking.send(new InvPackets.Request());
                }
            }
        });

        ClientPlayNetworking.registerGlobalReceiver(InvPackets.Snapshot.ID, (payload, ctx) -> {
            CompanionInventoryScreen.latest = payload;
            MinecraftClient mc = ctx.client();
            if (opening) {
                opening = false;
                if (payload.found()) {
                    if (mc.currentScreen == null) mc.setScreen(new CompanionInventoryScreen());
                } else if (mc.player != null) {
                    mc.player.sendMessage(Text.literal("Компаньона нет. Создай его: /companion spawn"), true);
                }
            }
        });
    }

    /** Рендер в виде модели игрока (широкие руки, как на скине) со скином из мода. */
    static class CompanionRenderer extends BipedEntityRenderer<CompanionEntity, PlayerEntityModel<CompanionEntity>> {
        private static final Identifier TEXTURE = Identifier.of(AICompanionMod.ID, "textures/entity/companion.png");

        CompanionRenderer(EntityRendererFactory.Context ctx) {
            super(ctx, new PlayerEntityModel<>(ctx.getPart(EntityModelLayers.PLAYER), false), 0.5f);
            this.addFeature(new ArmorFeatureRenderer<>(this,
                    new BipedEntityModel<>(ctx.getPart(EntityModelLayers.PLAYER_INNER_ARMOR)),
                    new BipedEntityModel<>(ctx.getPart(EntityModelLayers.PLAYER_OUTER_ARMOR)),
                    ctx.getModelManager()));
        }

        @Override
        public Identifier getTexture(CompanionEntity entity) { return TEXTURE; }
    }
}
