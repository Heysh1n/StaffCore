package com.hs1n.staffcore.mixin;

import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Display.class)
public interface DisplayInvoker {
    @Invoker("setBillboardConstraints")
    void staffcore$setBillboardConstraints(Display.BillboardConstraints constraints);

    @Invoker("setViewRange")
    void staffcore$setViewRange(float viewRange);

    @Invoker("setPosRotInterpolationDuration")
    void staffcore$setPosRotInterpolationDuration(int ticks);
}
