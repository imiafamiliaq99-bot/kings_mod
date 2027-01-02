package com.kingmod.fabric.client;

import com.kingmod.fabric.HudPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import com.kingmod.fabric.DisguisePayload;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

public final class KingModClient implements ClientModInitializer {
    private static HudPayload state;
    private static final Map<UUID, Integer> DISGUISES = new ConcurrentHashMap<>();

    public static int disguiseType(UUID playerId) { return DISGUISES.getOrDefault(playerId, 0); }

    public static boolean reversed() {
        return state != null && state.reversed();
    }
    public static boolean mustKneel() { return state != null && state.kneeling(); }
    private static final KeyMapping CHALLENGE_KEY = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.kingmod.challenge", InputConstants.Type.KEYBOARD, InputConstants.KEY_R,
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath("kingmod", "main"))));

    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(HudPayload.TYPE, (payload, context) -> state = payload);
        ClientPlayNetworking.registerGlobalReceiver(DisguisePayload.TYPE, (payload, context) -> {
            if (payload.disguiseType() == 0) DISGUISES.remove(payload.playerId());
            else DISGUISES.put(payload.playerId(), payload.disguiseType());
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> { state = null; DISGUISES.clear(); });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (CHALLENGE_KEY.consumeClick()) {
                if (client.player != null && client.level != null
                        && client.crosshairPickEntity instanceof net.minecraft.world.entity.player.Player target
                        && state != null && target.getName().getString().equals(state.king())) {
                    client.player.connection.sendCommand("king challenge");
                }
            }
        });
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("kingmod", "panel"),
                (graphics, delta) -> draw(graphics));
    }

    private static void draw(GuiGraphicsExtractor g) {
        HudPayload s = state;
        if (s == null) return;
        var font = Minecraft.getInstance().font;
        String[] lines = {
                "Король: " + s.king(),
                "Правление: бессрочно",
                "Монеты: " + s.balance() + " МВ",
                "Статус: " + s.role(),
                s.quest(),
                s.event().isEmpty() ? "" : "Событие: " + s.event() + " (" + s.eventSeconds() + " с)"
        };
        int[] colors = {0xFFFFD54A, 0xFFFFFFFF, 0xFF8CE99A, 0xFFB5D4FF, 0xFFFFC078, 0xFFFF8CD0};
        int width = 110, height = 8;
        for (String line : lines) {
            if (line.isEmpty()) continue;
            width = Math.max(width, font.width(line) + 12);
            height += 11;
        }
        g.fill(4, 4, 4 + width, 6 + height, 0xA0101018);
        g.fill(4, 4, 6, 6 + height, 0xFFFFC21A);
        int y = 9;
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].isEmpty()) continue;
            g.text(font, lines[i], 11, y, colors[i]);
            y += 11;
        }
    }
}
