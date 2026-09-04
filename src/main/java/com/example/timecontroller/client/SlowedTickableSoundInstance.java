package com.example.timecontroller.client;

import net.minecraft.client.resources.sounds.TickableSoundInstance;

/**
 * 仅为原本可 tick 的音效保留 Tick 生命周期委托。
 */
public class SlowedTickableSoundInstance extends SlowedSoundInstance implements TickableSoundInstance {
    public SlowedTickableSoundInstance(TickableSoundInstance delegate, float pitchScale) {
        super(delegate, pitchScale);
    }

    @Override
    public boolean isStopped() {
        return tickableDelegate().isStopped();
    }

    @Override
    public void tick() {
        tickableDelegate().tick();
    }

    private TickableSoundInstance tickableDelegate() {
        return (TickableSoundInstance) delegate();
    }
}
