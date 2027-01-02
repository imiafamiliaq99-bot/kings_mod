package com.kingmod.fabric;

import com.kingmod.core.RoyalEvent;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.CameraType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Настоящий клиент: интерфейс, корона, меню и «День наоборот». Скриншоты смотрит разработчик. */
public final class ClientCheck implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        try (var world = context.worldBuilder().create()) {
            world.getConnection().waitForChunksRender();
            var server = world.getServer();
            context.waitTicks(30);
            context.takeScreenshot("01_new_king_and_hud");
            context.waitTicks(80);
            context.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
            context.waitTicks(20);
            context.takeScreenshot("02_own_crown");
            context.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));

            server.runOnServer(s -> {
                KingGame game = KingMod.game();
                ServerPlayer me = s.getPlayerList().getPlayers().get(0);
                me.teleportTo(me.level(), me.getX(), me.getY(), me.getZ(), java.util.Set.of(), 0, 10, false);
                game.spawnHuman(me.level(), me.getX(), me.getY(), me.getZ() + 3);
                game.monarchy().crown(me.getUUID());
                game.abilities().dress(game.human().getUUID(), RoyalItems.JESTER_CAP, 300);
            });
            context.waitTicks(100);
            context.takeScreenshot("03_human_with_hat");

            server.runOnServer(s -> {
                KingGame game = KingMod.game();
                ServerPlayer me = s.getPlayerList().getPlayers().get(0);
                game.economy().grant(me.getUUID(), 500);
                game.shop().openResources(me);
            });
            context.waitTicks(20);
            context.takeScreenshot("04_shop");
            server.runOnServer(s -> s.getPlayerList().getPlayers().get(0).closeContainer());
            context.waitTicks(10);
            server.runOnServer(s -> KingMod.game().casino().open(s.getPlayerList().getPlayers().get(0)));
            context.waitTicks(20);
            context.takeScreenshot("04_casino");
            server.runOnServer(s -> s.getPlayerList().getPlayers().get(0).closeContainer());
            context.waitTicks(10);

            server.runOnServer(s -> {
                KingGame game = KingMod.game();
                game.justice().punish(s.getPlayerList().getPlayers().get(0), game.human(), Justice.Kind.ZOMBIE);
            });
            context.waitTicks(30);
            context.takeScreenshot("07_zombie_in_sun");
            boolean burning = server.computeOnServer(s -> KingMod.game().human().isOnFire());
            if (!burning) throw new AssertionError("Зомби не горит на солнце");

            // Королём становится манекен, и начинается «День наоборот»: «вперёд» должно вести назад.
            server.runOnServer(s -> {
                KingGame game = KingMod.game();
                game.monarchy().crown(game.human().getUUID());
            });
            context.waitTicks(25);
            context.takeScreenshot("05_new_king_title");
            context.waitTicks(80);
            server.runOnServer(s -> KingMod.game().events().start(RoyalEvent.REVERSE));
            context.waitTicks(60);
            Vec3 before = context.computeOnClient(mc -> mc.player.position());
            context.getInput().holdKeyFor(options -> options.keyUp, 20);
            context.waitTicks(10);
            Vec3 after = context.computeOnClient(mc -> mc.player.position());
            context.takeScreenshot("06_reverse_day");
            // Взгляд направлен в +Z, значит при обратном управлении Z уменьшается.
            if (!(after.z < before.z - 0.5)) {
                throw new AssertionError("День наоборот не сработал: z " + before.z + " -> " + after.z);
            }
        }
    }
}
