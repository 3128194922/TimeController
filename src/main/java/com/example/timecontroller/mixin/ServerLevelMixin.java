package com.example.timecontroller.mixin;

import com.example.timecontroller.data.TimeSlowSavedData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;

import java.util.function.Consumer;

/**
 * 服务端实体 tick 跳过 Mixin
 * <p>
 * 拦截 {@link Level#guardEntityTick},根据时缓百分比决定是否跳过实体 tick。
 * 使用累加器机制实现平滑减速 (如 50% → 严格每 2 tick tick 1 次)。
 */
@Mixin(ServerLevel.class)
public abstract class ServerLevelMixin extends Level {

    // 构造器 stub (Mixin 要求继承父类构造器)
    protected ServerLevelMixin(
            net.minecraft.world.level.storage.WritableLevelData p_270739_,
            net.minecraft.resources.ResourceKey<Level> p_270683_,
            net.minecraft.core.RegistryAccess p_270200_,
            net.minecraft.core.Holder<net.minecraft.world.level.dimension.DimensionType> p_270240_,
            java.util.function.Supplier<net.minecraft.util.profiling.ProfilerFiller> p_270692_,
            boolean p_270904_, boolean p_270470_, long p_270248_, int p_270466_) {
        super(p_270739_, p_270683_, p_270200_, p_270240_, p_270692_, p_270904_, p_270470_, p_270248_, p_270466_);
    }

    /**
     * 覆写 guardEntityTick: 在调用真正的 tick 之前检查时缓状态
     */
    @Override
    public <T extends Entity> void guardEntityTick(Consumer<T> p_46654_, T p_46655_) {
        ServerLevel self = (ServerLevel) (Object) this;
        MinecraftServer server = self.getServer();
        if (server != null) {
            TimeSlowSavedData data = TimeSlowSavedData.get(server);
            if (!data.shouldTickEntity(p_46655_, self, self.getGameTime())) {
                // 时缓生效,跳过本次 tick
                return;
            }
        }
        super.guardEntityTick(p_46654_, p_46655_);
    }
}
