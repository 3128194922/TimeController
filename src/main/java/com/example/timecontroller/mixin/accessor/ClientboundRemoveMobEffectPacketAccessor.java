package com.example.timecontroller.mixin.accessor;

import net.minecraft.network.protocol.game.ClientboundRemoveMobEffectPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ClientboundRemoveMobEffectPacket.class)
public interface ClientboundRemoveMobEffectPacketAccessor {

    @Accessor("entityId")
    int timecontroller$getEntityId();
}
