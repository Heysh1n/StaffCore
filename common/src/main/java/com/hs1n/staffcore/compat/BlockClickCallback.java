package com.hs1n.staffcore.compat;

import dev.architectury.event.EventResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;

@FunctionalInterface
public interface BlockClickCallback {
    EventResult onBlockClick(Player player, InteractionHand hand, BlockPos pos, Direction face);
}
