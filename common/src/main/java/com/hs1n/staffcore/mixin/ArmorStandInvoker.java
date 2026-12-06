package com.hs1n.staffcore.mixin;

import net.minecraft.world.entity.decoration.ArmorStand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ArmorStand.class)
public interface ArmorStandInvoker {
    @Invoker("setMarker")
    void staffcore$setMarker(boolean marker);
}
