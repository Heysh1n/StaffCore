package com.hs1n.staffcore.gui;

import com.hs1n.heynightlib.util.TextFormatter;
import com.hs1n.staffcore.compat.StaffCompat;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.List;

public final class GuiItemBuilder {
    private final ItemStack stack;
    private final List<Component> lore = new ArrayList<>();

    private GuiItemBuilder(Item item, int count) {
        this.stack = new ItemStack(item, Math.max(1, count));
    }

    public static GuiItemBuilder of(Item item) {
        return new GuiItemBuilder(item, 1);
    }

    public static GuiItemBuilder of(Item item, int count) {
        return new GuiItemBuilder(item, count);
    }

    public GuiItemBuilder nameFormatted(String miniMessage) {
        stack.set(DataComponents.CUSTOM_NAME, TextFormatter.parseNoItalic(miniMessage));
        return this;
    }

    public GuiItemBuilder name(String text, TextColor color, boolean bold) {
        Style base = Style.EMPTY.withItalic(false).withColor(color).withBold(bold);
        stack.set(DataComponents.CUSTOM_NAME, TextFormatter.parse(text, base));
        return this;
    }

    public GuiItemBuilder name(String text, ChatFormatting color, boolean bold) {
        Style base = Style.EMPTY.withItalic(false).withColor(color).withBold(bold);
        stack.set(DataComponents.CUSTOM_NAME, TextFormatter.parse(text, base));
        return this;
    }

    public GuiItemBuilder loreFormatted(String miniMessage) {
        lore.add(TextFormatter.parseNoItalic(miniMessage));
        return this;
    }

    public GuiItemBuilder lore(String text, ChatFormatting color) {
        lore.add(TextFormatter.parse(text, Style.EMPTY.withItalic(false).withColor(color)));
        return this;
    }

    public GuiItemBuilder lore(String text, TextColor color) {
        lore.add(TextFormatter.parse(text, Style.EMPTY.withItalic(false).withColor(color)));
        return this;
    }

    public GuiItemBuilder glint() {
        stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        return this;
    }

    public GuiItemBuilder customModelData(int customModelData) {
        StaffCompat.applyCustomModelData(stack, customModelData);
        return this;
    }

    public ItemStack build() {
        if (!lore.isEmpty()) {
            stack.set(DataComponents.LORE, new ItemLore(lore));
        }
        return stack;
    }
}
