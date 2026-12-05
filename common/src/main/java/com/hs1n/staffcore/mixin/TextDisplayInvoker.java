package com.hs1n.staffcore.mixin;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Display.TextDisplay.class)
public interface TextDisplayInvoker {
    @Invoker("setText")
    void staffcore$setText(Component text);

    @Invoker("setFlags")
    void staffcore$setFlags(byte flags);

    @Invoker("setBackgroundColor")
    void staffcore$setBackgroundColor(int color);
}
