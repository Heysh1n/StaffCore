package com.hs1n.staffcore.compat;

import dev.architectury.event.EventResult;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

@FunctionalInterface
public interface BlockBreakCallback {
    EventResult onBlockBreak(Level level, BlockPos pos, BlockState state, ServerPlayer player);
}
