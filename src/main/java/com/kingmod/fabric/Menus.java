package com.kingmod.fabric;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

/** GUI на обычном сундуке: предметы — это кнопки, забрать их нельзя. */
final class Menus {
    record Button(Item icon, String label, String hint, Runnable action) {}

    private Menus() {}

    static void open(ServerPlayer player, String title, List<Button> buttons) {
        openPicker(player, title, buttons, null);
    }

    /** То же меню, но щелчок по предмету в инвентаре игрока передаётся в pick. */
    static void openPicker(ServerPlayer player, String title, List<Button> buttons, Consumer<ItemStack> pick) {
        SimpleContainer container = new SimpleContainer(27);
        Map<Integer, Runnable> actions = new HashMap<>();
        for (int i = 0; i < Math.min(27, buttons.size()); i++) {
            Button b = buttons.get(i);
            ItemStack stack = new ItemStack(b.icon());
            stack.set(DataComponents.CUSTOM_NAME, Component.literal(b.label()));
            stack.set(DataComponents.LORE, new ItemLore(List.of(Component.literal(b.hint()))));
            container.setItem(i, stack);
            actions.put(i, b.action());
        }
        player.openMenu(new SimpleMenuProvider(
                (id, inventory, p) -> new ButtonMenu(id, inventory, container, actions, pick), Component.literal(title)));
    }

    private static final class ButtonMenu extends ChestMenu {
        private final Map<Integer, Runnable> actions;

        private final Consumer<ItemStack> pick;

        ButtonMenu(int id, Inventory inventory, SimpleContainer container, Map<Integer, Runnable> actions,
                   Consumer<ItemStack> pick) {
            super(MenuType.GENERIC_9x3, id, inventory, container, 3);
            this.actions = actions;
            this.pick = pick;
        }

        @Override
        public void clicked(int slot, int button, ContainerInput input, Player player) {
            // super не вызывается: ни один предмет не перемещается.
            Runnable action = input == ContainerInput.PICKUP ? actions.get(slot) : null;
            if (action != null) {
                action.run();
            } else if (pick != null && input == ContainerInput.PICKUP && slot >= 27 && slot < slots.size()
                    && !slots.get(slot).getItem().isEmpty()) {
                pick.accept(slots.get(slot).getItem());
            }
            sendAllDataToRemote();
        }

        @Override
        public ItemStack quickMoveStack(Player player, int slot) {
            return ItemStack.EMPTY;
        }
    }
}
