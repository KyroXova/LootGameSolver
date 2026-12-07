package com.kyroxova.lootgamesolver.client.storage;

import static org.junit.Assert.*;

import net.minecraft.inventory.InventoryBasic;
import net.minecraft.tileentity.TileEntityChest;

import org.junit.Test;

public class MarkedStorageDepositTest {

    @Test
    public void matchesTheClientPlaceholderForSingleAndAdjacentDoubleChests() {
        TileEntityChest marked = new TileEntityChest();
        InventoryBasic single = new InventoryBasic("chest", false, 27);
        InventoryBasic doubled = new InventoryBasic("chest", false, 54);
        assertTrue(MarkedStorageDeposit.vanillaChestSizes(marked, single, false));
        assertFalse(MarkedStorageDeposit.vanillaChestSizes(marked, doubled, false));
        assertTrue(MarkedStorageDeposit.vanillaChestSizes(marked, doubled, true));
        assertFalse(MarkedStorageDeposit.vanillaChestSizes(marked, new InventoryBasic("other", false, 9), true));
    }

    @Test
    public void allowsSafeChestOpenersAndRejectsUnsafeTools() {
        assertTrue(MarkedStorageDeposit.isSafeChestOpener(null));
        assertTrue(
            MarkedStorageDeposit.isSafeChestOpener(new net.minecraft.item.ItemStack(new net.minecraft.item.Item())));
        assertTrue(
            MarkedStorageDeposit
                .isSafeChestOpener(new net.minecraft.item.ItemStack(new net.minecraft.item.ItemFood(4, false))));
        assertFalse(
            MarkedStorageDeposit.isSafeChestOpener(
                new net.minecraft.item.ItemStack(
                    new net.minecraft.item.ItemPickaxe(net.minecraft.item.Item.ToolMaterial.IRON) {})));
        assertFalse(
            MarkedStorageDeposit.isSafeChestOpener(
                new net.minecraft.item.ItemStack(new net.minecraft.item.ItemBucket(net.minecraft.init.Blocks.air))));
    }
}
