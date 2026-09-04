package com.example.timecontroller.client;

import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;

/**
 * 降调音效包装: 除 pitch 缩放外全部委托原实例
 * <p>
 * 时缓通过降低 pitch 表现"慢放"效果 (rate=0.05 下限避免完全不可闻)。
 */
public class SlowedSoundInstance implements SoundInstance {

    private final SoundInstance delegate;
    private final float pitchScale;

    public SlowedSoundInstance(SoundInstance delegate, float pitchScale) {
        this.delegate = delegate;
        this.pitchScale = pitchScale;
    }

    protected final SoundInstance delegate() {
        return delegate;
    }

    @Override
    public ResourceLocation getLocation() {
        return delegate.getLocation();
    }

    @Override
    public WeighedSoundEvents resolve(SoundManager manager) {
        return delegate.resolve(manager);
    }

    @Override
    public Sound getSound() {
        return delegate.getSound();
    }

    @Override
    public SoundSource getSource() {
        return delegate.getSource();
    }

    @Override
    public boolean isLooping() {
        return delegate.isLooping();
    }

    @Override
    public boolean isRelative() {
        return delegate.isRelative();
    }

    @Override
    public int getDelay() {
        return delegate.getDelay();
    }

    @Override
    public float getVolume() {
        return delegate.getVolume();
    }

    @Override
    public float getPitch() {
        return delegate.getPitch() * pitchScale;
    }

    @Override
    public double getX() {
        return delegate.getX();
    }

    @Override
    public double getY() {
        return delegate.getY();
    }

    @Override
    public double getZ() {
        return delegate.getZ();
    }

    @Override
    public Attenuation getAttenuation() {
        return delegate.getAttenuation();
    }

    @Override
    public boolean canStartSilent() {
        return delegate.canStartSilent();
    }

    @Override
    public boolean canPlaySound() {
        return delegate.canPlaySound();
    }
}
