# TimeController 稳定性修复 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 在保留现有反伤与延迟伤害行为的前提下，为 TimeController 增加维度隔离、完整玩家状态包过滤、正确音效生命周期、明确实体语义、可执行测试入口和一致的 README。

**Architecture:** 以 `ResourceLocation dimensionId` 扩展 `TimeSlowData`，让 SavedData、网络包、服务端判定和客户端镜像使用同一维度条件。玩家包过滤继续集中在 `ServerGamePacketListenerImplMixin`，声音改为普通包装器和 Tick 包装器两条明确路径；普通实体的中间速率保持现有“完整执行 Tick、缩放最终位移”语义。

**Tech Stack:** Minecraft 1.20.1、Forge 47.4.6、Java 17 目标字节码、SpongePowered Mixin 0.8.5、Gradle 8.8；测试使用 Java `main` 入口和 Gradle `JavaExec`，不增加第三方依赖。

**Spec:** `docs/superpowers/specs/2026-09-04-timecontroller-stability-fixes-design.md`

## Global Constraints

- 目标 Minecraft 版本为 `1.20.1`，Forge 版本为 `47.4.6`。
- 不引入新的第三方运行时依赖。
- 不重写所有实体的完整 Tick 调度系统。
- 普通实体中间速率继续采用“完整执行原版 Tick，最终位移按 rate 缩放”。
- 时缓状态按维度隔离，旧 NBT 缺少维度字段时回退到 `minecraft:overworld`。
- 必须保留当前工作区上一轮反伤与延迟伤害修改。
- 所有 Java 编辑使用 `apply_patch`，每个任务完成后运行对应测试并单独提交。

---

### Task 1: 增加维度 ID并统一服务端/客户端时缓判定

**Files:**
- Modify: `src/main/java/com/example/timecontroller/data/TimeSlowData.java`
- Modify: `src/main/java/com/example/timecontroller/data/TimeSlowSavedData.java`
- Modify: `src/main/java/com/example/timecontroller/command/TimeControllerCommand.java`
- Modify: `src/main/java/com/example/timecontroller/mixin/ServerLevelMixin.java`
- Modify: `src/main/java/com/example/timecontroller/client/ClientTimeSlowManager.java`
- Modify: `src/main/java/com/example/timecontroller/util/SlowRateAccess.java`
- Modify: `src/main/java/com/example/timecontroller/TimeControllerMod.java`
- Test: `src/test/java/com/example/timecontroller/data/TimeSlowDataDimensionTest.java`

**Interfaces:**
- Produces `TimeSlowData.dimensionId(): ResourceLocation` and `TimeSlowData.isInDimension(ResourceLocation): boolean`.
- `TimeSlowSavedData` 的实体和位置查询继续接收 `ServerLevel`，但必须先调用 `isInDimension(level.dimension().location())`。
- `TimeSlowData.encode/decode` 和 SavedData NBT 使用同一个维度 ID 字段名 `dimension`。
- `build.gradle` 增加 `runTimeControllerTests` JavaExec 入口，执行 `com.example.timecontroller.TimeControllerTestSuite`；该入口在 Task 5 完成后扩展测试列表。

- [ ] **Step 1: 写维度判定失败测试**

在 `TimeSlowDataDimensionTest` 中先使用目标构造器和断言表达新接口：

```java
TimeSlowData data = new TimeSlowData(
        caster, new ResourceLocation("minecraft", "the_nether"),
        TimeSlowMode.GLOBAL, 100, -1, 10L, null, 32.0, null);
require(data.isInDimension(new ResourceLocation("minecraft", "the_nether")),
        "同维度应匹配");
require(!data.isInDimension(new ResourceLocation("minecraft", "overworld")),
        "跨维度不应匹配");
```

- [ ] **Step 2: 编译测试确认失败**

运行：`.\gradlew.bat compileTestJava --offline --no-daemon --console=plain`

预期：由于 `TimeSlowData` 尚无维度参数和 `isInDimension` 方法，测试编译失败。

- [ ] **Step 3: 实现数据模型和序列化**

将 `ResourceLocation dimensionId` 插入 `TimeSlowData`，实现 `isInDimension`，并在 `encode/decode` 写入/读取维度资源位置。更新所有 `new TimeSlowData(...)` 调用。

在 `TimeSlowSavedData.save/load` 写入/读取 `dimension`；旧记录没有该字段时使用 `new ResourceLocation("minecraft", "overworld")`。所有 `getEffectiveSlow`、`getRateAt`、`getGlobalRate` 的循环都跳过其他维度记录。

指令创建使用 `src.getLevel().dimension().location()`。服务端 Tick、天气、方块实体和客户端 `getTickRate/getRateAt` 使用同维度条件；持续时间统一使用 `server.overworld().getGameTime()`，不再传入其他维度的本地游戏时间。

- [ ] **Step 4: 增加序列化和跨维度测试**

测试至少覆盖：

```java
FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
TimeSlowData original = /* nether record */;
original.encode(buf);
TimeSlowData decoded = TimeSlowData.decode(buf);
require(original.dimensionId().equals(decoded.dimensionId()), "网络维度未保留");
```

同时测试旧 NBT 没有 `dimension` 字段时加载为主世界，并测试两个维度的 `GLOBAL` 记录不会互相影响。测试使用 Forge 已提供的 Netty/Minecraft 类，不新增依赖。

- [ ] **Step 5: 编译测试确认通过**

运行：`.\gradlew.bat compileTestJava --offline --no-daemon --console=plain`

预期：新增维度测试和已有延迟伤害队列测试均能编译通过；可执行测试在 Task 5 的统一入口创建后运行。

- [ ] **Step 6: 检查差异并提交**

运行：`git diff --check`

提交仅包含本任务列出的源码、测试和 `build.gradle`：

```text
git add build.gradle src/main/java/com/example/timecontroller/data/TimeSlowData.java src/main/java/com/example/timecontroller/data/TimeSlowSavedData.java src/main/java/com/example/timecontroller/command/TimeControllerCommand.java src/main/java/com/example/timecontroller/mixin/ServerLevelMixin.java src/main/java/com/example/timecontroller/client/ClientTimeSlowManager.java src/main/java/com/example/timecontroller/util/SlowRateAccess.java src/main/java/com/example/timecontroller/TimeControllerMod.java src/test/java/com/example/timecontroller/data/TimeSlowDataDimensionTest.java
git commit -m "fix: isolate time slow state by dimension"
```

### Task 2: 完善玩家实体状态包过滤

**Files:**
- Modify: `src/main/java/com/example/timecontroller/mixin/ServerGamePacketListenerImplMixin.java`
- Create: `src/main/java/com/example/timecontroller/mixin/EntityPacketFilter.java`
- Test: `src/test/java/com/example/timecontroller/network/EntityPacketFilterTest.java`

**Interfaces:**
- `EntityPacketFilter.extractEntityIds(Packet<?> packet): IntStream` 返回包关联的全部实体 ID。
- `EntityPacketFilter.isLifecyclePacket(Packet<?> packet): boolean` 对生成、移除实体包返回 true。
- 过滤器仅对时停施法者状态包生效，生命周期包始终放行。

- [ ] **Step 1: 写包分类失败测试**

创建纯数据包分类测试，调用尚未存在的 `EntityPacketFilter.extractEntityIds` 与 `isLifecyclePacket`，要求移动、传送、速度、动画、元数据、受伤动画、装备、属性、骑乘/实体链接进入状态包集合，生成和移除进入生命周期集合。

- [ ] **Step 2: 运行测试确认失败**

运行：`.\gradlew.bat runTimeControllerTests --offline --no-daemon --console=plain`

预期：包分类接口尚未实现，测试失败。

- [ ] **Step 3: 实现实体 ID 提取**

创建 `EntityPacketFilter`，并在现有 Mixin 中调用它。以下 1.20.1 官方映射 getter 直接用于实体 ID 提取：

```text
ClientboundSetEntityDataPacket.id()
ClientboundHurtAnimationPacket.id()
ClientboundSetEquipmentPacket.getEntity()
ClientboundUpdateAttributesPacket.getEntityId()
ClientboundSetPassengersPacket.getVehicle() + getPassengers()
ClientboundSetEntityLinkPacket.getSourceId() + getDestId()
```

保留现有移动、传送、速度和动画包处理。`ClientboundAddEntityPacket` 与 `ClientboundRemoveEntitiesPacket` 只用于生命周期分类，不取消发送。

对多实体包，只要其中任意实体是时停施法者，就过滤该状态包。未知包不猜字段、不拦截，并保留兼容性注释。

- [ ] **Step 4: 更新 Mixin 配置和过滤条件**

只在接收者不是时停施法者、包关联玩家是当前数据中的时停施法者、且包不是生命周期包时取消发送。时停结束的最终 `ClientboundTeleportEntityPacket` 继续由 `onTimeSlowRemoved` 发送。

如果 1.20.1 官方映射已提供 getter，不添加重复 accessor；继续使用现有 `ClientboundMoveEntityPacketAccessor` 处理移动包。新的过滤辅助类不需要加入 Mixin 配置。

- [ ] **Step 5: 运行包分类测试和 Forge 编译**

运行：

```text
.\gradlew.bat compileTestJava --offline --no-daemon --console=plain
.\gradlew.bat compileJava --offline --no-daemon --console=plain
```

预期：分类测试通过，Java 编译通过。

- [ ] **Step 6: 检查差异并提交**

运行 `git diff --check` 后提交：

```text
git add src/main/java/com/example/timecontroller/mixin/ServerGamePacketListenerImplMixin.java src/main/java/com/example/timecontroller/mixin/EntityPacketFilter.java src/test/java/com/example/timecontroller/network/EntityPacketFilterTest.java
git commit -m "fix: filter time stopped player state packets"
```

### Task 3: 修复音效包装器 Tick 生命周期

**Files:**
- Modify: `src/main/java/com/example/timecontroller/client/SlowedSoundInstance.java`
- Create: `src/main/java/com/example/timecontroller/client/SlowedTickableSoundInstance.java`
- Modify: `src/main/java/com/example/timecontroller/mixin/client/SoundEngineMixin.java`
- Test: `src/test/java/com/example/timecontroller/client/SoundWrapperTest.java`

**Interfaces:**
- `SlowedSoundInstance implements SoundInstance`，不得实现 `TickableSoundInstance`。
- `SlowedTickableSoundInstance implements TickableSoundInstance`，只包装原本可 Tick 的委托实例。
- `SoundEngineMixin` 根据 `sound instanceof TickableSoundInstance` 选择包装器。

- [ ] **Step 1: 写失败测试**

测试先断言普通包装器不是 `TickableSoundInstance`，Tick 包装器仍然是，并且 Tick/停止状态会委托给原音效。

- [ ] **Step 2: 运行测试确认失败**

运行：`.\gradlew.bat runTimeControllerTests --offline --no-daemon --console=plain`

预期：当前 `SlowedSoundInstance` 无条件实现 Tick 接口，普通包装器测试失败。

- [ ] **Step 3: 拆分包装器**

将当前委托属性和 pitch 缩放逻辑保留在普通包装器；把 `tick()` 与 `isStopped()` 委托逻辑移动到 `SlowedTickableSoundInstance`。普通包装器不暴露 Tick 方法。

- [ ] **Step 4: 修改播放入口**

在 `SoundEngineMixin` 中保留已包装音效和相对音效的快速返回；速率小于 1 时按原音效类型构造对应包装器，再递归调用原始 `SoundEngine.play`。

- [ ] **Step 5: 编译测试和生产代码**

运行：`.\gradlew.bat compileTestJava --offline --no-daemon --console=plain` 和 `.\gradlew.bat compileJava --offline --no-daemon --console=plain`，确认普通包装器不进入 Tick 类型且编译通过；测试执行在 Task 5 的统一入口中完成。

- [ ] **Step 6: 提交**

```text
git add src/main/java/com/example/timecontroller/client/SlowedSoundInstance.java src/main/java/com/example/timecontroller/client/SlowedTickableSoundInstance.java src/main/java/com/example/timecontroller/mixin/client/SoundEngineMixin.java src/test/java/com/example/timecontroller/client/SoundWrapperTest.java
git commit -m "fix: preserve slowed sound tick lifecycle"
```

### Task 4: 固化普通实体语义并修正文档注释

**Files:**
- Modify: `src/main/java/com/example/timecontroller/util/EntitySlowHelper.java`
- Modify: `src/main/java/com/example/timecontroller/mixin/ServerLevelMixin.java`
- Modify: `src/main/java/com/example/timecontroller/util/SlowTickingBlockEntity.java`
- Create: `src/main/java/com/example/timecontroller/util/SlowTickSemantics.java`
- Modify: `README.md`
- Test: `src/test/java/com/example/timecontroller/util/EntitySlowSemanticsTest.java`

**Interfaces:**
- 保持 `EntitySlowHelper.slowTick(Entity, double, Runnable)` 签名不变。
- `SlowTickSemantics.classify(boolean player, boolean projectile, double rate): Mode` 返回 `FULL_FREEZE`、`MOVEMENT_ONLY`、`PROJECTILE_COMPENSATED`、`PLAYER_PACKET_ISOLATED` 或 `NORMAL`。
- `EntitySlowHelper` 只使用该分类统一注释和分支语义，不改变实际物理算法。

- [ ] **Step 1: 写语义测试**

测试调用 `SlowTickSemantics.classify`，明确断言：普通实体中间速率是 `MOVEMENT_ONLY`，完全时停是 `FULL_FREEZE`，抛射体是 `PROJECTILE_COMPENSATED`，玩家是 `PLAYER_PACKET_ISOLATED`，速率大于等于 1 是 `NORMAL`。

- [ ] **Step 2: 运行测试确认失败**

运行：`.\gradlew.bat runTimeControllerTests --offline --no-daemon --console=plain`

预期：语义分类接口不存在，测试失败。

- [ ] **Step 3: 固化代码注释和命名**

更新 `EntitySlowHelper`、`ServerLevelMixin` 和 `SlowTickingBlockEntity` 的注释，明确普通实体中间速率会继续执行 AI、计时器等原版 Tick，仅对最终位移做缩放；说明完全时停才会跳过实体 Tick。

- [ ] **Step 4: 更新 README 特性、原理和限制**

删除“红石、作物、日夜完全不受影响”的笼统表述，改为：红石计划 Tick、流体 Tick、方块实体 Tick、天气周期会按位置/全局规则减速；随机 Tick、日夜时间和未接入的世界级系统不受影响。补充维度隔离、玩家包过滤边界、普通实体语义和延迟伤害说明。

- [ ] **Step 5: 编译语义测试**

运行：`.\gradlew.bat compileTestJava --offline --no-daemon --console=plain`，预期语义测试和此前数据测试均能编译；测试执行在 Task 5 的统一入口中完成。

- [ ] **Step 6: 提交**

```text
git add README.md src/main/java/com/example/timecontroller/util/EntitySlowHelper.java src/main/java/com/example/timecontroller/mixin/ServerLevelMixin.java src/main/java/com/example/timecontroller/util/SlowTickingBlockEntity.java src/test/java/com/example/timecontroller/util/EntitySlowSemanticsTest.java
git commit -m "docs: clarify TimeController tick semantics"
```

### Task 5: 增加测试入口和单人/专用服验收矩阵

**Files:**
- Create: `src/test/java/com/example/timecontroller/TimeControllerTestSuite.java`
- Modify: `build.gradle`
- Modify: `README.md`

**Interfaces:**
- `TimeControllerTestSuite.main(String[])` 顺序调用 `DelayedDamageQueueTest`、`TimeSlowDataDimensionTest`、`EntityPacketFilterTest`、`SoundWrapperTest` 和 `EntitySlowSemanticsTest` 的 main 方法，任何断言失败都以非零退出。
- Gradle 任务 `runTimeControllerTests` 依赖 `testClasses`，使用 `sourceSets.test.runtimeClasspath` 执行测试套件。

- [ ] **Step 1: 写测试套件失败入口**

先创建测试套件，调用已经规划的五个测试 main 方法；此时缺少后续测试类，入口应因类缺失而失败。

- [ ] **Step 2: 运行测试确认失败**

运行：`.\gradlew.bat runTimeControllerTests --offline --no-daemon --console=plain`

预期：测试入口因缺少待实现测试类或场景断言失败。

- [ ] **Step 3: 注册无第三方依赖的 Gradle 任务**

在 `build.gradle` 添加：

```groovy
tasks.register('runTimeControllerTests', JavaExec) {
    dependsOn testClasses
    classpath = sourceSets.test.runtimeClasspath
    mainClass = 'com.example.timecontroller.TimeControllerTestSuite'
}
```

- [ ] **Step 4: 编写场景清单**

README 记录每个场景的命令、参与玩家和预期：单人集成服、专用服双客户端、跨维度、多人同时施法、时停玩家攻击非时停玩家、反伤，以及普通音效/Create 动画。纯 Java 测试只覆盖可自动化的数据规则，客户端视角和网络行为标记为专用服手工验收。

- [ ] **Step 5: 运行测试套件**

运行：`.\gradlew.bat runTimeControllerTests --offline --no-daemon --console=plain`

预期：所有自动化测试返回 0；README 场景清单与实现语义一致。

- [ ] **Step 6: 提交**

```text
git add build.gradle README.md src/test/java/com/example/timecontroller/TimeControllerTestSuite.java
git commit -m "test: add TimeController regression suite"
```

### Task 6: 完整构建、资源检查和最终验收

**Files:**
- Verify: `src/main/resources/timecontroller.mixins.json`
- Verify: `src/main/resources/data/timecontroller/projectile_gravity/**/*.json`
- Verify: `build/libs/timecontroller-1.0.0.jar`
- Verify: all changed Java and test files

**Interfaces:**
- 不新增生产接口；本任务只进行完整验证和差异审查。

- [ ] **Step 1: 运行完整自动化测试**

运行：`.\gradlew.bat runTimeControllerTests --offline --no-daemon --console=plain`，记录退出码和每个测试结果。

- [ ] **Step 2: 运行 Forge 完整构建**

运行：`.\gradlew.bat build --offline --no-daemon --console=plain`，确认编译、Mixin 注入到 JAR、重映射和 `test` 阶段均成功。

- [ ] **Step 3: 校验资源和 JAR 内容**

使用 PowerShell 解析所有资源 JSON，确认 `timecontroller.mixins.json` 可解析；使用 `jar tf build/libs/timecontroller-1.0.0.jar` 确认维度数据、网络过滤、声音包装器和测试不应进入生产 JAR 的预期内容。

- [ ] **Step 4: 做 Git 差异审查**

运行：

```text
git diff --check
git status --short
git diff --stat HEAD~6..HEAD
```

确认没有修改主项目之外的文件，没有新增第三方依赖，没有覆盖用户已有的反伤/延迟伤害实现。

- [ ] **Step 5: 完成专用服手工验收记录**

按照 README 矩阵执行至少一次单人集成服、两客户端专用服、跨维度和多人同时施法场景；记录时停状态、玩家包可见性、声音生命周期和时停结束后的状态。

- [ ] **Step 6: 汇总结果**

最终报告包含：修改文件、自动化测试命令与退出码、Forge 构建结果、JAR 路径、未能在当前环境执行的手工场景，以及现存弃用 API 警告。不得把未执行的专用服验收描述为已通过。
