package com.example.timecontroller.client;

import com.example.timecontroller.data.TimeSlowData;
import com.example.timecontroller.data.TimeSlowMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 客户端时缓状态管理 (类似 ClientTrailManager 模式)
 * <p>
 * 持有服务端同步的时缓配置列表,供客户端渲染层查询。
 */
public class ClientTimeSlowManager {

    /** casterUUID → TimeSlowData (线程安全,因为网络包回调在主线程) */
    private static final Map<UUID, TimeSlowData> activeSlows = new ConcurrentHashMap<>();

    // ── 包处理 ──

    public static void handleSync(List<TimeSlowData> slows) {
        activeSlows.clear();
        for (TimeSlowData data : slows) {
            activeSlows.put(data.casterUUID(), data);
        }
    }

    public static void handleAdd(TimeSlowData data) {
        if (data != null) {
            activeSlows.put(data.casterUUID(), data);
        }
    }

    public static void handleRemove(UUID casterUUID) {
        if (casterUUID != null) {
            activeSlows.remove(casterUUID);
        }
    }

    // ── 查询 ──

    public static boolean isEmpty() {
        return activeSlows.isEmpty();
    }

    public static Collection<TimeSlowData> getAllSlows() {
        return activeSlows.values();
    }

    public static boolean isLocalPlayerInSlow() {
        LocalPlayer player = Minecraft.getInstance().player;
        ClientLevel level = Minecraft.getInstance().level;
        if (player == null || level == null) return false;
        UUID playerUuid = player.getUUID();
        ResourceLocation dimensionId = level.dimension().location();
        long now = level.getGameTime();
        Vec3 playerPos = player.position();
        for (TimeSlowData slow : activeSlows.values()) {
            Vec3 casterPos = null;
            ResourceLocation casterDimensionId = null;
            if (slow.mode() == TimeSlowMode.SPHERE_FOLLOW) {
                Player caster = level.getPlayerByUUID(slow.casterUUID());
                if (caster != null) {
                    casterPos = caster.position();
                    casterDimensionId = caster.level().dimension().location();
                }
            }
            if (affectsPlayer(slow, playerUuid, dimensionId, now, playerPos, casterPos, casterDimensionId)) {
                return true;
            }
        }
        return false;
    }

    public static Optional<TimeSlowData> getSlow(UUID casterUUID) {
        return Optional.ofNullable(activeSlows.get(casterUUID));
    }

    // ── 客户端时缓判定 (镜像服务端 TimeSlowData#affectsEntity) ──

    /**
     * 获取影响某实体的最小有效 tick 速率 (多条时缓重叠时取最慢)。
     * 1.0=不受影响, 0.0=完全冻结。
     * <p>
     * 与服务端 {@code TimeSlowSavedData#getEffectiveSlow} + {@code effectiveTickRate}
     * 保持一致: 施法者本人与所有玩家豁免。
     */
    public static double getTickRate(Entity entity, ClientLevel level) {
        if (activeSlows.isEmpty()) return 1.0;
        // 镜像服务端: 玩家不受实体 tick 时缓影响
        if (entity instanceof Player) return 1.0;

        ResourceLocation dimensionId = level.dimension().location();
        long now = level.getGameTime();
        double rate = 1.0;
        for (TimeSlowData d : activeSlows.values()) {
            if (d.isExpired(now)) continue;
            if (!d.isInDimension(dimensionId)) continue;
            if (entity.getUUID().equals(d.casterUUID())) continue;
            if (clientAffects(d, entity, level)) {
                rate = Math.min(rate, d.effectiveTickRate());
            }
        }
        return rate;
    }

    private static boolean clientAffects(TimeSlowData d, Entity entity, ClientLevel level) {
        if (!d.isInDimension(level.dimension().location())) {
            return false;
        }
        return switch (d.mode()) {
            case GLOBAL -> true;
            case SPHERE_FOLLOW -> {
                Player caster = level.getPlayerByUUID(d.casterUUID());
                yield caster != null
                        && d.isInDimension(caster.level().dimension().location())
                        && entity.distanceToSqr(caster) <= d.radius() * d.radius();
            }
            case SPHERE_FIXED -> {
                Vec3 center = d.fixedCenter();
                if (center == null) yield false;
                Vec3 pos = entity.position();
                double dx = pos.x - center.x;
                double dy = pos.y - center.y;
                double dz = pos.z - center.z;
                yield dx * dx + dy * dy + dz * dz <= d.radius() * d.radius();
            }
            case TARGETS -> d.targetUUIDs() != null && d.targetUUIDs().contains(entity.getUUID());
        };
    }

    static boolean affectsPlayer(TimeSlowData slow, UUID playerUuid, ResourceLocation levelDimensionId,
                                 long currentTick, Vec3 playerPos, Vec3 casterPos, ResourceLocation casterDimensionId) {
        if (slow.isExpired(currentTick) || !slow.isInDimension(levelDimensionId)) {
            return false;
        }
        if (playerUuid.equals(slow.casterUUID())) {
            return false;
        }
        return switch (slow.mode()) {
            case GLOBAL -> true;
            case SPHERE_FOLLOW -> casterPos != null
                    && slow.isInDimension(casterDimensionId)
                    && playerPos.distanceToSqr(casterPos) <= slow.radius() * slow.radius();
            case SPHERE_FIXED -> {
                Vec3 center = slow.fixedCenter();
                yield center != null && playerPos.distanceToSqr(center) <= slow.radius() * slow.radius();
            }
            case TARGETS -> slow.targetUUIDs() != null && slow.targetUUIDs().contains(playerUuid);
        };
    }

    /**
     * 获取影响某世界坐标的时缓速率 (用于粒子/音效等位置驱动效果)。
     * 与服务端 {@code TimeSlowSavedData#getRateAt} 镜像: 取所有生效时缓的最慢值。
     */
    public static double getRateAt(double x, double y, double z) {
        if (activeSlows.isEmpty()) return 1.0;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return 1.0;
        ResourceLocation dimensionId = level.dimension().location();
        long now = level.getGameTime();
        double rate = 1.0;
        for (TimeSlowData d : activeSlows.values()) {
            if (d.isExpired(now)) continue;
            if (!d.isInDimension(dimensionId)) continue;
            double r = switch (d.mode()) {
                case GLOBAL -> d.effectiveTickRate();
                case SPHERE_FOLLOW -> {
                    Player caster = level.getPlayerByUUID(d.casterUUID());
                    yield caster != null
                            && d.isInDimension(caster.level().dimension().location())
                            && caster.distanceToSqr(x, y, z) <= d.radius() * d.radius()
                            ? d.effectiveTickRate() : 1.0;
                }
                case SPHERE_FIXED -> {
                    Vec3 c = d.fixedCenter();
                    yield c != null && new Vec3(x, y, z).distanceToSqr(c)
                            <= d.radius() * d.radius() ? d.effectiveTickRate() : 1.0;
                }
                case TARGETS -> 1.0;
            };
            rate = Math.min(rate, r);
        }
        return rate;
    }

    public static void clear() {
        activeSlows.clear();
    }

    /**
     * 视角玩家所在位置的时缓速率 (用于 Create 渲染动画时钟等本地视角效果)。
     * 位置级判定,无实体豁免——施法者站在自己的时缓球内时动画同样减速。
     */
    public static double getLocalPlayerRate() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return 1.0;
        return getRateAt(player.getX(), player.getY(), player.getZ());
    }
}
