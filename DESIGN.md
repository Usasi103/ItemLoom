# ItemLoom 设计说明

本文说明 ItemLoom 2.11.1 的模块划分、依赖边界、核心流程与对外契约。功能使用见 [USAGE.md](USAGE.md)，构建与验证见 [BUILDING.md](BUILDING.md)，待办事项见 [TODO.md](TODO.md)，版本历史见 [CHANGELOG.md](CHANGELOG.md)。

## 1 模块与依赖方向

ItemLoom 采用多模块 Gradle 工程：

| 模块 | 职责与依赖边界 |
| --- | --- |
| `core` | 物品目录、生成上下文、预算、身份、重建纯规则、装备对比计算与动作控制流；纯 Java 21，零 Bukkit/Paper 依赖 |
| `compat-ni` | 直接解析 NeigeItems YAML、继承、节点、表达式和脚本；仅依赖 `core` 与 Nashorn |
| `compat-sx` | 直接解析 SX-Item Default/Import、随机表达式、锁值和脚本；仅依赖 `core` |
| `paper26` | Paper 26.2 + NMS 运行时实现，组合 `core` / `compat-ni` / `compat-sx` / `libs/keystone-0.4.0.jar` / 过滤后的 `ItemBridge` |
| `vendor/itembridge` | 仅包含经署名的 ItemBridge 提供者发现定制源码；打包时剔除原 NI/SX 提供者类 |

对外只发布两类产物：

- `dist/ItemLoom-<version>.jar`：运行期 Shadow 插件包，重定位 `dev.keystone` → `dev.itemloom.internal.keystone`、`cn.gtemc.itembridge` → `dev.itemloom.internal.itembridge`、`org.objectweb.asm` → `dev.itemloom.internal.asm`；不包含 `sparrow-yaml`、Kotlin、TabooLib 或任何私有资源。
- `dist/ItemLoom-<version>-api.jar`：包含 `dev.itemloom.api.*` 与 `dev.itemloom.core.*`，供下游插件（如 `Malkuth`、`Enchant`、`Attribute`）以 `compileOnly` 方式直接编译接入，零反射。

## 2 分层与主要子系统

| 子系统 | 包路径 | 职责与主要流程 |
| --- | --- | --- |
| 公开 API 与 SPI | `dev.itemloom.api` | `ItemLoom` 生成/识别/重建服务、`ItemGenerateEvent`、`EquipmentProvider`、`ComparisonStatProvider`、`BoundItemMailbox` SPI |
| 运行时编排 | `dev.itemloom.paper.runtime` | `FormatRuntimeLoader` 准备并校验 NI/SX 候选版本，原子发布到 `ItemsService`；失败保留当前版本 |
| 物品与 NBT 兼容 | `dev.itemloom.paper.compat`、`compat.nbt` | NI 物品生成、目录、快照保存与脚本/NBT 视图；`LegacyNbt` 拆分为 5 个协同类（均 ≤ 710 行），提供原子预览与冲突拒绝 |
| 行为与维护 | `dev.itemloom.paper.action` | 触发、消耗、冷却、耐久、充能、到期、自动更新、战利品袋与灵魂绑定归还账本（`ReturnLedger` 通过 `BoundItemMailbox` SPI 交付） |
| 客户端显示与对比 | `dev.itemloom.paper.display`、`compare`、`nms` | Paper 26.2 组件编解码、连接级有界发包队列、250ms 超时兜底与恢复；`ItemPackets` 主路径零 Stream 分配 |
| 掉落光柱 | `dev.itemloom.paper.beam`、`online.toraka.lootbeam` | 物品掉落光柱、偏好 SQLite（经 Keystone `DataSources`）、CraftEngine 可选模型来源；保留 `PrefsCache`/`PlayerPrefs` 兼容读取 |
| 可选外部集成 | `dev.itemloom.paper.integration`、`command` | CraftEngine 小写 `itemloom` 来源注册（`MethodHandle` 缓存；主线程完整生成、异步工作线程只读快照无事件构建与只读 NBT ID 识别）、PlaceholderAPI（`%itemloom_*%` / `%ni_*%` / `%gearcompare_*%`）、MythicMobs、Vault 及 `/itemloom` / `/lootbeam` / `/soulbind` 命令 |

## 3 关键数据与行为契约

- **配置无损读取**：普通加载、重载与生成不回写 NI/SX 原始 YAML 或 JS 文件；仅显式 `save` 命令和脚本保存接口写约定目标。
- **物品身份与重建**：原生物品使用 `itemloom:items` schema 1；`ItemLoom.rebuild(...)` 保留数量、NI 自定义耐久/充能（按上限钳制）、原版耐久伤害、附魔、ProtectNBT/组件与指定 PDC。
- **灵魂绑定与邮箱解耦**：保留 `torakasoulbind:owner` / `torakasoulbind:owner_name` PDC 与归还账本；归还交付通过 Bukkit `ServicesManager` 解析 `BoundItemMailbox`，不再反向反射 `Malkuth`。
- **异常与热路径策略**：不在常规业务中用 `catch (Throwable)` 吞掉 JVM `Error`（仅保留脚本/外部回调与回滚清场边界，明确放行 `Error`）；显示发包路径 `ItemPackets` 与装备对比快照避免流式临时分配。
- **Keystone 0.4.0 接入**：移除本地 `vendor/keystone` 副本与 `sparrow-yaml`，统一依赖已发布的 `libs/keystone-0.4.0.jar`，与 Paper 内置 SnakeYAML 2.x 协同。

## 4 已知边界

- 脚本引擎运行在 Nashorn 上，不是安全沙盒；任意第三方扩展或异步直接操作 live Bukkit 对象不在保证范围内。
- 装备对比在缺少完整上下文（如外部未登记物品）时退回单条数值比较；创造模式不强制整包库存重发。
- CraftEngine 当前未提供公开来源注销 API，插件卸载后已注册的 `itemloom` 来源委托为空实现。CraftEngine 异步线程构建（如配方加载期的 `ExternalSourceProcessor`）采用只读快照构建，不触发同步 `ItemGenerateEvent`、`post-generate` 动作或第三方 Java `ItemProvider`；主线程合成与发放仍走完整生成管线。
