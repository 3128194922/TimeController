package com.example.timecontroller.data;

import com.example.timecontroller.TimeControllerMod;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/**
 * 时缓状态持久化 (服务端权威)
 * <p>
 * 管理 casterUUID → {@link TimeSlowData} 的映射,支持多施法者重叠。
 * 持久化到 overworld 的 data 目录,重启后恢复。
 */
public class TimeSlowSavedData extends SavedData {

    private static final String DATA_NAME = TimeControllerMod.MODID + "_timeslow";

    /** casterUUID → 时缓配置 (一个施法者最多一条) */
    private final Map<UUID, TimeSlowData> activeSlows = new HashMap<>();

    /** 实体 tick 累加器: entityUUID → 累加值 (用于平滑跳 tick) */
    private final Map<UUID, Double> tickAccumulators = new HashMap<>();

    // ── 获取/管理 ──

    public Collection<TimeSlowData> getAllSlows() {
        return activeSlows.values();
    }

    public Set<UUID> getAllCasterUUIDs() {
        return activeSlows.keySet();
    }

    public boolean isCaster(UUID uuid) {
        return activeSlows.containsKey(uuid);
    }

    public void addSlow(TimeSlowData data) {
        activeSlows.put(data.casterUUID(), data);
        setDirty();
    }

    public void removeSlow(UUID casterUUID) {
        if (activeSlows.remove(casterUUID) != null) {
            setDirty();
        }
    }

    /**
     * 获取影响某实体的最高百分比时缓配置 (多施法者重叠时取最大值)
     */
    public Optional<TimeSlowData> getEffectiveSlow(Entity entity, ServerLevel level, long currentTick) {
        return activeSlows.values().stream()
                .filter(d -> d.affectsEntity(entity, level, currentTick))
                .max(Comparator.comparingInt(TimeSlowData::percentage));
    }

    /**
     * 判断某实体本 tick 是否应该被 tick (基于百分比累加器)
     * <p>
     * 累加器机制: 每 tick 累加 effectiveRate, >=1.0 时允许 tick 并减 1.0
     * 保证减速分布均匀 (如 50% → 严格每2tick tick1次)
     */
    public boolean shouldTickEntity(Entity entity, ServerLevel level, long currentTick) {
        Optional<TimeSlowData> slowOpt = getEffectiveSlow(entity, level, currentTick);
        if (slowOpt.isEmpty()) {
            // 不受时缓影响,清除累加器,正常 tick
            tickAccumulators.remove(entity.getUUID());
            return true;
        }

        double rate = slowOpt.get().effectiveTickRate();
        if (rate <= 0.0) {
            // 100% 时停,永不 tick
            return false;
        }

        double acc = tickAccumulators.getOrDefault(entity.getUUID(), 0.0) + rate;
        if (acc >= 1.0) {
            tickAccumulators.put(entity.getUUID(), acc - 1.0);
            return true;
        }
        tickAccumulators.put(entity.getUUID(), acc);
        return false;
    }

    /**
     * 清理过期时缓配置 (每 tick 调用)
     *
     * @return 被移除的施法者 UUID 集合 (用于触发同步)
     */
    public Set<UUID> cleanupExpired(long currentTick) {
        Set<UUID> removed = new HashSet<>();
        activeSlows.entrySet().removeIf(entry -> {
            if (entry.getValue().isExpired(currentTick)) {
                removed.add(entry.getKey());
                return true;
            }
            return false;
        });
        if (!removed.isEmpty()) {
            setDirty();
        }
        return removed;
    }

    // ── SavedData 持久化 ──

    @Override
    public CompoundTag save(CompoundTag tag) {
        ListTag list = new ListTag();
        for (TimeSlowData data : activeSlows.values()) {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("caster", data.casterUUID());
            entry.putString("mode", data.mode().name());
            entry.putInt("percentage", data.percentage());
            entry.putLong("duration", data.durationTicks());
            entry.putLong("startTick", data.startTick());
            if (data.fixedCenter() != null) {
                entry.putDouble("cx", data.fixedCenter().x);
                entry.putDouble("cy", data.fixedCenter().y);
                entry.putDouble("cz", data.fixedCenter().z);
            }
            entry.putDouble("radius", data.radius());
            if (data.targetUUIDs() != null && !data.targetUUIDs().isEmpty()) {
                ListTag uuidList = new ListTag();
                for (UUID id : data.targetUUIDs()) {
                    uuidList.add(net.minecraft.nbt.StringTag.valueOf(id.toString()));
                }
                entry.put("targets", uuidList);
            }
            list.add(entry);
        }
        tag.put("slows", list);
        return tag;
    }

    public static TimeSlowSavedData load(CompoundTag tag) {
        TimeSlowSavedData data = new TimeSlowSavedData();
        ListTag list = tag.getList("slows", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            UUID caster = entry.getUUID("caster");
            TimeSlowMode mode = TimeSlowMode.valueOf(entry.getString("mode"));
            int percentage = entry.getInt("percentage");
            long duration = entry.getLong("duration");
            long startTick = entry.getLong("startTick");
            Vec3 fixedCenter = null;
            if (entry.contains("cx")) {
                fixedCenter = new Vec3(entry.getDouble("cx"), entry.getDouble("cy"), entry.getDouble("cz"));
            }
            double radius = entry.getDouble("radius");
            Set<UUID> targets = null;
            if (entry.contains("targets")) {
                targets = new HashSet<>();
                ListTag uuidList = entry.getList("targets", Tag.TAG_STRING);
                for (int j = 0; j < uuidList.size(); j++) {
                    targets.add(UUID.fromString(uuidList.getString(j)));
                }
            }
            data.activeSlows.put(caster, new TimeSlowData(caster, mode, percentage, duration, startTick,
                    fixedCenter, radius, targets));
        }
        return data;
    }

    // ── 获取实例 ──

    public static TimeSlowSavedData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(TimeSlowSavedData::load, TimeSlowSavedData::new, DATA_NAME);
    }
}
