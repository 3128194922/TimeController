package com.example.timecontroller.client;

import com.example.timecontroller.data.TimeSlowData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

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

    public static void clear() {
        activeSlows.clear();
    }
}
