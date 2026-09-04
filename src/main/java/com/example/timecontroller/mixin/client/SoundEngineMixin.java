package com.example.timecontroller.mixin.client;

import com.example.timecontroller.client.ClientTimeSlowManager;
import com.example.timecontroller.client.SlowedSoundInstance;
import com.example.timecontroller.client.SlowedTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 客户端音效时缓 Mixin
 * <p>
 * 带世界坐标的音效按其发生位置的时缓速率降低 pitch (慢放感);
 * 相对/全局音效 (UI、音乐) 不受影响。
 * rate=0 时降至 0.05 下限 (完全静音会破坏环境感)。
 */
@Mixin(SoundEngine.class)
public abstract class SoundEngineMixin {

    @Inject(method = "play(Lnet/minecraft/client/resources/sounds/SoundInstance;)V",
            at = @At("HEAD"), cancellable = true)
    private void timeController$slowSound(SoundInstance sound, CallbackInfo ci) {
        if (sound instanceof SlowedSoundInstance || sound.isRelative()) {
            return;
        }
        double rate = ClientTimeSlowManager.getRateAt(sound.getX(), sound.getY(), sound.getZ());
        if (rate >= 1.0) {
            return;
        }
        float pitchScale = (float) Math.max(rate, 0.05);
        SoundInstance wrapped = sound instanceof TickableSoundInstance tickable
                ? new SlowedTickableSoundInstance(tickable, pitchScale)
                : new SlowedSoundInstance(sound, pitchScale);
        ci.cancel();
        ((SoundEngine) (Object) this).play(wrapped);
    }
}
