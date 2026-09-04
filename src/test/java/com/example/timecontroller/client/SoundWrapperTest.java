package com.example.timecontroller.client;

import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.resources.sounds.TickableSoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;

public final class SoundWrapperTest {

    private SoundWrapperTest() {
    }

    public static void main(String[] args) {
        shouldKeepPlainWrappedSoundsNonTickable();
        shouldDelegateTickLifecycleForTickableWrappedSounds();
    }

    private static void shouldKeepPlainWrappedSoundsNonTickable() {
        SoundInstance wrapper = new SlowedSoundInstance(new FakeSoundInstance(2.0F), 0.5F);

        require(!(wrapper instanceof TickableSoundInstance), "普通包装器不应实现 TickableSoundInstance");
        require(close(wrapper.getPitch(), 1.0F), "普通包装器的 pitch 缩放不正确");
    }

    private static void shouldDelegateTickLifecycleForTickableWrappedSounds() {
        TrackingTickableSoundInstance delegate = new TrackingTickableSoundInstance(3.0F);
        SoundInstance wrapper = new SlowedTickableSoundInstance(delegate, 0.25F);

        require(wrapper instanceof TickableSoundInstance, "Tick 包装器必须保持 TickableSoundInstance 类型");
        TickableSoundInstance tickableWrapper = (TickableSoundInstance) wrapper;

        require(close(wrapper.getPitch(), 0.75F), "Tick 包装器的 pitch 缩放不正确");
        require(!tickableWrapper.isStopped(), "委托未停止时包装器不应返回已停止");

        tickableWrapper.tick();
        require(delegate.tickCount == 1, "Tick 包装器没有转发 tick()");

        delegate.stopped = true;
        require(tickableWrapper.isStopped(), "Tick 包装器没有转发 isStopped()");
    }

    private static boolean close(float actual, float expected) {
        return Math.abs(actual - expected) < 0.0001F;
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static class FakeSoundInstance implements SoundInstance {

        private static final ResourceLocation TEST_SOUND_ID = new ResourceLocation("timecontroller", "test_sound");

        private final float pitch;

        private FakeSoundInstance(float pitch) {
            this.pitch = pitch;
        }

        @Override
        public ResourceLocation getLocation() {
            return TEST_SOUND_ID;
        }

        @Override
        public WeighedSoundEvents resolve(SoundManager manager) {
            return null;
        }

        @Override
        public Sound getSound() {
            return SoundManager.EMPTY_SOUND;
        }

        @Override
        public SoundSource getSource() {
            return SoundSource.MASTER;
        }

        @Override
        public boolean isLooping() {
            return false;
        }

        @Override
        public boolean isRelative() {
            return false;
        }

        @Override
        public int getDelay() {
            return 0;
        }

        @Override
        public float getVolume() {
            return 1.0F;
        }

        @Override
        public float getPitch() {
            return pitch;
        }

        @Override
        public double getX() {
            return 1.0D;
        }

        @Override
        public double getY() {
            return 2.0D;
        }

        @Override
        public double getZ() {
            return 3.0D;
        }

        @Override
        public Attenuation getAttenuation() {
            return Attenuation.LINEAR;
        }
    }

    private static final class TrackingTickableSoundInstance extends FakeSoundInstance implements TickableSoundInstance {
        private int tickCount;
        private boolean stopped;

        private TrackingTickableSoundInstance(float pitch) {
            super(pitch);
        }

        @Override
        public boolean isStopped() {
            return stopped;
        }

        @Override
        public void tick() {
            tickCount++;
        }
    }
}
