package com.kingmod.fabric.client;

import com.kingmod.fabric.HudPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

public final class KingModClient implements ClientModInitializer {
    private static HudPayload state;

    /** «День наоборот». */
    public static boolean reversed() {
        return state != null && state.reversed();
    }

    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(HudPayload.TYPE, (payload, context) -> state = payload);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> state = null);
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("kingmod", "panel"),
                (graphics, delta) -> draw(graphics));
    }

    private static void draw(GuiGraphicsExtractor g) {
        HudPayload s = state;
        if (s == null) return;
        var font = Minecraft.getInstance().font;
        String[] lines = {
                "Король: " + s.king(),
                String.format("Смена через %d:%02d", s.secondsLeft() / 60, s.secondsLeft() % 60),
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
        // Полоса оставшегося времени правления.
        int bar = s.reignSeconds() <= 0 ? 0 : (width - 2) * Math.min(s.secondsLeft(), s.reignSeconds()) / s.reignSeconds();
        g.fill(6, 4 + height, 6 + bar, 6 + height, 0xFFFFC21A);
    }
}
