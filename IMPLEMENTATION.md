# 实现与待办

本页描述 ItemLoom 2.10.1 的实现结构，包含公开重建接口、可配置装备对比、CraftEngine 原生物品来源、掉落光柱和灵魂绑定。功能使用见 [USAGE](USAGE.md)，构建和验证见 [BUILDING](BUILDING.md)，历史版本见 [CHANGELOG](CHANGELOG.md)。

## 配置与数据契约

ItemLoom 直接读取支持范围内的 NI 和 SX 原配置，无需先转换格式。普通加载、重载和生成不回写 YAML 或 JavaScript；显式保存命令和脚本保存接口写入各自约定的目标。两种配置可共存，物品 ID 必须唯一。

原生物品继续使用 `itemloom:items` schema 1，保存 ID、锁定随机值和属性。NI 旧数据视图、脚本名称、既有物品标记和已支持的迁移入口按原有契约工作。`dev.itemloom.api` 保留公开 Java 接口及事件。其他产品的私有命名空间迁移、任意旧 NI/SX Java API 和 SX 第三方生成器不属于该契约。

## 模块与保留理由

| 区域 | 职责和实际调用方 |
|---|---|
| `core` | 物品目录、生成上下文、预算、身份和动作控制流；由两种配置实现及公开 provider API 共用，不依赖 Bukkit |
| `compat-ni` | 直接解析 NI YAML、继承、节点、表达式和脚本；保留支持范围内的输入顺序、类型和作用域 |
| `compat-sx` | 直接解析 SX Default/Import、随机表达式、锁值和脚本；不经 NI 配置转换 |
| `paper26/runtime` | 向物品服务、维护和显示提供已准备的配置版本、生成、保存、事件和生命周期能力；由 `FormatRuntimeLoader` 组合 |
| `paper26/compat` | NI 物品生成、目录、快照、保存和脚本/NBT 适配；在此边界提供旧名称和数据视图 |
| `paper26/action` | 游戏事件、消耗、来源提交、调度、输入、耐久、掉落和交付；回调前后核查版本及物理来源 |
| `paper26/display`、`nms` | Paper 26.2 组件、发送副本和回传凭据；保留未知组件与显式删除状态 |
| `paper26/integration`、`command` | 已支持的可选提供者、PAPI、MythicMobs、Vault 及 ItemLoom 管理命令 |
| `dev.itemloom.api` | 公开生成、重建、提供者接口及事件；装备与属性提供者独立于私有插件，按 owner 生命周期关闭 |
| `core/compare`、`paper26/compare` | Decimal 差值和 Division 式差段；主线程采集装备/候选/基础值，发包线程读取不可变快照 |
| `core` 的 `RebuildRules`、`paper26/runtime` 的 `ItemRebuilds` | 重建的纯规则（覆盖合并、结果校验、钳制、PDC 保留）和保留运行时状态的步骤；由 `ItemsService.rebuild` 调用 |
| `vendor/keystone` | 已署名的 37 份共享库源码，承担实际使用的命令、配置、调度、输入和存储职责 |
| `vendor/itembridge` | 已署名的提供者发现定制；原依赖的 NI/SX 提供者及原发现类从成品剔除 |

配置重载先准备并校验 NI/SX 候选，发布前再次检查输入是否变化。准备失败保留原版本和服务入口；安装阶段的失败按生命周期规则关闭未完整安装的服务。任意脚本或第三方回调产生的外部副作用不能自动回滚。

## 当前行为与边界

| 区域 | 实现 | 边界 |
|---|---|---|
| 生成和保存 | 材质、名称/Lore、附魔、属性、现代组件、NBT、生成事件、快照保存 | 快照保存当前结果，不恢复生成规则；组件须匹配目标 Paper |
| 脚本和动作 | 按配置版本管理 Nashorn 引擎与作用域，适配已支持的管理器、编辑器和函数 | 不是脚本沙盒；任意扩展和异步直接操作 live Bukkit 对象仍有边界 |
| NBT | 类型化值、可修改子节点、物品视图及提交校验；保留未修改字段 | 视图冲突和损坏身份须拒绝，不能以旧快照覆盖其他已提交修改 |
| 库存维护 | 充能、耐久、到期和更新；NI 逐 tick 检查，SX 活动队列每 20 tick 处理 | 无 SX Update 定义时不排队；尚无整服维护成本或多人负载结论 |
| 袋子与交付 | 工作预算、奖励上限、扣袋前校验和服务级余量账本 | 空奖励不扣袋；不能抢占任意回调，不承诺崩溃后恰好一次交付 |
| 显示 | 主线程解析、连接级有界队列、成功发送后授权回传；250ms 超时按序发送原始包，一秒后等待主线程确认再恢复并刷新库存；停用取消恢复 | 超时任务不重放，回传凭据仍校验；合成网络探针不能替代真实客户端预测、显示及第三方协议组合 |
| PAPI | NI parse/data/nbt/amount/count 和内存转换；异步读取最近结果 | 首次异步请求为空；现有 NI expansion 拥有者优先 |
| 外部物品底稿 | ItemBridge 每次生成并克隆，保留未被显式字段覆盖的数据 | 提供者须单独安装；禁用 NI/SX/ItemLoom 作为外部来源；不自动注入随机参数 |
| API/provider | 独立服务、生成、分组、保存和事件；注册/移除遵循主线程与所有者生命周期 | provider 输出不自动获得 ItemLoom 原生身份 |
| 重建（2.7.0） | 按覆盖节点重新生成；保留数量、NI 耐久与充能（按新上限钳制）、原版耐久伤害、附魔集合、ProtectNBT/组件与指定 PDC；`ItemGenerateEvent` 照常触发 | 不修改原物品；外部提供者不支持；SX 与无自定义耐久的保留路径已实现但未单独运行验证；真实客户端未验证 |
| 对比（2.8.0） | 可配置部位/属性/字形；equipment 与 stats/base 公开提供者；原生与 GearCompare PDC/PAPI；固定+百分比总贡献与差段 | 无完整候选时保留单条值比较；创造模式不强制整包刷新；有界候选缓存；无资源素材 |
| CE 来源 | 通过 CE 26.9.1 公开 `registerItemSource` 注册小写 `itemloom`，匹配其配置来源查询；配置可继续写 `source: ItemLoom` | 可选依赖隔离；CE 没有公开注销入口，停用后留下已释放服务引用的空来源 |

SX 更新指纹覆盖字段类型、配置内容和相关保护设置。既有 `sx_hash` 物品按旧数据入口接入更新流程，保留锁值、数量及受保护组件的缺失状态。

## 来源与交付

2.6.0 的重构覆盖全部自有业务实现。公开接口和最小事件/数据适配器按具体调用契约保留；已署名依赖单独记录来源、版本、哈希与修改。配置词汇、脚本别名和持久化数据键作为兼容契约保留。构建不包含 NI/SX 插件类、被排除的 ItemBridge 提供者或旧动作 JS 资源。

[来源清单](provenance/README.md)记录逐文件决定及规范化哈希；构建锁定运行依赖，成品检查校验实际许可证和声明内容，并拒绝重复 ZIP 条目。配置普查工具只读取配置和脚本文本，不再要求或扫描 NI 实现源码。公开仓库不包含私有配置、服务器素材或本机验证输出。

GPL-3.0、上游署名、Git 历史和历史 Releases 保留。工作者使用行为契约、允许的相邻 API 和测试，整合者接触过旧源码。工程重写与行为对照不构成历史独立创作、法律 clean-room 或零风险认证。

## 验证与发布状态

2.10.1 完整构建通过：378 项单元测试中 375 项通过、3 项因缺少外部参考输入而跳过，0 失败或错误；未变化模块使用 Gradle 缓存。Paper 26.2 build 123 的网络管线探针通过 106 项显示断言及 65 项显示证明断言，覆盖同连接超时恢复、等待主线程期间的原包兜底、旧任务不重放与显式停止不复活。

独立装备比较探针通过 25 项断言，安装 PlaceholderAPI 2.12.3 与 CraftEngine 26.9.1，包含实际 ExternalSourceProcessor 对混合大小写 `source: ItemLoom` 的解析、物品生成及身份读取。损坏配置产生预期诊断、取消 reload 并保留原字节与旧设置。未安装 CraftEngine 的启动路径也已验证。生产来源清单及实际 JAR 审查是发布准备的必需步骤；远端发布与服务器安装状态以对应交付记录为准。

本版本未验证真人客户端、资源包字形、完整 CE 配方组合或多人负载；合成玩家及网络管线探针不替代这些检查。

### 历史验证

以下按版本保留，均不计作 2.10.1 本轮新执行的验证。

2.8.0 完整构建通过，372 项单元测试中 369 项通过、3 项缺外部参考输入而跳过，无失败。Paper 26.2 build 123 的独立沙箱通过 24 项装备比较断言，含实际 PlaceholderAPI 2.12.3 与 CraftEngine 26.9.1 来源 API；不安装可选依赖也能启动。实际 NI 配置副本加载 653 件并全部生成，无生成失败；副本内两处未展开 tooltip_style 与一处未知 test 节点有诊断，未修改输入配置。探针故意损坏比较配置并验证 reload 取消、字节不变与旧设置继续可用，随后恢复原字节。

本轮未验证真实客户端显示、资源包字形、CE 配方组合或多人负载；这些不由合成玩家探针代替。发布和部署由统一收尾执行，当前构建结果不等同远端或生产验证。

2.7.0 增加重建接口。完整构建通过，单元测试 364 项（核心 25、NI 兼容 115、SX 兼容 121、Paper 103），361 项通过，3 项因未提供外部参考 JAR 或真实配置输入而跳过，无失败；新增 18 项覆盖覆盖合并、身份拒绝、PDC 保留与钳制规则。隔离沙箱（Paper 26.2 build 123，NI 配置副本加载 653 个物品）通过合成控制台探针运行 25 项检查：覆盖等级后仅该行 Lore 变化，数量、NI 耐久、附魔、指定 PDC 与整体 PDC 保留，未指定 PDC 不复制，事件触发，非 ItemLoom、未知 ID、空物品与非法参数均返回失败且原物品不变，日志无 ERROR 或异常。未运行 SX、外部提供者与原版耐久伤害的重建验证，未做真实客户端或负载验证。

2.6.1 为文档更新版，完整构建通过；343 项测试通过，3 项因未提供外部参考 JAR 或真实配置输入而跳过，无失败。未变化输入使用 Gradle 缓存。33 个本地文档链接、261 个生产输入及成品审查通过；对比已发布的 2.6.0，JAR 仅版本描述变化，全部 2,107 个 class 字节一致。本轮未启动验证服务器，也未重复执行运行探针、真实客户端或负载验证。

以下为 2.6.0 的历史验证记录：最终成品通过 346 项单元／参考测试，无失败或跳过。隔离 Paper 26.2 build 123 环境通过 38 组常规运行检查、8 组 NI 参考对照，以及 7 组实际 CraftEngine、MythicMobs、PlaceholderAPI 和 Vault 联动检查；与 2.5.0 的 1,739 项运行观察一致。未变化输入使用 Gradle 缓存。

公开 API／核心类型的 109 项声明和脚本兼容层的 1,282 项既有声明保持兼容；72 个明确调用方的 JVM 链接检查未发现问题。来源清单覆盖 261 个生产输入，实际成品的许可证、署名、类引用和 7 类损坏产物拒绝检查通过。已署名依赖的 1,737 个 class 与基线一致，复用对应来源证据。

上述检查包含合成玩家、事件和网络管线，不代表真实客户端显示或多人负载验证，也不覆盖任意第三方扩展。历史成品见 [2.6.0 正式版](https://github.com/Usasi103/ItemLoom/releases/tag/v2.6.0)。发布附件仅包含插件 JAR 和 SHA256SUMS.txt。

## 待办

- [已完成] 按覆盖节点重建已有物品的公开接口（2.7.0）：NI 路径已在沙箱运行验证；调用方的接入由调用方自身完成，不在本仓库内。
- [待补齐] 重建的 SX、外部提供者与原版耐久伤害路径的运行验证。
- [已完成] 全部自有业务实现重构，逐文件检查并冻结来源清单；按实际契约保留最小公开适配器和已署名依赖。
- [已完成] 以 2.5.0 为基线完成配置、脚本、物品数据、公开 API 和最终成品验证，交付正式 2.6.0。
- [已完成] 旧数字材质改用固定 Paper 观察表；历史全量对照和微基准见 2.3.0 更新记录。
- [已完成] 定位 Sparrow 内嵌 SnakeYAML fork 源码并核对全部运行时类，补齐来源；复现方法见来源记录。
- [已实现，继续验证] NI 配置、节点、动作、编辑器和管理器；扩大旧脚本及外部事件覆盖。
- [已实现，继续验证] SX 4.5.11 内置配置；维护已知差异，不承诺第三方生成器兼容。
- [已实现，继续验证] 掉落、维护、余量交付、占位符缓存和显示；补充真实客户端、重启及压力场景。
- [待补齐] ItemsAdder、Oraxen、MagicGem 等提供者完整运行检查、真实跨服连接及第三方菜单。
- [待补齐] YAML 日期/二进制值、重复 ID、缺失继承等边缘行为和旧 `isNiItem(false)` 延迟读取契约的专项覆盖。
- [待评估] 保留逐 tick 契约的维护索引及整服显示调度预算。
- [待评估] 时间/UUID/纯 Java 条件便利节点、多语言和管理诊断。
- [不在范围] 旧 NI/SX 命令和权限、任意旧 Java 二进制链接、SX 第三方生成器及原 SX 库存自动迁移；其他产品私有数据迁移在插件外处理。

## Loot beam ownership

The ItemLoom entry point owns beam configuration, language overlay, preference database, listeners, commands, deferred CraftEngine detection and shutdown. The compatibility namespace remains `online.toraka.lootbeam`; internal startup/configuration helpers live under `dev.itemloom.paper.beam`. Ambience no longer opens this database or registers beam listeners. Cached reflective CraftEngine calls are initialized through its plugin classloader only when enabled. Preference retries stop before shutdown drains the shared writer. Keystone DataSources is pinned unchanged from the vendored revision; HikariCP is relocated and Paper supplies the SQLite driver and SLF4J API.
