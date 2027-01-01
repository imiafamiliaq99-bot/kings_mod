package com.kingmod.fabric;

import com.kingmod.core.Economy;
import com.kingmod.core.EconomyStore;
import com.kingmod.core.KingConfig;
import com.kingmod.core.Monarchy;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Properties;
import java.util.Random;
import java.util.UUID;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.storage.LevelResource;

/** Состояние игры на одном запущенном сервере. */
final class KingGame {
    private final MinecraftServer server;
    private final KingConfig config;
    private final Economy economy;
    private final Monarchy monarchy;
    private final Path dataFile;
    private final Abilities abilities;
    private final Quests quests;
    private final Shop shop;
    private final Custom custom;
    private final Justice justice;
    private final CasinoMenu casino;
    private Human human;
    private int ticks;

    KingGame(MinecraftServer server) {
        this.server = server;
        this.dataFile = server.getWorldPath(LevelResource.ROOT).resolve("kingmod.properties");
        this.config = loadConfig();
        Properties data;
        try {
            data = EconomyStore.load(dataFile);
        } catch (IOException e) {
            // Лучше не стартовать, чем перезаписать балансы пустыми.
            throw new IllegalStateException("Не удалось прочитать " + dataFile, e);
        }
        this.economy = Economy.load(data);
        long lastReign = Long.parseLong(data.getProperty("reignId", "0"));
        this.monarchy = new Monarchy(config, new Random(), lastReign, this::onKingChanged);
        this.abilities = new Abilities(server, config, economy);
        this.quests = new Quests(this);
        this.shop = new Shop(this);
        this.custom = new Custom(this);
        this.justice = new Justice(this);
        this.casino = new CasinoMenu(this);
    }

    Abilities abilities() { return abilities; }
    Quests quests() { return quests; }
    Shop shop() { return shop; }
    MinecraftServer server() { return server; }
    Human human() { return human; }
    Custom custom() { return custom; }
    Justice justice() { return justice; }
    CasinoMenu casino() { return casino; }

    ServerPlayer king() {
        return monarchy.king().map(server.getPlayerList()::getPlayer).orElse(null);
    }

    void spawnHuman(net.minecraft.server.level.ServerLevel level, double x, double y, double z) {
        if (human == null) human = Human.spawn(server, level, Human.NAME, x, y, z);
        else human.teleportTo(level, x, y, z, java.util.Set.of(), 0, 0, false);
    }

    void removeHuman() {
        if (human == null) return;
        Human gone = human;
        human = null;
        leave(gone);
        server.getPlayerList().remove(gone);
    }

    private static KingConfig loadConfig() {
        Path file = FabricLoader.getInstance().getConfigDir().resolve("kingmod.properties");
        try {
            Properties p = EconomyStore.load(file);
            if (p.isEmpty()) {
                KingConfig d = KingConfig.defaults();
                p.setProperty("reignSeconds", Integer.toString(d.reignSeconds()));
                p.setProperty("treasuryStipend", Integer.toString(d.treasuryStipend()));
                p.setProperty("treasuryStipendCap", Integer.toString(d.treasuryStipendCap()));
                EconomyStore.save(file, p);
            }
            return KingConfig.from(p);
        } catch (IOException e) {
            KingMod.LOG.warn("Конфиг недоступен, используются значения по умолчанию", e);
            return KingConfig.defaults();
        }
    }

    Monarchy monarchy() { return monarchy; }
    Economy economy() { return economy; }

    void join(ServerPlayer player) {
        RoyalItems.enforce(player, false, null);
        monarchy.join(player.getUUID());
    }

    void leave(ServerPlayer player) {
        abilities.forget(player);
        RoyalItems.enforce(player, false, null);
        monarchy.leave(player.getUUID());
        save();
    }

    void tick() {
        monarchy.tick();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            boolean king = monarchy.isKing(p.getUUID());
            RoyalItems.enforce(p, king, king ? null : abilities.hatFor(p.getUUID()));
        }
        ServerPlayer king = monarchy.king().map(server.getPlayerList()::getPlayer).orElse(null);
        abilities.tick(king, monarchy.reignId());
        quests.tick(king);
        shop.tick();
        custom.tick(king);
        justice.tick();
        casino.tick();
        if (human != null && !human.isAlive()) removeHuman();
        ticks++;
        if (ticks % 20 == 0) showStatus();
        if (ticks % 1200 == 0) save();
    }

    private void showStatus() {
        String king = monarchy.king().map(this::name).orElse("—");
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            String role = monarchy.isKing(p.getUUID()) ? "Король" : abilities.role(p.getUUID());
            p.sendOverlayMessage(Component.literal("Король: " + king + " | " + monarchy.secondsLeft() + " с | "
                    + economy.balance(p.getUUID()) + " МВ | " + role + quests.status(p.getUUID()) + custom.status(p.getUUID())));
        }
    }

    String name(UUID id) {
        ServerPlayer p = server.getPlayerList().getPlayer(id);
        return p == null ? "?" : p.getGameProfile().name();
    }

    private void onKingChanged(UUID previous, UUID current) {
        if (abilities != null) abilities.reset();
        if (quests != null) quests.newReign();
        if (justice != null) justice.amnesty();
        if (custom != null) custom.newReign();
        if (previous != null) {
            ServerPlayer old = server.getPlayerList().getPlayer(previous);
            if (old != null) RoyalItems.enforce(old, false, null);
        }
        if (current == null) return;
        economy.stipend(config.treasuryStipend(), config.treasuryStipendCap());
        String king = name(current);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            p.connection.send(new ClientboundSetTitleTextPacket(Component.literal("НОВЫЙ КОРОЛЬ: " + king)));
            p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal("Да здравствует монарх!")));
            p.level().playSound(null, p.getX(), p.getY(), p.getZ(),
                    SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.7f, 1.0f);
        }
    }

    void save() {
        Properties data = economy.save();
        // Зарезервированные награды не должны пропасть при перезапуске.
        data.setProperty("treasury", Long.toString(economy.treasury() + custom.reserved()));
        data.setProperty("reignId", Long.toString(monarchy.reignId()));
        try {
            EconomyStore.save(dataFile, data);
        } catch (IOException e) {
            KingMod.LOG.error("Не удалось сохранить {}", dataFile, e);
        }
    }
}
