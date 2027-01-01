package com.kingmod.fabric;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.equipment.Equippable;

/** Все предметы мода и серверные правила их владения. */
final class RoyalItems {
    static final Item CROWN = register("crown", "Знак монаршей власти", true);
    static final Item MENU = register("royal_menu", "ПКМ: открыть магазин, казино и поручения", false);

    static final Item LEASH = register("monarch_leash", "ПКМ по игроку: слуга. Shift+ПКМ: оседлать", false);
    static final Item BELL = register("royal_bell", "ПКМ: звонарь. Shift+ПКМ: шут. В воздух: звон", false);
    static final Item ROD = register("justice_rod", "ПКМ: модный приговор. Shift+ПКМ: прыгун", false);
    static final Item DECREE = register("royal_decree", "ПКМ: телохранитель. Shift+ПКМ: приказ", false);
    static final Item CARROT = register("power_carrot", "ПКМ по игроку: 30 секунд следовать за вами", false);
    static final Item HORN = register("greatness_horn", "ПКМ: потребовать поклонов", false);
    static final List<Item> REGALIA = List.of(LEASH, BELL, ROD, DECREE, CARROT, HORN);

    static final Item JESTER_CAP = register("jester_cap", "Колпак дворцового шута", true);
    static final Item JOKE_BUCKET = register("joke_bucket", "Модный приговор", true);
    static final Item JOKE_PUMPKIN = register("joke_pumpkin", "Модный приговор", true);
    static final Item JOKE_POT = register("joke_pot", "Модный приговор", true);
    static final Item VEIL = register("wedding_veil", "Совет да любовь", true);
    static final Item TOP_HAT = register("top_hat", "Жених при параде", true);
    static final List<Item> HATS = List.of(JESTER_CAP, JOKE_BUCKET, JOKE_PUMPKIN, JOKE_POT, VEIL, TOP_HAT);

    // Косметика из магазина: обычные вещи, их никто не отбирает.
    static final Item PEASANT_HAT = register("peasant_hat", "Скромно, но со вкусом", true);
    static final Item DIADEM = register("gold_diadem", "Почти корона", true);
    static final Item FOOL_CAP = register("fool_cap", "Шутите на свои деньги", true);

    private RoyalItems() {}

    private static Item register(String name, String hint, boolean wearable) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM,
                Identifier.fromNamespaceAndPath(KingMod.ID, name));
        Item.Properties props = new Item.Properties().setId(key).stacksTo(1)
                .component(DataComponents.LORE, new ItemLore(List.of(Component.literal(hint))));
        if (wearable) {
            props.component(DataComponents.EQUIPPABLE,
                    Equippable.builder(EquipmentSlot.HEAD).setSwappable(false).build());
        }
        return Registry.register(BuiltInRegistries.ITEM, key, new Item(props));
    }

    static void init() {
        // Обращение к классу запускает регистрацию.
    }

    static boolean isModItem(ItemStack stack) {
        Item item = stack.getItem();
        return item == CROWN || item == MENU || REGALIA.contains(item) || HATS.contains(item);
    }

    /**
     * Приводит инвентарь в соответствие с ролью: корона и регалии только у короля,
     * временный головной убор (hat, может быть null) только на голове.
     */
    static void enforce(ServerPlayer player, boolean isKing, Item hat) {
        var inventory = player.getInventory();
        ItemStack head = player.getItemBySlot(EquipmentSlot.HEAD);
        List<Item> seen = new ArrayList<>();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (!isModItem(stack)) continue;
            boolean keep;
            if (stack.is(MENU)) keep = true;
            else if (stack.is(CROWN)) keep = isKing && stack == head;
            else if (HATS.contains(stack.getItem())) keep = stack == head && stack.getItem() == hat;
            else keep = isKing && !seen.contains(stack.getItem());
            if (keep) seen.add(stack.getItem());
            else inventory.setItem(i, ItemStack.EMPTY);
        }
        ItemStack carried = player.containerMenu.getCarried();
        if (isModItem(carried)) {
            if (carried.is(MENU)) {
                // Меню доступно каждому игроку.
            } else if (isKing && REGALIA.contains(carried.getItem()) && !seen.contains(carried.getItem())) {
                seen.add(carried.getItem());
            } else {
                player.containerMenu.setCarried(ItemStack.EMPTY);
            }
        }
        head = player.getItemBySlot(EquipmentSlot.HEAD);
        if (isModItem(head) && !head.is(CROWN) && head.getItem() != hat) {
            player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
        } else if (head.is(CROWN) && !isKing) {
            player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
        }
        if (isKing) {
            crown(player);
            for (Item item : REGALIA) {
                if (!seen.contains(item)) inventory.add(new ItemStack(item));
            }
        } else if (hat != null && player.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) {
            player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(hat));
        }
        // Предмет меню нельзя потерять: выброшенный экземпляр удаляется сервером,
        // а меню автоматически возвращается в инвентарь владельца.
        boolean hasMenu = player.containerMenu.getCarried().is(MENU);
        for (int i = 0; i < inventory.getContainerSize() && !hasMenu; i++) {
            hasMenu = inventory.getItem(i).is(MENU);
        }
        if (!hasMenu) inventory.add(new ItemStack(MENU));
    }

    private static void crown(ServerPlayer player) {
        ItemStack head = player.getItemBySlot(EquipmentSlot.HEAD);
        if (head.is(CROWN)) return;
        // Прежний шлем не пропадает: кладём в инвентарь или роняем рядом.
        ItemStack old = head.copy();
        player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(CROWN));
        if (!old.isEmpty() && !player.getInventory().add(old)) {
            player.level().addFreshEntity(
                    new ItemEntity(player.level(), player.getX(), player.getY(), player.getZ(), old));
        }
    }
}
