package com.example.timecontroller.data;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * 单条时缓配置 (不可变 record)
 * <p>
 * 由 /timecontroller 指令创建,持久化到 {@link TimeSlowSavedData},通过网络包同步到客户端。
 */
public record TimeSlowData(
        UUID casterUUID,        // 施法者 UUID (豁免)
        ResourceLocation dimensionId, // 时缓所属维度 ID
        TimeSlowMode mode,      // 作用范围模式
        int percentage,         // 0-100, 100=完全时停
        long durationTicks,     // -1=无限
        long startTick,         // 起始 tick
        Vec3 fixedCenter,       // SPHERE_FIXED 的中心坐标 (其他模式为 null)
        double radius,          // 球形半径
        Set<UUID> targetUUIDs   // TARGETS 模式的目标列表 (其他模式为空)
) {

    /** 有效 tick 速率: 1.0=正常, 0.0=完全冻结, 0.5=每2tick才tick1次 */
    public double effectiveTickRate() {
        return Math.max(0.0, 1.0 - percentage / 100.0);
    }

    public boolean isExpired(long currentTick) {
        return durationTicks != -1 && (currentTick - startTick) >= durationTicks;
    }

    public boolean isInDimension(ResourceLocation dimensionId) {
        return this.dimensionId.equals(dimensionId);
    }

    /**
     * 判断某实体是否受此时缓影响
     *
     * @param entity      待检测实体
     * @param level       服务端 level (用于查找施法者位置)
     * @param currentTick 当前 tick
     */
    public boolean affectsEntity(Entity entity, ServerLevel level, long currentTick) {
        if (isExpired(currentTick)) return false;
        if (!isInDimension(level.dimension().location())) return false;
        // 施法者本人豁免
        if (entity.getUUID().equals(casterUUID)) return false;
        // 所有玩家不受实体 tick 影响 (玩家间隔离走包搁置逻辑)
        if (entity instanceof ServerPlayer) return false;

        return switch (mode) {
            case GLOBAL -> true;
            case SPHERE_FOLLOW -> {
                ServerPlayer caster = level.getServer().getPlayerList().getPlayer(casterUUID);
                if (caster == null || !isInDimension(caster.serverLevel().dimension().location())) yield false;
                yield entity.distanceToSqr(caster) <= radius * radius;
            }
            case SPHERE_FIXED -> {
                if (fixedCenter == null) yield false;
                Vec3 pos = entity.position();
                double dx = pos.x - fixedCenter.x;
                double dy = pos.y - fixedCenter.y;
                double dz = pos.z - fixedCenter.z;
                yield dx * dx + dy * dy + dz * dz <= radius * radius;
            }
            case TARGETS -> targetUUIDs != null && targetUUIDs.contains(entity.getUUID());
        };
    }

    // ── 网络序列化 ──

    public void encode(FriendlyByteBuf buf) {
        buf.writeUUID(casterUUID);
        buf.writeResourceLocation(dimensionId);
        buf.writeEnum(mode);
        buf.writeInt(percentage);
        buf.writeLong(durationTicks);
        buf.writeLong(startTick);
        buf.writeBoolean(fixedCenter != null);
        if (fixedCenter != null) {
            buf.writeDouble(fixedCenter.x);
            buf.writeDouble(fixedCenter.y);
            buf.writeDouble(fixedCenter.z);
        }
        buf.writeDouble(radius);
        buf.writeInt(targetUUIDs != null ? targetUUIDs.size() : 0);
        if (targetUUIDs != null) {
            for (UUID id : targetUUIDs) {
                buf.writeUUID(id);
            }
        }
    }

    public static TimeSlowData decode(FriendlyByteBuf buf) {
        UUID casterUUID = buf.readUUID();
        ResourceLocation dimensionId = buf.readResourceLocation();
        TimeSlowMode mode = buf.readEnum(TimeSlowMode.class);
        int percentage = buf.readInt();
        long durationTicks = buf.readLong();
        long startTick = buf.readLong();
        Vec3 fixedCenter = null;
        if (buf.readBoolean()) {
            fixedCenter = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        }
        double radius = buf.readDouble();
        int targetCount = buf.readInt();
        Set<UUID> targets = targetCount > 0 ? new HashSet<>() : null;
        for (int i = 0; i < targetCount; i++) {
            targets.add(buf.readUUID());
        }
        return new TimeSlowData(casterUUID, dimensionId, mode, percentage, durationTicks, startTick,
                fixedCenter, radius, targets);
    }
}
