# TimeController KubeJS API 设计规格

## 目标

为 Minecraft 1.20.1 Forge 47.4.6 的 TimeController 增加可选 KubeJS 集成，使服务端 KubeJS 脚本能够调用现有时缓能力。接口覆盖当前命令支持的全部模式，不改变原有命令、时缓计算、玩家网络过滤、反伤和延迟伤害语义。

## 范围与约束

- 目标环境：Minecraft 1.20.1、Forge 47.4.6、Java 17。
- KubeJS-2001 作为编译期接口依赖，运行时不打包 KubeJS、Architectury 或 Rhino。
- KubeJS 未安装时，TimeController 主体必须正常加载，专用服务器不得因 KubeJS 类引用崩溃。
- KubeJS 插件只通过 `kubejs.plugins.txt` 被 KubeJS 发现；TimeController 的 Forge 主入口不直接引用 KubeJS 类。
- API 只执行服务端操作；客户端脚本调用时返回明确错误，不访问客户端专有类。
- 不新增第三方运行时依赖，不修改 KubeJS-2001 源码。

## 对外 API

KubeJS 全局绑定名称为 `TimeController`，绑定对象由 `TimeControllerKubeJSPlugin` 注册。

### 添加时缓

```js
TimeController.add(event.level, player, {
    mode: 'global',
    percentage: 100,
    duration: 200
})
```

`add(level, caster, options)` 的参数约定如下：

| 字段 | 类型 | 必需 | 说明 |
|---|---|---:|---|
| `level` | `ServerLevel` 或 KubeJS 服务端 Level 对象 | 是 | 用于确定时缓所属维度和服务端实例 |
| `caster` | 在线 `ServerPlayer` 或 KubeJS 玩家对象 | 是 | 施法者必须属于 `level` 所在维度 |
| `mode` | 字符串 | 是 | `global`、`sphere_follow`、`sphere_fixed`、`targets`、`raycast` |
| `percentage` | 整数 | 是 | 0–100，100 表示完全时停 |
| `duration` | 整数 | 是 | `-1` 表示无限，否则必须大于等于 0 |
| `radius` | 有限数字 | 球形可选 | 球形半径默认 32；必须大于 0 |
| `center` | 坐标对象 | `sphere_fixed` 必需 | `{x, y, z}`，三个值必须为有限数字 |
| `targets` | 实体集合 | `targets` 必需 | 元素必须是实体对象；只保存 UUID |
| `range` | 有限数字 | `raycast` 可选 | 射线范围默认 64，限制为 1–256 |

其中 `sphere_fixed` 的 `center` 是固定区域中心；`sphere_follow` 以施法者当前坐标为中心；`targets` 使用目标 UUID 集合；`raycast` 使用 `range` 复用现有服务端射线规则，命中一个目标后创建目标列表时缓。

添加成功返回创建的 `TimeSlowData`，便于脚本记录施法者、维度、模式和持续时间。相同施法者已有时缓时沿用当前 `TimeSlowSavedData.addSlow` 的覆盖行为。

### 查询和移除

```js
TimeController.remove(event.level, player) // 返回 boolean
TimeController.has(event.level, player)    // 返回 boolean
TimeController.list(event.level)           // 返回当前服务端所有 TimeSlowData
```

- `remove` 只移除指定玩家在当前维度的活跃时缓；若记录属于其他维度则返回 `false`，并调用现有移除流程，包含客户端同步、状态恢复和延迟伤害结算。
- `has` 按当前统一服务端时间、玩家当前维度和过期状态判断，不改变伤害模块使用的 `isCaster(UUID)` 语义。
- `list` 返回当前服务端全部配置，保留每条记录的维度 ID。

## 组件与数据流

1. `kubejs.plugins.txt` 声明 `com.example.timecontroller.kubejs.TimeControllerKubeJSPlugin`。
2. KubeJS 加载插件并调用 `registerBindings`，注册 `TimeControllerKubeJSBindings`。
3. 绑定层将 KubeJS 的 Level、Player、Entity 和 Map/Collection 转换为 Minecraft 服务端对象，并严格校验参数。
4. 绑定层根据 `mode` 创建现有的 `TimeSlowData`，使用 `TimeControllerMod.getUnifiedGameTime(server)` 生成起始 tick。
5. 绑定层调用 `TimeSlowSavedData.addSlow` 与 `TimeControllerMod.onTimeSlowAdded`，复用原有持久化和客户端同步。
6. 查询、移除和过期判断均复用现有 `TimeSlowSavedData` 与 `TimeControllerMod` 流程，不复制时缓业务规则。

内部实现按职责拆分：插件类只负责 KubeJS 生命周期；绑定类负责脚本类型转换和公开方法；参数解析辅助类负责选项校验；射线计算复用或提取现有命令逻辑，避免命令和脚本两套规则漂移。

## 错误处理与安全边界

- `level` 不是服务端 Level、`caster` 不是在线服务端玩家、玩家不属于指定维度、选项不是对象时抛出 `IllegalArgumentException`，错误消息包含字段名。
- 缺少必需字段、未知字段、模式字符串错误、数值非有限、整数不完整或超出范围时拒绝调用，不静默截断或填充错误值。
- `targets` 中非实体对象、跨服务器对象和空目标集合按明确错误处理；目标实体跨维度不改变现有 `TimeSlowData` 的维度判定。
- `raycast` 只能在服务端玩家上执行，不能使用控制台或客户端对象伪造视线。
- 不在绑定层直接接收脚本传入的任意 UUID 来绕过在线玩家校验；目标列表只保存已解析实体的 UUID。
- 所有公开方法都不加载 `net.minecraft.client` 类。

## 依赖与打包

`build.gradle` 增加与 ParticleJS 相同的 `compileOnly` 本地接口依赖：KubeJS-2001 common 输出，以及其编译所需的 Architectury/Rhino 接口。依赖路径必须指向当前工作区已有项目，不复制或打包依赖。

`mods.toml` 增加可选 KubeJS 依赖声明，版本不强制锁定；`kubejs.plugins.txt` 仅作为 KubeJS 插件发现入口。最终 TimeController JAR 不应包含 `dev/latvian/mods/kubejs`、`dev/latvian/mods/rhino` 或 Architectury 类。

## 文档与示例

README 增加：

- KubeJS 可选安装说明和服务端脚本生命周期。
- `TimeController.add/remove/has/list` 示例。
- 五种模式的字段示例，包括固定中心、目标集合和射线模式。
- 参数错误、维度限制、重启/重载边界。
- 说明 KubeJS 插件未安装时 TimeController 仍可运行。

## 测试与验收

自动检查包括：

- KubeJS 插件类、`kubejs.plugins.txt` 和可选依赖资源存在。
- 绑定层数值、模式、字段、实体/玩家/维度解析和错误路径测试。
- 全局、跟随球形、固定球形、目标列表、射线模式均能生成预期 `TimeSlowData`。
- `remove/has/list` 的维度和过期语义测试。
- JAR 不包含 KubeJS 运行时类，且不新增第三方运行时依赖。

人工验收包括：

- 安装 KubeJS-2001 的单人集成服执行服务端脚本，检查 KubeJS 日志无加载错误。
- 专用服务器执行全局和球形脚本，确认客户端同步与原命令一致。
- 跨维度、多玩家同时施法、反伤和延迟伤害场景确认原有语义不变。
- 移除或自然过期后确认状态恢复、网络包过滤和伤害结算正常。
- 移除 KubeJS 后启动专用服务器，确认 TimeController 单独加载成功。
