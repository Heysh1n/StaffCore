package com.hs1n.staffcore.compat;

import dev.architectury.event.EventResult;
import dev.architectury.event.events.common.BlockEvent;
import dev.architectury.event.events.common.InteractionEvent;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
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
            case "pig" -> EntityType.PIG;
            case "cow" -> EntityType.COW;
            case "sheep" -> EntityType.SHEEP;
            case "chicken" -> EntityType.CHICKEN;
            case "wolf" -> EntityType.WOLF;
            case "cat" -> EntityType.CAT;
            case "fox" -> EntityType.FOX;
            case "creeper" -> EntityType.CREEPER;
            case "zombie" -> EntityType.ZOMBIE;
            case "skeleton" -> EntityType.SKELETON;
            case "enderman" -> EntityType.ENDERMAN;
            case "allay" -> EntityType.ALLAY;
            case "axolotl" -> EntityType.AXOLOTL;
            default -> null;
        };
    }

    static EntityType<Display.TextDisplay> textDisplayType() {
        return EntityType.TEXT_DISPLAY;
    }

    static EntityType<ItemEntity> itemEntityType() {
        return EntityType.ITEM;
    }

    static void registerBlockBreak(BlockBreakCallback callback) {
        BlockEvent.BREAK.register((level, pos, state, player, xp) -> callback.onBlockBreak(level, pos, state, player));
    }

    static void registerRightClickBlock(BlockClickCallback callback) {
        InteractionEvent.RIGHT_CLICK_BLOCK.register((player, hand, pos, face) ->
                toInteractionResult(callback.onBlockClick(player, hand, pos, face)));
    }

    static void registerLeftClickBlock(BlockClickCallback callback) {
        InteractionEvent.LEFT_CLICK_BLOCK.register((player, hand, pos, face) ->
                toInteractionResult(callback.onBlockClick(player, hand, pos, face)));
    }

    private static InteractionResult toInteractionResult(EventResult result) {
        if (result == null || !result.interruptsFurtherEvaluation()) {
            return InteractionResult.PASS;
        }
        return result.isFalse() ? InteractionResult.FAIL : InteractionResult.SUCCESS;
    }

    static void setEntityInvulnerable(Entity entity, boolean invulnerable) {
        if (entity != null) {
            entity.setInvulnerable(invulnerable);
        }
    }

    static PushReaction pistonIgnoreReaction() {
        return PushReaction.IGNORE;
    }

    static InteractionHand getUseItemOnHand(ServerboundUseItemOnPacket packet) {
        return packet.getHand();
    }

    static BlockHitResult getUseItemOnHitResult(ServerboundUseItemOnPacket packet) {
        return packet.getHitResult();
    }

    static InteractionHand getUseItemHand(ServerboundUseItemPacket packet) {
        return packet.getHand();
    }
}
