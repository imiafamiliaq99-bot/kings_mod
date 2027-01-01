package com.kingmod.fabric;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Всё, что клиент показывает на экране. Источник правды — сервер. */
public record HudPayload(String king, int secondsLeft, int reignSeconds, long balance, String role, String quest,
                         String event, int eventSeconds, boolean reversed, boolean kneeling) implements CustomPacketPayload {
    public static final Type<HudPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(KingMod.ID, "hud"));
    public static final StreamCodec<FriendlyByteBuf, HudPayload> CODEC =
            CustomPacketPayload.codec(HudPayload::write, HudPayload::new);

    private HudPayload(FriendlyByteBuf buf) {
        this(buf.readUtf(), buf.readVarInt(), buf.readVarInt(), buf.readLong(), buf.readUtf(), buf.readUtf(),
                buf.readUtf(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean());
    }

    private void write(FriendlyByteBuf buf) {
        buf.writeUtf(king);
        buf.writeVarInt(secondsLeft);
        buf.writeVarInt(reignSeconds);
        buf.writeLong(balance);
        buf.writeUtf(role);
        buf.writeUtf(quest);
        buf.writeUtf(event);
        buf.writeVarInt(eventSeconds);
        buf.writeBoolean(reversed);
        buf.writeBoolean(kneeling);
    }

    @Override
    public Type<HudPayload> type() {
        return TYPE;
    }
}
