package com.kingmod.fabric;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

/**
 * Система вызова действующего монарха. Для настольных игр результат подтверждают
 * оба участника; это не позволяет одному игроку единолично присвоить победу.
 */
final class KingChallenges {
    enum Game {
        CHESS("Шахматы", Items.BOOK, "Сыграйте партию в шахматы."),
        CHECKERS("Шашки", Items.REDSTONE, "Сыграйте партию в шашки."),
        BACKGAMMON("Нарды", Items.BARREL, "Сыграйте партию в нарды."),
        PING_PONG("Пинг-понг", Items.SLIME_BALL, "Сыграйте матч до 11 очков (разница минимум 2)."),
        SWORD("Бой на мечах", Items.IRON_SWORD, "Сразитесь на арене; используйте обычные игровые правила сервера.");

        final String title;
        final net.minecraft.world.item.Item icon;
        final String instructions;
        Game(String title, net.minecraft.world.item.Item icon, String instructions) {
            this.title = title; this.icon = icon; this.instructions = instructions;
        }
    }

    private record Pending(UUID challenger, UUID king, Game game, long expiresAt) {}
    private static final class Active {
        final UUID challenger;
        final UUID king;
        final Game game;
        final Map<UUID, String> votes = new java.util.HashMap<>();
        Active(UUID challenger, UUID king, Game game) {
            this.challenger = challenger; this.king = king; this.game = game;
        }
    }

    private final KingGame game;
    private Pending pending;
    private Active active;

    KingChallenges(KingGame game) { this.game = game; }

    void openGames(ServerPlayer challenger) {
        if (game.monarchy().isKing(challenger.getUUID())) {
            Abilities.tell(challenger, "Король не может вызвать самого себя.");
            return;
        }
        ServerPlayer king = game.king();
        if (king == null) {
            Abilities.tell(challenger, "Сейчас на троне никого нет.");
            return;
        }
        if (pending != null || active != null) {
            Abilities.tell(challenger, "Уже существует вызов короля. Дождитесь его завершения.");
            return;
        }
        java.util.List<Menus.Button> buttons = new java.util.ArrayList<>();
        for (Game type : Game.values()) {
            buttons.add(new Menus.Button(type.icon, type.title, type.instructions,
                    () -> challenge(challenger, type)));
        }
        buttons.add(new Menus.Button(Items.BARRIER, "Отмена", "Закрыть меню", () -> {}));
        Menus.open(challenger, "Выберите испытание короля", buttons);
    }

    private void challenge(ServerPlayer challenger, Game type) {
        ServerPlayer king = game.king();
        if (king == null || !game.monarchy().isKing(king.getUUID())) {
            Abilities.tell(challenger, "Король уже сменился. Попробуйте снова.");
            return;
        }
        if (pending != null || active != null) {
            Abilities.tell(challenger, "Другой вызов уже рассматривается.");
            return;
        }
        if (challenger.getUUID().equals(king.getUUID())) return;
        pending = new Pending(challenger.getUUID(), king.getUUID(), type,
                game.server().overworld().getGameTime() + 20L * 60L);
        Abilities.tell(challenger, "Вызов отправлен королю: " + type.title + ". Ожидайте ответа.");
        Abilities.tell(king, challenger.getGameProfile().name() + " вызывает вас на испытание: " + type.title + ".");
        Menus.open(king, "Вызов на трон", java.util.List.of(
                new Menus.Button(Items.LIME_CONCRETE, "Принять", type.instructions, () -> accept(king)),
                new Menus.Button(Items.RED_CONCRETE, "Отказаться", "Сохранить трон без состязания", () -> refuse(king))
        ));
    }

    private void accept(ServerPlayer king) {
        if (pending == null || !pending.king().equals(king.getUUID())
                || !game.monarchy().isKing(king.getUUID())) {
            Abilities.tell(king, "Этот вызов уже недействителен.");
            return;
        }
        ServerPlayer challenger = game.server().getPlayerList().getPlayer(pending.challenger());
        if (challenger == null) { pending = null; return; }
        active = new Active(pending.challenger(), pending.king(), pending.game());
        Game type = pending.game();
        pending = null;
        broadcast("Король принял вызов " + challenger.getGameProfile().name() + "! Испытание: " + type.title + ".");
        Abilities.tell(challenger, "Король принял вызов. " + type.instructions);
        Abilities.tell(king, "Вы приняли вызов. " + type.instructions);
        Abilities.tell(challenger, "После игры оба участника должны подтвердить итог: /king match confirm challenger, king или draw.");
        Abilities.tell(king, "После игры оба участника должны подтвердить итог: /king match confirm challenger, king или draw.");
    }

    private void refuse(ServerPlayer king) {
        if (pending == null || !pending.king().equals(king.getUUID())) return;
        ServerPlayer challenger = game.server().getPlayerList().getPlayer(pending.challenger());
        pending = null;
        Abilities.tell(king, "Вы отказались от испытания. Корона остаётся у вас.");
        if (challenger != null) Abilities.tell(challenger, "Король отказался от вызова. Титул остаётся у него.");
    }

    boolean isDueling(UUID player) {
        return active != null && active.game == Game.SWORD
                && (active.king.equals(player) || active.challenger.equals(player));
    }

    void confirm(ServerPlayer player, String result) {
        if (active == null) { Abilities.tell(player, "Сейчас нет активного испытания."); return; }
        UUID id = player.getUUID();
        if (!id.equals(active.king) && !id.equals(active.challenger)) {
            Abilities.tell(player, "Подтвердить результат могут только участники.");
            return;
        }
        String normalized = result.toLowerCase(java.util.Locale.ROOT);
        if (!normalized.equals("king") && !normalized.equals("challenger") && !normalized.equals("draw")) {
            Abilities.tell(player, "Укажите: king, challenger или draw.");
            return;
        }
        active.votes.put(id, normalized);
        Abilities.tell(player, "Ваш голос зафиксирован: " + normalized + ". Ожидается подтверждение второго участника.");
        if (active.votes.size() < 2) return;
        String first = active.votes.get(active.king);
        String second = active.votes.get(active.challenger);
        if (!first.equals(second)) {
            active.votes.clear();
            broadcast("Результаты не совпали. Голоса сброшены; участники должны согласовать итог.");
            return;
        }
        settle(first);
    }

    private void settle(String result) {
        Active match = active;
        active = null;
        if (result.equals("king")) {
            game.economy().stipend(100, Long.MAX_VALUE);
            broadcast("Король победил в испытании и получает 100 МВ в казну. Трон сохранён.");
        } else if (result.equals("challenger")) {
            ServerPlayer challenger = game.server().getPlayerList().getPlayer(match.challenger);
            if (challenger != null && game.monarchy().crown(challenger.getUUID())) {
                broadcast(challenger.getGameProfile().name() + " победил короля и занял трон!");
            } else {
                broadcast("Победа претендента подтверждена, но он покинул сервер. Корона будет передана обычным порядком.");
            }
        } else {
            broadcast("Испытание завершилось вничью. Король сохраняет трон, казна не меняется.");
        }
        game.save();
    }

    void onDisconnect(ServerPlayer player) {
        UUID id = player.getUUID();
        if (pending != null && (pending.king().equals(id) || pending.challenger().equals(id))) {
            UUID challenger = pending.challenger();
            pending = null;
            ServerPlayer other = game.server().getPlayerList().getPlayer(
                    challenger.equals(id) ? game.monarchy().king().orElse(null) : challenger);
            if (other != null) Abilities.tell(other, "Вызов отменён: один из участников вышел с сервера.");
        }
        if (active == null || (!active.king.equals(id) && !active.challenger.equals(id))) return;
        Active match = active;
        active = null;
        if (id.equals(match.challenger)) {
            game.economy().stipend(100, Long.MAX_VALUE);
            broadcast("Претендент покинул сервер во время испытания. Король побеждает и получает 100 МВ в казну.");
        } else {
            ServerPlayer challenger = game.server().getPlayerList().getPlayer(match.challenger);
            if (challenger != null && game.monarchy().crown(challenger.getUUID())) {
                broadcast("Король покинул сервер во время испытания. Претендент автоматически получает корону!");
            }
        }
        game.save();
    }

    void tick() {
        if (pending != null && game.server().overworld().getGameTime() > pending.expiresAt()) {
            ServerPlayer challenger = game.server().getPlayerList().getPlayer(pending.challenger());
            if (challenger != null) Abilities.tell(challenger, "Время ожидания ответа истекло. Вызов отменён.");
            pending = null;
        }
    }

    private void broadcast(String message) {
        game.server().getPlayerList().getPlayers().forEach(p -> Abilities.tell(p, message));
    }
}
