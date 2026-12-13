package com.timecontroller.kubejs;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public record TimeControllerKubeJSOptions(
        String mode,
        int percentage,
        long durationTicks,
        double radius,
        Vec3 center,
        Set<UUID> targetUUIDs,
        double range
) {
    private static final Set<String> COMMON_FIELDS = Set.of("mode", "percentage", "duration");
    private static final Set<String> SPHERE_FOLLOW_FIELDS = union(COMMON_FIELDS, "radius");
    private static final Set<String> SPHERE_FIXED_FIELDS = union(COMMON_FIELDS, "radius", "center");
    private static final Set<String> TARGET_FIELDS = union(COMMON_FIELDS, "targets");
    private static final Set<String> RAYCAST_FIELDS = union(COMMON_FIELDS, "range");

    public TimeControllerKubeJSOptions {
        targetUUIDs = targetUUIDs == null ? Set.of() : Set.copyOf(targetUUIDs);
    }

    public static TimeControllerKubeJSOptions parse(Map<?, ?> values) {
        if (values == null) {
            throw new IllegalArgumentException("TimeController options must be an object");
        }
        String mode = requiredString(values, "mode");
        Set<String> allowed = switch (mode) {
            case "global" -> COMMON_FIELDS;
            case "sphere_follow" -> SPHERE_FOLLOW_FIELDS;
            case "sphere_fixed" -> SPHERE_FIXED_FIELDS;
            case "targets" -> TARGET_FIELDS;
            case "raycast" -> RAYCAST_FIELDS;
            default -> throw new IllegalArgumentException("Unknown TimeController mode: " + mode);
        };
        for (Object key : values.keySet()) {
            if (key == null || !allowed.contains(key.toString())) {
                throw new IllegalArgumentException("未知 TimeController option: " + key);
            }
        }

        int percentage = integer(values, "percentage");
        if (percentage < 0 || percentage > 100) {
            throw new IllegalArgumentException("TimeController percentage must be between 0 and 100");
        }
        long duration = integerLong(values, "duration");
        if (duration < -1L) {
            throw new IllegalArgumentException("TimeController duration must be -1 or non-negative");
        }

        double radius = mode.equals("sphere_follow") || mode.equals("sphere_fixed")
                ? number(values, "radius", 32.0)
                : 32.0;
        if ((mode.equals("sphere_follow") || mode.equals("sphere_fixed")) && radius <= 0.0) {
            throw new IllegalArgumentException("TimeController radius must be greater than 0");
        }
        Vec3 center = mode.equals("sphere_fixed") ? center(values) : null;
        Set<UUID> targets = mode.equals("targets") ? targets(values) : Set.of();
        double range = mode.equals("raycast") ? number(values, "range", 64.0) : 64.0;
        if (mode.equals("raycast") && (range < 1.0 || range > 256.0)) {
            throw new IllegalArgumentException("TimeController range must be between 1 and 256");
        }
        return new TimeControllerKubeJSOptions(
                mode, percentage, duration, radius, center, targets, range);
    }

    private static String requiredString(Map<?, ?> values, String field) {
        if (!values.containsKey(field) || values.get(field) == null) {
            throw new IllegalArgumentException("TimeController option is missing " + field);
        }
        return values.get(field).toString();
    }

    private static int integer(Map<?, ?> values, String field) {
        double value = number(values, field, Double.NaN);
        if (!values.containsKey(field)
                || value != Math.rint(value)
                || value < Integer.MIN_VALUE
                || value > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("TimeController " + field + " must be an integer");
        }
        return (int) value;
    }

    private static long integerLong(Map<?, ?> values, String field) {
        double value = number(values, field, Double.NaN);
        if (!values.containsKey(field)
                || value != Math.rint(value)
                || value < Long.MIN_VALUE
                || value > Long.MAX_VALUE) {
            throw new IllegalArgumentException("TimeController " + field + " must be an integer");
        }
        return (long) value;
    }

    private static double number(Map<?, ?> values, String field, double fallback) {
        return values.containsKey(field) ? number(values.get(field), field) : fallback;
    }

    private static double number(Object value, String field) {
        if (!(value instanceof Number number)) {
            throw new IllegalArgumentException("TimeController " + field + " must be a finite number");
        }
        double result = number.doubleValue();
        if (!Double.isFinite(result)) {
            throw new IllegalArgumentException("TimeController " + field + " must be finite");
        }
        return result;
    }

    private static Vec3 center(Map<?, ?> values) {
        if (!values.containsKey("center")) {
            throw new IllegalArgumentException("TimeController sphere_fixed requires center");
        }
        Object value = values.get("center");
        if (!(value instanceof Map<?, ?> map)) {
            throw new IllegalArgumentException("TimeController center must be an object");
        }
        for (Object key : map.keySet()) {
            if (key == null || !Set.of("x", "y", "z").contains(key.toString())) {
                throw new IllegalArgumentException("未知 TimeController center option: " + key);
            }
        }
        return new Vec3(
                numberRequired(map, "x"),
                numberRequired(map, "y"),
                numberRequired(map, "z")
        );
    }

    private static double numberRequired(Map<?, ?> values, String field) {
        if (!values.containsKey(field)) {
            throw new IllegalArgumentException("TimeController center is missing " + field);
        }
        return number(values.get(field), "center." + field);
    }

    private static Set<UUID> targets(Map<?, ?> values) {
        if (!values.containsKey("targets")) {
            throw new IllegalArgumentException("TimeController targets is required");
        }
        Object value = values.get("targets");
        if (!(value instanceof Iterable<?> iterable)) {
            throw new IllegalArgumentException("TimeController targets must be an entity collection");
        }
        Set<UUID> result = new HashSet<>();
        for (Object target : iterable) {
            if (target instanceof UUID uuid) {
                result.add(uuid);
            } else if (target instanceof Entity entity) {
                result.add(entity.getUUID());
            } else {
                throw new IllegalArgumentException("TimeController targets must contain entities");
            }
        }
        if (result.isEmpty()) {
            throw new IllegalArgumentException("TimeController targets cannot be empty");
        }
        return Collections.unmodifiableSet(result);
    }

    private static Set<String> union(Set<String> base, String... values) {
        HashSet<String> result = new HashSet<>(base);
        Collections.addAll(result, values);
        return Collections.unmodifiableSet(result);
    }
}
