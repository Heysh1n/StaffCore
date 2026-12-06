package com.hs1n.staffcore.compat;

import dev.architectury.event.events.common.BlockEvent;
import dev.architectury.event.events.common.InteractionEvent;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;

import java.util.Locale;

final class StaffCompat26Bridge {
    private StaffCompat26Bridge() {
    }

    static EntityType<?> mobEntityType(String mobKey) {
        if (mobKey == null || mobKey.isBlank()) {
            return null;
        }
        return switch (mobKey.trim().toLowerCase(Locale.ROOT)) {
            case "pig" -> EntityTypes.PIG;
            case "cow" -> EntityTypes.COW;
            case "sheep" -> EntityTypes.SHEEP;
            case "chicken" -> EntityTypes.CHICKEN;
            case "wolf" -> EntityTypes.WOLF;
            case "cat" -> EntityTypes.CAT;
            case "fox" -> EntityTypes.FOX;
            case "creeper" -> EntityTypes.CREEPER;
            case "zombie" -> EntityTypes.ZOMBIE;
            case "skeleton" -> EntityTypes.SKELETON;
            case "enderman" -> EntityTypes.ENDERMAN;
            case "allay" -> EntityTypes.ALLAY;
            case "axolotl" -> EntityTypes.AXOLOTL;
            default -> null;
        };
    }

    static EntityType<Display.TextDisplay> textDisplayType() {
        return EntityTypes.TEXT_DISPLAY;
    }

    static EntityType<ItemEntity> itemEntityType() {
        return EntityTypes.ITEM;
    }

    static void registerBlockBreak(BlockBreakCallback callback) {
        BlockEvent.BREAK.register((level, pos, state, player) -> callback.onBlockBreak(level, pos, state, player));
    }

    static void registerRightClickBlock(BlockClickCallback callback) {
        InteractionEvent.RIGHT_CLICK_BLOCK.register(callback::onBlockClick);
    }

    static void registerLeftClickBlock(BlockClickCallback callback) {
        InteractionEvent.LEFT_CLICK_BLOCK.register(callback::onBlockClick);
    }

    static void setEntityInvulnerable(Entity entity, boolean invulnerable) {
        if (entity != null) {
            entity.setPermanentlyInvulnerable(invulnerable);
        }
    }

    static PushReaction pistonIgnoreReaction() {
        return PushReaction.IGNORE_ENTITY;
    }

    static InteractionHand getUseItemOnHand(ServerboundUseItemOnPacket packet) {
        return packet.hand();
    }

    static BlockHitResult getUseItemOnHitResult(ServerboundUseItemOnPacket packet) {
        return packet.hitResult();
    }

    static InteractionHand getUseItemHand(ServerboundUseItemPacket packet) {
        return packet.hand();
    }
}
