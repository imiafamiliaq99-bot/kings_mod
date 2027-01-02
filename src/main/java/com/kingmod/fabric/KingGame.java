package com.kingmod.fabric;

import com.kingmod.core.Economy;
import com.kingmod.core.EconomyStore;
import com.kingmod.core.EventScheduler;
import com.kingmod.core.RoyalEvent;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import com.kingmod.core.KingConfig;
import com.kingmod.core.Monarchy;
import com.kingmod.core.PayPeriod;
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
    private final Events events;
    private final RoyalDecrees decrees;
    private final WorldAuthority worldAuthority;
    private final KingChallenges challenges;
    private final Betting betting;
    private final Uprising uprising;
    private Human human;
    private int ticks;
    private long period, stipendPeriod;

    KingGame(MinecraftServer server) {
        this.server = server;
        this.dataFile = server.getWorldPath(LevelResource.ROOT).resolve("kingmod.properties");
        this.config = loadConfig();
        Properties data;
        try {
            data = EconomyStore.load(dataFile);
        } catch (IOException e) {
            throw new IllegalStateException("Не удалось прочитать " + dataFile, e);
        }
        this.economy = Economy.load(data);
        this.period = currentPeriod();
        this.stipendPeriod = Long.parseLong(data.getProperty("stipendPeriod", "-1"));
        long lastReign = Long.parseLong(data.getProperty("reignId", "0"));
        this.monarchy = new Monarchy(config, new Random(), lastReign, this::onKingChanged);
        this.abilities = new Abilities(server, config, economy);
        this.quests = new Quests(this);
        this.shop = new Shop(this);
        this.custom = new Custom(this);
        this.justice = new Justice(this);
        this.casino = new CasinoMenu(this);
        this.events = new Events(this, configProperties());
        this.decrees = new RoyalDecrees(this, data);
        this.worldAuthority = new WorldAuthority(this);
        this.challenges = new KingChallenges(this);
        this.betting = new Betting(this);
        this.uprising = new Uprising(this);
    }

    Abilities abilities() { return abilities; }

    /** Номер текущего 10-минутного (по умолчанию) окна лимитов. */
    long period() { return period; }

    private long currentPeriod() { return PayPeriod.of(System.currentTimeMillis(), config.payPeriodMinutes()); }

    /** Новое окно сбрасывает лимиты; казна пополняется один раз за окно, пока есть король. */
    private void updatePeriod() {
        long now = currentPeriod();
        if (now != period) {
            period = now;
            quests.newPeriod();
        }
        if (stipendPeriod != period && monarchy.king().isPresent()) {
            stipendPeriod = period;
            economy.stipend(config.treasuryStipend(), config.treasuryStipendCap());
        }
    }
    Quests quests() { return quests; }
    Shop shop() { return shop; }
    MinecraftServer server() { return server; }
    Human human() { return human; }
    Events events() { return events; }
    KingConfig config() { return config; }
    Custom custom() { return custom; }
    Justice justice() { return justice; }
    CasinoMenu casino() { return casino; }
    RoyalDecrees decrees() { return decrees; }
    WorldAuthority worldAuthority() { return worldAuthority; }
    KingChallenges challenges() { return challenges; }
    Betting betting() { return betting; }
    Uprising uprising() { return uprising; }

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

    private static Path configFile() {
        return FabricLoader.getInstance().getConfigDir().resolve("kingmod.properties");
    }

    private static Properties configProperties() {
        try {
            return EconomyStore.load(configFile());
        } catch (IOException e) {
            KingMod.LOG.warn("Конфиг недоступен, используются значения по умолчанию", e);
            return new Properties();
        }
    }

    private static KingConfig loadConfig() {
        Properties p = configProperties();
        KingConfig d = KingConfig.from(p);
        Properties full = new Properties();
        full.setProperty("reignSeconds", Integer.toString(d.reignSeconds()));
        full.setProperty("serviceSeconds", Integer.toString(d.serviceSeconds()));
        full.setProperty("serviceReward", Integer.toString(d.serviceReward()));
        full.setProperty("servicePaymentsPerReign", Integer.toString(d.servicePaymentsPerReign()));
        full.setProperty("treasuryStipend", Integer.toString(d.treasuryStipend()));
        full.setProperty("treasuryStipendCap", Integer.toString(d.treasuryStipendCap()));
        full.setProperty("maxTip", Integer.toString(d.maxTip()));
        full.setProperty("eventIntervalSeconds", Integer.toString(d.eventIntervalSeconds()));
        full.setProperty("eventChance", Double.toString(d.eventChance()));
        full.setProperty("payPeriodMinutes", Integer.toString(d.payPeriodMinutes()));
        full.setProperty("uprisingKillReward", Integer.toString(d.uprisingKillReward()));
        for (RoyalEvent e : RoyalEvent.values()) full.setProperty(EventScheduler.key(e), "10");
        full.putAll(p);
        if (!full.equals(p)) {
            try {
                EconomyStore.save(configFile(), full);
            } catch (IOException e) {
                KingMod.LOG.warn("Не удалось записать конфиг", e);
            }
        }
        return d;
    }

    Monarchy monarchy() { return monarchy; }
    Economy economy() { return economy; }

    void join(ServerPlayer player) {
        RoyalItems.enforce(player, false, null);
        boolean hasMenu = false;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            if (player.getInventory().getItem(i).is(RoyalItems.MENU)) {
                hasMenu = true;
                break;
            }
        }
        if (!hasMenu && player.getInventory().getFreeSlot() >= 0) {
            player.getInventory().add(new net.minecraft.world.item.ItemStack(RoyalItems.MENU));
        }
        monarchy.join(player.getUUID());
        justice.syncTo(player);
    }

    void leave(ServerPlayer player) {
        challenges.onDisconnect(player);
        abilities.forget(player);
        justice.forget(player);
        uprising.forget(player.getUUID());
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
        updatePeriod();
        abilities.tick(king, period);
        quests.tick(king);
        shop.tick();
        custom.tick(king);
        justice.tick();
        casino.tick();
        events.tick(king);
        decrees.tick();
        worldAuthority.tick();
        challenges.tick();
        betting.tick();
        uprising.tick();
        if (human != null && !human.isAlive()) removeHuman();
        ticks++;
        if (ticks % 20 == 0) showStatus();
        if (ticks % 1200 == 0) save();
    }

    private void showStatus() {
        server.getPlayerList().getPlayers().forEach(this::sendStatus);
    }

    void sendStatus(ServerPlayer p) {
        if (!ServerPlayNetworking.canSend(p, HudPayload.TYPE)) return;
        String king = monarchy.king().map(this::name).orElse("—");
        UUID id = p.getUUID();
        String role = monarchy.isKing(id) ? "Король" : abilities.role(id);
        String quest = (quests.status(id) + custom.status(id)).replaceFirst("^ \\| ", "");
        ServerPlayNetworking.send(p, new HudPayload(king, monarchy.secondsLeft(), config.reignSeconds(),
                economy.balance(id), role, quest, uprising.active() ? "ВОССТАНИЕ" : events.title(),
                uprising.active() ? uprising.secondsLeft() : events.secondsLeft(), events.reversed(id), justice.kneeling(id)));
    }

    String name(UUID id) {
        ServerPlayer p = server.getPlayerList().getPlayer(id);
        return p == null ? "?" : p.getGameProfile().name();
    }

    private void onKingChanged(UUID previous, UUID current) {
        if (abilities != null) abilities.reset();
        if (challenges != null) challenges.onKingChanged(current);
        if (uprising != null) uprising.onKingChanged();
        if (justice != null) justice.amnesty();
        if (previous != null) {
            ServerPlayer old = server.getPlayerList().getPlayer(previous);
            if (old != null) RoyalItems.enforce(old, false, null);
        }
        if (current == null) return;
        ServerPlayer crowned = server.getPlayerList().getPlayer(current);
        if (crowned != null) Events.coronation(crowned);
        String king = name(current);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            p.connection.send(new ClientboundSetTitleTextPacket(Component.literal("НОВЫЙ КОРОЛЬ:")));
            p.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal(king)));
            p.level().playSound(null, p.getX(), p.getY(), p.getZ(),
                    SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.7f, 1.0f);
        }
    }

    void save() {
        Properties data = economy.save();
        data.setProperty("treasury", Long.toString(economy.treasury() + custom.reserved()));
        data.setProperty("reignId", Long.toString(monarchy.reignId()));
        data.setProperty("stipendPeriod", Long.toString(stipendPeriod));
        // Незакрытые ставки после перезапуска возвращаются игрокам.
        betting.stakes().forEach((id, amount) ->
                data.setProperty("balance." + id, Long.toString(economy.balance(id) + amount)));
        decrees.save(data);
        try {
            EconomyStore.save(dataFile, data);
        } catch (IOException e) {
            KingMod.LOG.error("Не удалось сохранить {}", dataFile, e);
        }
    }
}
