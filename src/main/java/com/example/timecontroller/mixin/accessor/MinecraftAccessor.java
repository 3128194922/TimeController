package com.example.timecontroller.mixin.accessor;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * 读取 {@link Minecraft} 的暂停插值字段 (package-private)。
 */
@Mixin(Minecraft.class)
public interface MinecraftAccessor {

    @Accessor("pausePartialTick")
    float getPausePartialTick();
}
