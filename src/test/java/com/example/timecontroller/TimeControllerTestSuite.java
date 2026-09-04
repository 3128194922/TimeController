package com.example.timecontroller;

import com.example.timecontroller.client.SoundWrapperTest;
import com.example.timecontroller.client.ClientTimeSlowManagerLogicTest;
import com.example.timecontroller.data.DelayedDamageQueueTest;
import com.example.timecontroller.data.TimeSlowDataDimensionTest;
import com.example.timecontroller.network.EntityPacketFilterTest;
import com.example.timecontroller.util.EntitySlowSemanticsTest;

/** 统一执行不依赖真实游戏实例的回归测试。 */
public final class TimeControllerTestSuite {

    private TimeControllerTestSuite() {
    }

    public static void main(String[] args) {
        run("DelayedDamageQueueTest", () -> DelayedDamageQueueTest.main(new String[0]));
        run("TimeSlowDataDimensionTest", () -> TimeSlowDataDimensionTest.main(new String[0]));
        run("EntityPacketFilterTest", () -> EntityPacketFilterTest.main(new String[0]));
        run("SoundWrapperTest", () -> SoundWrapperTest.main(new String[0]));
        run("ClientTimeSlowManagerLogicTest", () -> ClientTimeSlowManagerLogicTest.main(new String[0]));
        run("EntitySlowSemanticsTest", () -> EntitySlowSemanticsTest.main(new String[0]));
    }

    private static void run(String name, TestMain test) {
        try {
            test.run();
            System.out.println("[PASS] " + name);
        } catch (Throwable throwable) {
            System.err.println("[FAIL] " + name);
            throw new AssertionError(name + " failed", throwable);
        }
    }

    @FunctionalInterface
    private interface TestMain {
        void run();
    }
}
