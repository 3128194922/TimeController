package com.example.timecontroller.client;

import com.example.timecontroller.data.TimeSlowData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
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
        if (player == null) return false;
        return activeSlows.containsKey(player.getUUID());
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

        long now = level.getGameTime();
        double rate = 1.0;
        for (TimeSlowData d : activeSlows.values()) {
            if (d.isExpired(now)) continue;
            if (entity.getUUID().equals(d.casterUUID())) continue;
            if (clientAffects(d, entity, level)) {
                rate = Math.min(rate, d.effectiveTickRate());
            }
        }
        return rate;
    }

    private static boolean clientAffects(TimeSlowData d, Entity entity, ClientLevel level) {
        return switch (d.mode()) {
            case GLOBAL -> true;
            case SPHERE_FOLLOW -> {
                Player caster = level.getPlayerByUUID(d.casterUUID());
                yield caster != null && entity.distanceToSqr(caster) <= d.radius() * d.radius();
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

    public static void clear() {
        activeSlows.clear();
    }
}
