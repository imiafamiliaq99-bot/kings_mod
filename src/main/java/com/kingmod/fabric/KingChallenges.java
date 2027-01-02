package com.kingmod.fabric;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

/** Вызовы короля и серверно проверяемые состязания. */
final class KingChallenges {
    enum Game {
        CHESS("Шахматы", Items.BOOK, "Партия на доске 8×8. Ходы: /king match move e2 e4."),
        CHECKERS("Шашки", Items.REDSTONE, "Партия на доске 8×8. Ходы: /king match move b6 c5."),
        BACKGAMMON("Нарды", Items.BARREL, "Бросьте кубики: /king match roll. Затем /king match move 1 4."),
        PING_PONG("Пинг-понг", Items.SLIME_BALL, "Встаньте друг напротив друга. Следите за снежинкой и отбивайте её командой /king match hit. Игра до 11 очков с разницей 2."),
        QUIZ("Королевская викторина", Items.WRITABLE_BOOK, "10 вопросов на эрудицию. Ответ: /king match answer <ответ>.");

        final String title;
        final net.minecraft.world.item.Item icon;
        final String instructions;
        Game(String title, net.minecraft.world.item.Item icon, String instructions) {
            this.title=title; this.icon=icon; this.instructions=instructions;
        }
    }

    private record Pending(UUID challenger, UUID king, Game game, long expiresAt) {}
    private static final class Active {
        final UUID challenger, king;
        final Game game;
        final ChallengeGames session;
        Active(UUID challenger, UUID king, Game game, long now) {
            this.challenger=challenger; this.king=king; this.game=game;
            this.session=new ChallengeGames(game, challenger, king, now);
        }
    }

    private final KingGame game;
    private Pending pending;
    private Active active;

    KingChallenges(KingGame game) { this.game=game; }

    void openGames(ServerPlayer challenger) {
        if(game.monarchy().isKing(challenger.getUUID())) { Abilities.tell(challenger,"Король не может вызвать самого себя."); return; }
        ServerPlayer king=game.king();
        if(king==null) { Abilities.tell(challenger,"Сейчас на троне никого нет."); return; }
        if(game.uprising().active()) { Abilities.tell(challenger,"Во время восстания вызовы не принимаются."); return; }
        if(pending!=null||active!=null) { Abilities.tell(challenger,"Уже существует вызов короля. Дождитесь его завершения."); return; }
        List<Menus.Button> buttons=new ArrayList<>();
        for(Game type:Game.values()) buttons.add(new Menus.Button(type.icon,type.title,type.instructions,()->challenge(challenger,type)));
        buttons.add(new Menus.Button(Items.BARRIER,"Отмена","Закрыть меню",()->{}));
        Menus.open(challenger,"Выберите испытание короля",buttons);
    }

    private void challenge(ServerPlayer challenger,Game type) {
        ServerPlayer king=game.king();
        if(king==null||!game.monarchy().isKing(king.getUUID())) { Abilities.tell(challenger,"Король уже сменился. Попробуйте снова."); return; }
        if(pending!=null||active!=null) { Abilities.tell(challenger,"Другой вызов уже рассматривается."); return; }
        if(challenger.getUUID().equals(king.getUUID())||game.uprising().active()) return;
        pending=new Pending(challenger.getUUID(),king.getUUID(),type,game.server().overworld().getGameTime()+1200);
        Abilities.tell(challenger,"Вызов отправлен королю: "+type.title+". Ожидайте ответа.");
        Abilities.tell(king,challenger.getGameProfile().name()+" вызывает вас на испытание: "+type.title+".");
        Menus.open(king,"Вызов на трон",List.of(
                new Menus.Button(Items.EMERALD,"Принять",type.instructions,()->accept(king)),
                new Menus.Button(Items.BARRIER,"Отказаться","Сохранить трон без состязания",()->refuse(king))));
    }

    private void accept(ServerPlayer king) {
        if(pending==null||!pending.king().equals(king.getUUID())||!game.monarchy().isKing(king.getUUID())) {
            Abilities.tell(king,"Этот вызов уже недействителен."); return;
        }
        if(game.uprising().active()) return;
        ServerPlayer challenger=game.server().getPlayerList().getPlayer(pending.challenger());
        if(challenger==null) { pending=null; return; }
        active=new Active(pending.challenger(),pending.king(),pending.game(),game.server().overworld().getGameTime());
        pending=null;
        game.betting().open(active.challenger,active.king);
        broadcast("Король принял вызов "+challenger.getGameProfile().name()+"! Испытание: "+active.game.title+".");
        broadcast("Управление: /king match status. "+active.game.instructions);
        if(active.game==Game.QUIZ) broadcast(active.session.status(game.server().overworld().getGameTime()));
    }

    private void refuse(ServerPlayer king) {
        if(pending==null||!pending.king().equals(king.getUUID()))return;
        ServerPlayer challenger=game.server().getPlayerList().getPlayer(pending.challenger());
        pending=null;
        Abilities.tell(king,"Вы отказались от испытания. Корона остаётся у вас.");
        if(challenger!=null)Abilities.tell(challenger,"Король отказался от вызова. Титул остаётся у него.");
    }

    void status(ServerPlayer player) {
        if(active==null) { Abilities.tell(player,"Активного состязания нет."); return; }
        if(!isParticipant(player)) { Abilities.tell(player,"Вы не участник состязания."); return; }
        tellParticipants(active.session.status(game.server().overworld().getGameTime()));
    }
    void move(ServerPlayer player,String from,String to) { act(player,active==null?"Состязание не начато.":active.session.move(player,from,to)); }
    void roll(ServerPlayer player) { act(player,active==null?"Состязание не начато.":active.session.roll(player)); }
    void pass(ServerPlayer player) { act(player,active==null?"Состязание не начато.":active.session.pass(player)); }
    void answer(ServerPlayer player,String answer) { act(player,active==null?"Состязание не начато.":active.session.answer(player,answer,game.server().overworld().getGameTime())); }
    void point(ServerPlayer player,String side) { act(player,active==null?"Состязание не начато.":active.session.point(player,side)); }
    void hit(ServerPlayer player) { act(player,active==null?"Состязание не начато.":active.session.hit(player)); }

    private void act(ServerPlayer player,String message) {
        if(active==null) { Abilities.tell(player,message); return; }
        if(!isParticipant(player)) { Abilities.tell(player,"Вы не участник состязания."); return; }
        tellParticipants(message);
        finishIfNeeded();
    }
    private boolean isParticipant(ServerPlayer p) { return active!=null&&(p.getUUID().equals(active.king)||p.getUUID().equals(active.challenger)); }
    private void tellParticipants(String message) {
        if(active==null)return;
        ServerPlayer a=game.server().getPlayerList().getPlayer(active.challenger);
        ServerPlayer b=game.server().getPlayerList().getPlayer(active.king);
        if(a!=null)Abilities.tell(a,message);
        if(b!=null)Abilities.tell(b,message);
    }
    private void finishIfNeeded() {
        if(active==null||!active.session.isFinished())return;
        ChallengeGames.Result result=active.session.result();
        settle(result);
    }
    private void settle(ChallengeGames.Result result) {
        Active match=active; active=null;
        game.betting().close(result==ChallengeGames.Result.KING ? Boolean.TRUE
                : result==ChallengeGames.Result.CHALLENGER ? Boolean.FALSE : null);
        if(result==ChallengeGames.Result.KING) {
            game.economy().stipend(100,Long.MAX_VALUE);
            broadcast("Король победил в испытании и получает 100 МВ в казну. Трон сохранён.");
        } else if(result==ChallengeGames.Result.CHALLENGER) {
            ServerPlayer challenger=game.server().getPlayerList().getPlayer(match.challenger);
            if(challenger!=null&&game.monarchy().crown(challenger.getUUID()))
                broadcast(challenger.getGameProfile().name()+" победил короля и занял трон!");
            else broadcast("Претендент победил, но покинул сервер до передачи короны.");
        } else broadcast("Испытание завершилось вничью. Король сохраняет трон, казна не меняется.");
        game.save();
    }

    void onDisconnect(ServerPlayer player) {
        UUID id=player.getUUID();
        if(pending!=null&&(pending.king().equals(id)||pending.challenger().equals(id))) {
            UUID other=pending.challenger().equals(id)?pending.king():pending.challenger();
            pending=null;
            ServerPlayer recipient=game.server().getPlayerList().getPlayer(other);
            if(recipient!=null)Abilities.tell(recipient,"Вызов отменён: один из участников вышел с сервера.");
        }
        if(active==null||(!active.king.equals(id)&&!active.challenger.equals(id)))return;
        Active match=active; active=null;
        // Выход участника ставки не решает: иначе исход можно подстроить.
        game.betting().close(null);
        if(id.equals(match.challenger)) {
            game.economy().stipend(100,Long.MAX_VALUE);
            broadcast("Претендент покинул сервер во время игры. Король побеждает и получает 100 МВ в казну.");
        } else {
            ServerPlayer challenger=game.server().getPlayerList().getPlayer(match.challenger);
            if(challenger!=null&&game.monarchy().crown(challenger.getUUID()))
                broadcast("Король покинул сервер во время игры. Претендент автоматически получает корону!");
        }
        game.save();
    }

    /** Прерывает вызов и партию без победителя. */
    void cancel(String reason) {
        if(pending==null&&active==null)return;
        pending=null;
        active=null;
        game.betting().close(null);
        broadcast(reason);
    }

    /** Партия с уже свергнутым королём теряет смысл. */
    void onKingChanged(UUID current) {
        if(active!=null&&!active.king.equals(current)) cancel("Король сменился: испытание отменено.");
        else if(pending!=null&&!pending.king().equals(current)) cancel("Король сменился: вызов отменён.");
    }

    void tick() {
        long now=game.server().overworld().getGameTime();
        if(pending!=null&&now>pending.expiresAt()) {
            ServerPlayer challenger=game.server().getPlayerList().getPlayer(pending.challenger());
            if(challenger!=null)Abilities.tell(challenger,"Время ожидания ответа истекло. Вызов отменён.");
            pending=null;
        }
        if(active!=null) {
            ServerPlayer a=game.server().getPlayerList().getPlayer(active.challenger);
            ServerPlayer b=game.server().getPlayerList().getPlayer(active.king);
            String update=active.session.tick(now,a,b);
            if(!update.isEmpty())tellParticipants(update);
            finishIfNeeded();
        }
    }
    private void broadcast(String message) { game.server().getPlayerList().getPlayers().forEach(p->Abilities.tell(p,message)); }
}
