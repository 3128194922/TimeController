# TimeController KubeJS API Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 为 TimeController 增加可选 KubeJS 服务端 API，完整覆盖现有五种时缓模式，并保持原有命令、伤害、维度和网络行为不变。

**Architecture:** 以 `kubejs.plugins.txt` 发现一个独立 KubeJS 插件，由全局 `TimeController` 绑定接收脚本对象。KubeJS 绑定只负责对象转换和严格校验；通用 `TimeControllerService` 负责创建、查询、移除和射线目标逻辑，命令与脚本共同调用它，避免规则分叉。

**Tech Stack:** Minecraft 1.20.1、Forge 47.4.6、Java 17、KubeJS-2001、Architectury、Rhino、ForgeGradle、Mixin。

**Spec:** `docs/superpowers/specs/2026-09-05-timecontroller-kubejs-api-design.md`

## Global Constraints

- 目标环境：Minecraft 1.20.1、Forge 47.4.6、Java 17。
- KubeJS-2001 作为编译期接口依赖，运行时不打包 KubeJS、Architectury 或 Rhino。
- KubeJS 未安装时，TimeController 主体必须正常加载，专用服务器不得因 KubeJS 类引用崩溃。
- KubeJS 插件只通过 `kubejs.plugins.txt` 被 KubeJS 发现；TimeController 的 Forge 主入口不直接引用 KubeJS 类。
- API 只执行服务端操作；客户端脚本调用时返回明确错误，不访问客户端专有类。
- 不新增第三方运行时依赖，不修改 KubeJS-2001 源码。

---

### Task 1: 建立可选 KubeJS 插件入口

**Files:**
- Modify: `build.gradle` — 增加与 ParticleJS 一致的 KubeJS/Architectury/Rhino `compileOnly` 本地接口路径。
- Modify: `src/main/resources/META-INF/mods.toml` — 增加 optional KubeJS dependency。
- Create: `src/main/resources/kubejs.plugins.txt` — 声明插件类名。
- Create: `src/main/java/com/example/timecontroller/kubejs/TimeControllerKubeJSPlugin.java` — 实现 `KubeJSPlugin` 并注册 `TimeController` 绑定。
- Create: `src/main/java/com/example/timecontroller/kubejs/TimeControllerKubeJSBindings.java` — 先建立公开方法签名和服务端对象转换入口。
- Create: `src/test/java/com/example/timecontroller/kubejs/KubeJSIntegrationResourceTest.java` — 检查插件资源与可选依赖声明。
- Modify: `src/test/java/com/example/timecontroller/TimeControllerTestSuite.java` — 加入资源测试。

**Interfaces:**
- Produces `TimeControllerKubeJSPlugin.registerBindings(BindingsEvent)`，注册 `event.add("TimeController", new TimeControllerKubeJSBindings())`。
- Produces绑定方法：`add(Object, Object, Map<?, ?>)`、`remove(Object, Object)`、`has(Object, Object)`、`list(Object)`。

- [ ] **Step 1: 写资源失败测试**

测试读取 classpath 中的 `kubejs.plugins.txt`，要求唯一非空类名为 `com.example.timecontroller.kubejs.TimeControllerKubeJSPlugin`；同时读取 `mods.toml`，要求包含 `modId="kubejs"` 和 `mandatory=false`。

- [ ] **Step 2: 运行测试确认失败**

运行：`.\gradlew.bat runTimeControllerTests --offline --no-daemon --console=plain`

预期：资源测试因 `kubejs.plugins.txt` 和 KubeJS 可选声明不存在而失败。

- [ ] **Step 3: 增加可选依赖和插件入口**

复用 ParticleJS 的本地编译期依赖路径，使用 `compileOnly files(...)`，不使用 `implementation` 或 `runtimeOnly`。插件类只引用 KubeJS 公共 API；TimeController 的 `@Mod` 主类和 Forge 事件类不得导入 KubeJS。

- [ ] **Step 4: 运行资源测试确认通过**

运行：`.\gradlew.bat runTimeControllerTests --offline --no-daemon --console=plain`

预期：资源测试通过；若编译失败，先确认 `E:\Server_mod\其他项目\KubeJS-2001\common\bin\main` 及 ParticleJS 使用的相关 compileOnly JAR 路径存在。

- [ ] **Step 5: 提交**

```text
git add build.gradle src/main/resources/META-INF/mods.toml src/main/resources/kubejs.plugins.txt src/main/java/com/example/timecontroller/kubejs src/test/java/com/example/timecontroller/kubejs src/test/java/com/example/timecontroller/TimeControllerTestSuite.java
git commit -m "feat: add optional KubeJS plugin entry"
```

### Task 2: 抽取命令和脚本共用的时缓服务

**Files:**
- Create: `src/main/java/com/example/timecontroller/TimeControllerService.java` — 共用添加、移除、查询和射线目标逻辑。
- Modify: `src/main/java/com/example/timecontroller/command/TimeControllerCommand.java` — 改用服务类，保持命令文字和参数行为。
- Create: `src/test/java/com/example/timecontroller/TimeControllerServiceTest.java` — 测试不依赖真实服务器的参数/数据构造辅助。

**Interfaces:**
- `TimeSlowData add(ServerLevel level, ServerPlayer caster, TimeSlowMode mode, int percentage, long duration, double radius, Vec3 fixedCenter, Set<UUID> targets)`：使用统一服务端 tick，写入 `TimeSlowSavedData` 后调用 `TimeControllerMod.onTimeSlowAdded`。
- `boolean remove(ServerLevel level, ServerPlayer caster)`：只移除 caster 当前维度的有效记录；成功时调用既有移除流程。
- `boolean has(ServerLevel level, ServerPlayer caster)`：按当前统一 tick、维度和过期状态判断。
- `List<TimeSlowData> list(ServerLevel level)`：返回当前服务器全部记录，并保留维度 ID。
- `Optional<Entity> raycastTarget(ServerPlayer caster, double range)`：复用命令当前射线规则，返回单个命中目标实体；绑定层再保存其 UUID。

- [ ] **Step 1: 写服务行为测试**

为服务类的纯校验辅助写断言：百分比、持续时间、半径和射线范围边界；`has/remove` 的维度比较规则。依赖真实服务器的统一 tick、保存和广播路径由命令回归及后续运行环境验证覆盖；纯测试不得构造真实 `MinecraftServer`。

- [ ] **Step 2: 运行失败测试**

运行：`.\gradlew.bat compileTestJava --offline --no-daemon --console=plain`

预期：服务接口或纯校验辅助尚未存在时失败。

- [ ] **Step 3: 实现最小服务并迁移命令**

先把 `TimeControllerCommand.executeAdd` 中的 `TimeSlowData` 创建、保存、广播提取到服务类；再把 `executeRemove` 和 `executeAddWithRaycast` 接到服务类。固定球形继续使用命令源位置作为 `fixedCenter`，目标和射线模式继续只保存 UUID；射线服务返回命中的服务端实体，命令层负责提示文本。

- [ ] **Step 4: 运行命令回归与服务测试**

运行：`.\gradlew.bat compileJava compileTestJava runTimeControllerTests --offline --no-daemon --console=plain`

预期：原有回归测试和服务测试全部通过，命令文本/参数无变化。

- [ ] **Step 5: 提交**

```text
git add src/main/java/com/example/timecontroller/TimeControllerService.java src/main/java/com/example/timecontroller/command/TimeControllerCommand.java src/test/java/com/example/timecontroller/TimeControllerServiceTest.java
git commit -m "refactor: share time slow operations"
```

### Task 3: 实现完整 KubeJS 绑定和严格选项解析

**Files:**
- Modify: `src/main/java/com/example/timecontroller/kubejs/TimeControllerKubeJSBindings.java` — 实现公开 API。
- Create: `src/main/java/com/example/timecontroller/kubejs/TimeControllerKubeJSOptions.java` — 解析 Map、坐标、实体集合和数值。
- Create: `src/test/java/com/example/timecontroller/kubejs/TimeControllerKubeJSOptionsTest.java` — 覆盖五种模式和错误路径。

**Interfaces:**
- `TimeControllerKubeJSOptions.parse(Map<?, ?> values)` 返回不可变解析结果：`mode`、`percentage`、`duration`、`radius`、`center`、`targets`、`range`。
- `TimeControllerKubeJSBindings.add(level, caster, options)`：接受 `ServerLevel` 或 `ServerLevelKJS`，接受在线 `ServerPlayer`/KubeJS 玩家对象；返回 `TimeSlowData`。
- `remove`、`has`：校验 Level 与玩家属于同一服务器和维度；分别返回 `boolean`。
- `list`：校验服务端 Level 后返回当前服务器 `List<TimeSlowData>`。

- [ ] **Step 1: 写解析失败测试**

覆盖合法 `global`、`sphere_follow`、`sphere_fixed`、`targets`、`raycast` Map，以及以下异常：缺少 `mode/percentage/duration`、未知字段、非整数百分比/持续时间、百分比不在 0–100、持续时间小于 -1、固定球形缺少或包含非有限坐标、目标列表为空、射线范围超出 1–256。

- [ ] **Step 2: 运行失败测试**

运行：`.\gradlew.bat compileTestJava --offline --no-daemon --console=plain`

预期：因解析器和绑定接口尚未实现而失败。

- [ ] **Step 3: 实现严格解析**

只接受 `Map<?, ?>`；字段名统一转字符串后校验白名单；数字必须是有限值，要求整数的字段必须满足 `value == Math.rint(value)`。目标元素必须是实体对象并转为 UUID，不接受脚本直接传入任意 UUID 绕过玩家校验。

- [ ] **Step 4: 实现绑定调用服务**

Level 转换支持 `ServerLevel` 和 `ServerLevelKJS.kjs$self()`；玩家必须在线、与 Level 同服务器且同维度。`raycast` 只允许 ServerPlayer，`sphere_fixed` 使用解析出的 `Vec3`，其余模式按解析结果调用 `TimeControllerService`。

- [ ] **Step 5: 运行所有纯 Java 测试**

运行：`.\gradlew.bat compileJava compileTestJava runTimeControllerTests --offline --no-daemon --console=plain`

预期：新增解析测试、原有延迟伤害/维度/过滤/音效/实体语义测试全部通过。

- [ ] **Step 6: 提交**

```text
git add src/main/java/com/example/timecontroller/kubejs src/test/java/com/example/timecontroller/kubejs
git commit -m "feat: expose TimeController API to KubeJS"
```

### Task 4: 文档、测试入口和打包边界

**Files:**
- Modify: `README.md` — 增加 KubeJS 安装、脚本示例、生命周期和错误边界。
- Modify: `src/test/java/com/example/timecontroller/TimeControllerTestSuite.java` — 确保资源、服务、解析测试均被调用。
- Modify: `build.gradle` — 将回归任务描述扩展为 KubeJS 集成纯 Java 套件（若 Task 1 已修改则只补描述）。

- [ ] **Step 1: 增加 README 示例**

文档必须包含可直接复制的服务端脚本：全局、跟随球形、固定球形、目标列表、射线、移除、查询；说明 `startup_scripts` 不适用，服务端脚本修改通过 `/reload` 生效，KubeJS 未安装时 TimeController 仍可运行。

- [ ] **Step 2: 增加资源和 JAR 检查**

回归入口检查 `kubejs.plugins.txt`、`mods.toml` optional KubeJS 声明以及五种添加模式、移除、查询和列表行为；打包检查不得出现 `dev/latvian/mods/kubejs`、`dev/latvian/mods/rhino`、Architectury 类。

- [ ] **Step 3: 运行套件**

运行：`.\gradlew.bat runTimeControllerTests --offline --no-daemon --console=plain`

预期：资源、服务、解析、既有回归测试全部 `[PASS]`。

- [ ] **Step 4: 提交**

```text
git add README.md build.gradle src/test/java/com/example/timecontroller/TimeControllerTestSuite.java
git commit -m "docs: document TimeController KubeJS API"
```

### Task 5: 最终 Forge/KubeJS 验证

**Files:**
- Modify: 本计划的执行台账 — 用复选框记录每项测试命令、结果和未覆盖的人工场景。
- Create: `docs/superpowers/reports/2026-09-05-timecontroller-kubejs-api-validation.md` — 保存最终验证证据。

- [ ] **Step 1: 执行完整构建**

运行：`$env:GRADLE_USER_HOME='C:\Users\Uniye\.gradle'; .\gradlew.bat clean build --offline --no-daemon --console=plain`

预期：Forge 1.20.1 构建成功，允许保留现有弃用 API 警告。

- [ ] **Step 2: 执行统一回归套件**

运行：`.\gradlew.bat runTimeControllerTests --offline --no-daemon --console=plain`

预期：所有测试 `[PASS]`，进程退出码为 0。

- [ ] **Step 3: 检查最终 JAR**

确认 `build/libs/timecontroller-1.0.0.jar` 包含 KubeJS 插件类和 `kubejs.plugins.txt`，但不包含 KubeJS、Rhino、Architectury 实现类；检查 `mods.toml`、Mixin 配置和资源 JSON 可读。

- [ ] **Step 4: 运行实际 KubeJS 场景**

在可用的本地 Forge 运行环境放入 KubeJS-2001 及 TimeController，使用 `server_scripts` 调用五种模式；检查 `logs/kubejs/server.log` 和 Forge 日志。随后移除 KubeJS，仅启动 TimeController 专用服，确认无 `NoClassDefFoundError`；若本机没有可启动的整合环境，记录为人工验证待执行项，不伪造通过结果。

- [ ] **Step 5: 记录边界**

明确自动测试不能代替真实客户端/专用服验证；人工验收至少覆盖多人、跨维度、同时施法、移除/过期、反伤和延迟伤害。

- [ ] **Step 6: 提交验证报告**

```text
git add docs/superpowers/plans/2026-09-05-timecontroller-kubejs-api-plan.md docs/superpowers/reports/2026-09-05-timecontroller-kubejs-api-validation.md
git commit -m "test: validate TimeController KubeJS integration"
```
