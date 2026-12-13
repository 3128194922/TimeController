package com.timecontroller;

import com.timecontroller.data.TimeSlowData;
import com.timecontroller.data.TimeSlowMode;
import com.timecontroller.data.TimeSlowSavedData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public final class TimeControllerService {
    public static final double DEFAULT_RADIUS = 32.0;
    public static final double DEFAULT_RAYCAST_RANGE = 64.0;

    private TimeControllerService() {
    }

    public static TimeSlowData add(ServerLevel level, ServerPlayer caster, TimeSlowMode mode,
                                   int percentage, long durationTicks, double radius,
                                   Vec3 fixedCenter, Set<UUID> targetUUIDs) {
        MinecraftServer server = level.getServer();
        TimeSlowData data = new TimeSlowData(
                caster.getUUID(),
                level.dimension().location(),
                mode,
                percentage,
                durationTicks,
                TimeControllerMod.getUnifiedGameTime(server),
                fixedCenter,
                radius,
                targetUUIDs == null ? null : Set.copyOf(targetUUIDs)
        );
        TimeSlowSavedData.get(server).addSlow(data);
        TimeControllerMod.onTimeSlowAdded(server, data);
        return data;
    }

    public static boolean remove(ServerLevel level, ServerPlayer caster) {
        MinecraftServer server = level.getServer();
        TimeSlowSavedData data = TimeSlowSavedData.get(server);
        TimeSlowData slow = data.getSlow(caster.getUUID()).orElse(null);
        long currentTick = TimeControllerMod.getUnifiedGameTime(server);
        if (slow == null
                || !slow.isInDimension(level.dimension().location())
                || slow.isExpired(currentTick)) {
            return false;
        }
        data.removeSlow(caster.getUUID());
        TimeControllerMod.onTimeSlowRemoved(server, caster.getUUID(), slow.dimensionId());
        return true;
    }

    public static boolean has(ServerLevel level, ServerPlayer caster) {
        MinecraftServer server = level.getServer();
        long currentTick = TimeControllerMod.getUnifiedGameTime(server);
        return TimeSlowSavedData.get(server)
                .isActiveCaster(caster.getUUID(), level.dimension().location(), currentTick);
    }

    public static List<TimeSlowData> list(ServerLevel level) {
        return new ArrayList<>(TimeSlowSavedData.get(level.getServer()).getAllSlows());
    }

    public static Optional<Entity> raycastTarget(ServerLevel level, Entity executor, double range) {
        Vec3 eyePos = executor.getEyePosition(1.0F);
        Vec3 endPos = eyePos.add(executor.getLookAngle().scale(range));
        AABB searchBox = new AABB(eyePos, endPos).inflate(1.0);
        List<Entity> candidates = level.getEntities(
                executor, searchBox, entity -> entity.isPickable() && entity.isAlive());
        EntityHitResult hit = null;
        double closestDistance = Double.MAX_VALUE;
        for (Entity entity : candidates) {
            double distance;
            Vec3 hitVec = entity.getBoundingBox().clip(eyePos, endPos).orElse(null);
            if (hitVec == null
                    || !((distance = eyePos.distanceToSqr(hitVec)) < closestDistance)
                    || !(distance <= range * range)) {
                continue;
            }
            closestDistance = distance;
            hit = new EntityHitResult(entity, hitVec);
        }
        return hit == null ? Optional.empty() : Optional.of(hit.getEntity());
    }
}
