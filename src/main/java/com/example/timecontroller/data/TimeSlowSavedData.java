package com.example.timecontroller.data;

import com.example.timecontroller.TimeControllerMod;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.ResourceLocation;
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
    private static final ResourceLocation DEFAULT_DIMENSION = new ResourceLocation("minecraft", "overworld");

    /** casterUUID → 时缓配置 (一个施法者最多一条) */
    private final Map<UUID, TimeSlowData> activeSlows = new HashMap<>();

    /** casterUUID → targetUUID → 累计伤害 (时停结束后结算) */
    private final DelayedDamageQueue delayedDamage = new DelayedDamageQueue();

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

    /**
     * 判断施法者在指定维度、指定统一服务端 tick 上是否仍有有效时缓。
     * 与 {@link #isCaster(UUID)} 分开，避免改变伤害系统的 UUID 语义。
     */
    public boolean isActiveCaster(UUID uuid, ResourceLocation dimensionId, long currentTick) {
        return activeSlows.values().stream()
                .anyMatch(data -> data.casterUUID().equals(uuid)
                        && data.isInDimension(dimensionId)
                        && !data.isExpired(currentTick));
    }

    public Optional<TimeSlowData> getSlow(UUID casterUUID) {
        return Optional.ofNullable(activeSlows.get(casterUUID));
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

    public void queueDelayedDamage(UUID attackerUUID, UUID targetUUID, float amount) {
        delayedDamage.add(attackerUUID, targetUUID, amount);
        setDirty();
    }

    public Map<UUID, Float> drainDelayedDamage(UUID attackerUUID) {
        Map<UUID, Float> result = delayedDamage.drain(attackerUUID);
        if (!result.isEmpty()) {
            setDirty();
        }
        return result;
    }

    public Map<UUID, Float> drainDelayedDamageForTarget(UUID targetUUID) {
        Map<UUID, Float> result = delayedDamage.drainForTarget(targetUUID);
        if (!result.isEmpty()) {
            setDirty();
        }
        return result;
    }

    public void restoreDelayedDamage(UUID attackerUUID, UUID targetUUID, float amount) {
        delayedDamage.add(attackerUUID, targetUUID, amount);
        setDirty();
    }

    /**
     * 获取影响某实体的最高百分比时缓配置 (多施法者重叠时取最大值)
     */
    public Optional<TimeSlowData> getEffectiveSlow(Entity entity, ServerLevel level, long currentTick) {
        return activeSlows.values().stream()
                .filter(d -> d.isInDimension(level.dimension().location()))
                .filter(d -> d.affectsEntity(entity, level, currentTick))
                .max(Comparator.comparingInt(TimeSlowData::percentage));
    }

    /**
     * 获取影响某坐标的时缓速率 (用于方块/计划 tick/BE tick)。
     * 与实体判定不同: 施法者与玩家豁免不适用 (位置无身份),TARGETS 模式不适用。
     * 多条重叠取最慢;不受影响返回 1.0。
     */
    public double getRateAt(ServerLevel level, BlockPos pos, long currentTick) {
        if (activeSlows.isEmpty()) return 1.0;
        ResourceLocation dimensionId = level.dimension().location();
        double rate = 1.0;
        for (TimeSlowData d : activeSlows.values()) {
            if (d.isExpired(currentTick)) continue;
            if (!d.isInDimension(dimensionId)) continue;
            ServerPlayer caster = d.mode() == TimeSlowMode.SPHERE_FOLLOW
                    ? level.getServer().getPlayerList().getPlayer(d.casterUUID())
                    : null;
            Vec3 casterPos = caster != null ? caster.position() : null;
            ResourceLocation casterDimensionId = caster != null ? caster.serverLevel().dimension().location() : null;
            double r = rateAtPosition(d, dimensionId, currentTick,
                    pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, casterPos, casterDimensionId);
            rate = Math.min(rate, r);
        }
        return rate;
    }

    static double rateAtPosition(TimeSlowData slow, ResourceLocation levelDimensionId, long currentTick,
                                 double x, double y, double z, Vec3 casterPos, ResourceLocation casterDimensionId) {
        if (slow.isExpired(currentTick) || !slow.isInDimension(levelDimensionId)) {
            return 1.0;
        }
        return switch (slow.mode()) {
            case GLOBAL -> slow.effectiveTickRate();
            case SPHERE_FIXED -> {
                Vec3 center = slow.fixedCenter();
                yield center != null && new Vec3(x, y, z).distanceToSqr(center) <= slow.radius() * slow.radius()
                        ? slow.effectiveTickRate() : 1.0;
            }
            case SPHERE_FOLLOW -> casterPos != null
                    && slow.isInDimension(casterDimensionId)
                    && new Vec3(x, y, z).distanceToSqr(casterPos) <= slow.radius() * slow.radius()
                    ? slow.effectiveTickRate() : 1.0;
            case TARGETS -> 1.0;
        };
    }

    /**
     * GLOBAL 模式时缓的最小速率 (无全局时缓返回 1.0)。
     * 用于世界级系统 (天气) — 这类资源是维度共享的,只有全局时缓能影响。
     */
    public double getGlobalRate(ResourceLocation dimensionId, long currentTick) {
        double rate = 1.0;
        for (TimeSlowData d : activeSlows.values()) {
            if (d.mode() == TimeSlowMode.GLOBAL
                    && d.isInDimension(dimensionId)
                    && !d.isExpired(currentTick)) {
                rate = Math.min(rate, d.effectiveTickRate());
            }
        }
        return rate;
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
            entry.putString("dimension", data.dimensionId().toString());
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

        ListTag delayedList = new ListTag();
        for (Map.Entry<UUID, Map<UUID, Float>> attackerEntry : delayedDamage.snapshot().entrySet()) {
            CompoundTag attackerTag = new CompoundTag();
            attackerTag.putUUID("attacker", attackerEntry.getKey());
            ListTag targets = new ListTag();
            for (Map.Entry<UUID, Float> targetEntry : attackerEntry.getValue().entrySet()) {
                CompoundTag targetTag = new CompoundTag();
                targetTag.putUUID("target", targetEntry.getKey());
                targetTag.putFloat("amount", targetEntry.getValue());
                targets.add(targetTag);
            }
            attackerTag.put("targets", targets);
            delayedList.add(attackerTag);
        }
        tag.put("delayedDamage", delayedList);
        return tag;
    }

    public static TimeSlowSavedData load(CompoundTag tag) {
        TimeSlowSavedData data = new TimeSlowSavedData();
        ListTag list = tag.getList("slows", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            UUID caster = entry.getUUID("caster");
            ResourceLocation dimensionId = entry.contains("dimension", Tag.TAG_STRING)
                    ? new ResourceLocation(entry.getString("dimension"))
                    : DEFAULT_DIMENSION;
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
            data.activeSlows.put(caster, new TimeSlowData(caster, dimensionId, mode, percentage, duration, startTick,
                    fixedCenter, radius, targets));
        }

        ListTag delayedList = tag.getList("delayedDamage", Tag.TAG_COMPOUND);
        for (int i = 0; i < delayedList.size(); i++) {
            CompoundTag attackerTag = delayedList.getCompound(i);
            if (!attackerTag.hasUUID("attacker")) continue;
            UUID attacker = attackerTag.getUUID("attacker");
            ListTag targets = attackerTag.getList("targets", Tag.TAG_COMPOUND);
            for (int j = 0; j < targets.size(); j++) {
                CompoundTag targetTag = targets.getCompound(j);
                if (!targetTag.hasUUID("target")) continue;
                data.delayedDamage.add(attacker, targetTag.getUUID("target"), targetTag.getFloat("amount"));
            }
        }
        return data;
    }

    // ── 获取实例 ──

    public static TimeSlowSavedData get(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        return overworld.getDataStorage().computeIfAbsent(TimeSlowSavedData::load, TimeSlowSavedData::new, DATA_NAME);
    }
}
