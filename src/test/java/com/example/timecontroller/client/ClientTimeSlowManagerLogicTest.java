package com.example.timecontroller.client;

import com.example.timecontroller.data.TimeSlowData;
import com.example.timecontroller.data.TimeSlowMode;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

public final class ClientTimeSlowManagerLogicTest {

    private static final ResourceLocation OVERWORLD = new ResourceLocation("minecraft", "overworld");
    private static final ResourceLocation NETHER = new ResourceLocation("minecraft", "the_nether");

    private ClientTimeSlowManagerLogicTest() {
    }

    public static void main(String[] args) {
        shouldTreatGlobalSlowAsAffectingLocalPlayerWithoutMatchingMapKey();
        shouldRejectLocalPlayerOutsideSlowDimension();
    }

    private static void shouldTreatGlobalSlowAsAffectingLocalPlayerWithoutMatchingMapKey() {
        UUID caster = UUID.randomUUID();
        UUID localPlayer = UUID.randomUUID();
        TimeSlowData slow = new TimeSlowData(
                caster, OVERWORLD,
                TimeSlowMode.GLOBAL, 50, -1L, 0L, null, 16.0, null);

        require(ClientTimeSlowManager.affectsPlayer(
                        slow, localPlayer, OVERWORLD, 0L, new Vec3(0.0, 64.0, 0.0), null, null),
                "GLOBAL 时缓应命中同维度的本地玩家");
    }

    private static void shouldRejectLocalPlayerOutsideSlowDimension() {
        UUID caster = UUID.randomUUID();
        UUID localPlayer = UUID.randomUUID();
        TimeSlowData slow = new TimeSlowData(
                caster, OVERWORLD,
                TimeSlowMode.GLOBAL, 50, -1L, 0L, null, 16.0, null);

        require(!ClientTimeSlowManager.affectsPlayer(
                        slow, localPlayer, NETHER, 0L, new Vec3(0.0, 64.0, 0.0), null, null),
                "跨维度时本地玩家不应被命中");
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
