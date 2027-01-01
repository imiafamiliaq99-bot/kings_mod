package com.kingmod.fabric;

import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;

/** Корона: регистрация и принудительное соответствие «корона только на голове короля». */
final class CrownItems {
    static final ResourceKey<Item> KEY = ResourceKey.create(Registries.ITEM,
            Identifier.fromNamespaceAndPath(KingMod.ID, "crown"));

    static final Item CROWN = Registry.register(BuiltInRegistries.ITEM, KEY, new Item(new Item.Properties()
            .setId(KEY)
            .stacksTo(1)
            .component(DataComponents.EQUIPPABLE, Equippable.builder(EquipmentSlot.HEAD).setSwappable(false).build())));

    private CrownItems() {}

    static void init() {
        // Обращение к классу запускает регистрацию.
    }

    static void enforce(ServerPlayer player, boolean isKing) {
        var inventory = player.getInventory();
        ItemStack head = player.getItemBySlot(EquipmentSlot.HEAD);
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.is(CROWN) && !(isKing && stack == head)) inventory.setItem(i, ItemStack.EMPTY);
        }
        if (player.containerMenu.getCarried().is(CROWN)) player.containerMenu.setCarried(ItemStack.EMPTY);
        head = player.getItemBySlot(EquipmentSlot.HEAD);
        if (!isKing) {
            if (head.is(CROWN)) player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
            return;
        }
        if (head.is(CROWN)) return;
        // Прежний шлем не пропадает: кладём в инвентарь или роняем рядом.
        ItemStack old = head.copy();
        player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(CROWN));
        if (!old.isEmpty() && !inventory.add(old)) {
            player.level().addFreshEntity(new ItemEntity(player.level(), player.getX(), player.getY(), player.getZ(), old));
        }
    }
}
