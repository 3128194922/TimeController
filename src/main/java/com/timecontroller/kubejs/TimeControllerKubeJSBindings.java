package com.timecontroller.kubejs;

import com.timecontroller.TimeControllerService;
import com.timecontroller.data.TimeSlowData;
import com.timecontroller.data.TimeSlowMode;
import dev.latvian.mods.kubejs.core.ServerLevelKJS;
import dev.latvian.mods.kubejs.core.ServerPlayerKJS;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class TimeControllerKubeJSBindings {
    public TimeSlowData add(Object level, Object caster, Map<?, ?> values) {
        ServerLevel serverLevel = serverLevel(level);
        ServerPlayer serverPlayer = serverPlayer(caster);
        validatePlayerContext(serverLevel, serverPlayer);

        HashMap<Object, Object> normalized = new HashMap<>();
        if (values != null) {
            normalized.putAll(values);
        }
        if (values != null && values.containsKey("targets")) {
            normalized.put("targets", normalizeTargets(values.get("targets"), serverLevel));
        }

        TimeControllerKubeJSOptions options = TimeControllerKubeJSOptions.parse(normalized);
        TimeSlowMode mode = switch (options.mode()) {
            case "global" -> TimeSlowMode.GLOBAL;
            case "sphere_follow" -> TimeSlowMode.SPHERE_FOLLOW;
            case "sphere_fixed" -> TimeSlowMode.SPHERE_FIXED;
            case "targets", "raycast" -> TimeSlowMode.TARGETS;
            default -> throw new IllegalStateException("Unexpected TimeController mode: " + options.mode());
        };

        Set<UUID> targets = options.targetUUIDs();
        if (options.mode().equals("raycast")) {
            Entity target = TimeControllerService
                    .raycastTarget(serverLevel, serverPlayer, options.range())
                    .orElseThrow(() -> new IllegalArgumentException(
                            "TimeController raycast found no entity"));
            targets = Set.of(target.getUUID());
        }
        return TimeControllerService.add(
                serverLevel,
                serverPlayer,
                mode,
                options.percentage(),
                options.durationTicks(),
                options.radius(),
                options.center(),
                targets
        );
    }

    public boolean remove(Object level, Object caster) {
        ServerLevel serverLevel = serverLevel(level);
        ServerPlayer serverPlayer = serverPlayer(caster);
        validatePlayerContext(serverLevel, serverPlayer);
        return TimeControllerService.remove(serverLevel, serverPlayer);
    }

    public boolean has(Object level, Object caster) {
        ServerLevel serverLevel = serverLevel(level);
        ServerPlayer serverPlayer = serverPlayer(caster);
        validatePlayerContext(serverLevel, serverPlayer);
        return TimeControllerService.has(serverLevel, serverPlayer);
    }

    public List<TimeSlowData> list(Object level) {
        return TimeControllerService.list(serverLevel(level));
    }

    private static ServerLevel serverLevel(Object value) {
        if (value instanceof ServerLevel serverLevel) {
            return serverLevel;
        }
        if (value instanceof ServerLevelKJS serverLevelKJS) {
            return serverLevelKJS.kjs$self();
        }
        throw new IllegalArgumentException("TimeController requires a server Level");
    }

    private static ServerPlayer serverPlayer(Object value) {
        if (value instanceof ServerPlayer serverPlayer) {
            return serverPlayer;
        }
        if (value instanceof ServerPlayerKJS serverPlayerKJS) {
            return serverPlayerKJS.kjs$self();
        }
        throw new IllegalArgumentException("TimeController requires a server Player");
    }

    private static void validatePlayerContext(ServerLevel level, ServerPlayer player) {
        if (player.getServer() != level.getServer()) {
            throw new IllegalArgumentException("TimeController caster belongs to another server");
        }
        if (!player.serverLevel().dimension().location().equals(level.dimension().location())) {
            throw new IllegalArgumentException(
                    "TimeController level and caster must use the same dimension");
        }
        ServerPlayer online = level.getServer().getPlayerList().getPlayer(player.getUUID());
        if (online == null) {
            throw new IllegalArgumentException("TimeController caster must be an online player");
        }
    }

    private static Set<UUID> normalizeTargets(Object value, ServerLevel level) {
        if (!(value instanceof Iterable<?> iterable)) {
            throw new IllegalArgumentException("TimeController targets must be an entity collection");
        }
        HashSet<UUID> result = new HashSet<>();
        for (Object candidate : iterable) {
            if (!(candidate instanceof Entity entity)) {
                throw new IllegalArgumentException("TimeController targets must contain entities");
            }
            if (entity.getServer() != level.getServer()) {
                throw new IllegalArgumentException("TimeController target belongs to another server");
            }
            result.add(entity.getUUID());
        }
        if (result.isEmpty()) {
            throw new IllegalArgumentException("TimeController targets cannot be empty");
        }
        return Set.copyOf(result);
    }
}
