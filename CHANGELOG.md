# 更新日志

## [2.11.1] - 2026-12-19

- 修复 CraftEngine 26.9.1 在异步工作线程（`craft-engine-common-worker-*`）加载或重载配方模板时调用 `itemloom` 外部物品源抛出 `IllegalStateException: ItemLoom requires the primary server thread` 的问题。
- 为 `ItemsService`、`ItemDefinitions`、`NiCatalog` 与 `SxCatalog` 新增线程安全的只读快照构建路径（`createForExternalSource` / `createDetached` / `generateDetached`）：主线程调用继续走完整生成流程（`ItemGenerateEvent`、`post-generate`、装备对比与第三方 `ItemProvider`）；异步调用直接读取已发布的不可变快照，跳过同步事件与副作用动作，避免开服 `CraftEngine.runDelayTasks` 主线程阻塞等待时发生死锁，并消除每次构建复制全量 ID 集合的额外分配。
- `CraftEngineSource` 的 `id()` 改走 `ItemStateCodec.readId` 只读识别（不再强检主线程、零 rolls Map 分配），并将热路径反射调用升级为初始化期缓存的 `MethodHandle`；补齐 `FormatRuntimeLoader.Candidate.closed` / `SxCatalog.active` 的 `volatile` 可见性与 `SxScripts` 并发调用同步保护。
- 新增 `SxScriptBoundaryTest` 并发脚本调用单元测试，并在 `ComparisonProbe` 中补充主线程阻塞等待下的 CraftEngine 异步 `ExternalSourceProcessor` 构建、异步 `id()` 识别与同步事件跳过断言。

## [2.11.0] - 2026-12-11

- 升级至 Keystone 0.4.0（libs/keystone-0.4.0.jar），移除本地 vendor/keystone 副本与全部 sparrow-yaml / SnakeYAML fork 依赖及仓库引用。
- 新增 dev.itemloom.api.BoundItemMailbox SPI 并通过 Bukkit ServicesManager 解耦灵魂绑定归还邮箱，移除对 Malkuth 的反向反射（MalkuthMailbox），新增本地下游构建产物 dist/ItemLoom-2.11.0-api.jar。
- 将 2,301 行 LegacyNbt 拆分为 5 个协同类（均 <= 710 行），保持公开嵌套类型签名不变；消除 ItemPackets 发包热路径中的 3 处 Stream 临时分配。
- 清理全部不合规的 catch (Throwable) 与 printStackTrace()，修复 ItemLoomPlugin 重载反馈与 README.md 中的中文乱码，统一源码英文注释与格式化检查（gradle/source-quality.gradle）。
- 补齐标准文档（DESIGN.md、TODO.md、RELEASE-VALIDATION.md），迁移并移除 IMPLEMENTATION.md。

## [2.10.1] - 2026-10-22

- Register the CraftEngine item source under lowercase `itemloom`, matching CraftEngine's configuration lookup. Mixed-case `source: ItemLoom` configurations now resolve through the actual external-source processor.
- Recover display rendering on the same connection after a 250 ms timeout: drain original packets in order, wait one second and a main-thread acknowledgement, then resync inventory. Cancelled render work is never replayed; explicit shutdown cancels recovery and inbound proof checks remain active.
- Extend the Paper packet probe with timeout recovery and explicit-stop checks, and exercise CraftEngine's configured external-source processor rather than only the direct registry API.

## [2.10.0] - 2026-10-20

- Host Soulbind binding, ownership protection, container/pickup protection and wrong-owner returns in ItemLoom.
- Preserve legacy Soulbind/Malkuth configuration, language files and torakasoulbind:owner / owner_name PDC data; return journals use stable Malkuth mailbox delivery IDs.
- Keep LootBeam/Ambience integration from 2.9.0 unchanged.

## [2.9.0] - 2026-10-19

- Merge LootBeam into ItemLoom, retaining command aliases, permissions, legacy configuration/language/database paths, player preference reflection contracts and the `lootbeam:beam` marker.
- Preserve per-item beams, distance visibility, rarity matching, optional drop chimes and read-only defaults after failed database reads. CraftEngine remains optional and its API is isolated behind cached reflection.
- Move startup and reload helpers into ItemLoom, preserve transactional reloads, reject malformed tier fields, use parsed scalar values consistently, clamp large enchantment bonuses safely and stop preference retries before shutdown.
- Keep public default configuration generic. Existing server data and CraftEngine beam assets stay in place; server artwork and custom rules are excluded from the public JAR.
- Include the unchanged Keystone database helper and pinned, relocated HikariCP with source provenance and license text.

## 2.8.0 — 2026-10-14

- 并入通用装备对比：数值差、已装备标记、Division 式品相条差段；部位、属性映射、输出文本、字体/图片 ID 与扫描间隔独立配置。不包含服务器配置、素材或专用迁移工具。
- 原生 `%itemloom_*%` 占位符继续兼容 `%gearcompare_*%`；读取原生 `itemloom:slot|uid|stats` 并回退 GearCompare PDC。属性文本同时支持旧 `key=value;...` 与规范键 JSON，部位可含下划线。
- 公开 `EquipmentProvider` 与 `ComparisonStatProvider`：当前装备、有效性、属性值及原始基础来源由调用方提供；owner 停用或关闭句柄时清理。完整候选将同类固定/百分比词条按查看者基础值合成总贡献；缺完整上下文保留原单条比较。
- 生成结束后立即发布最终候选，首次读取不再等待下一 tick；不重复 roll 或事件。候选缓存有界，异步请求只读不可变快照；创造模式不强制整包库存重发，避免覆盖客户端光标。
- 通过 CraftEngine 26.9.1 公开 `registerItemSource` 注册原生 ItemLoom 来源，支持 build、id 与缺失 ID；可选依赖隔离，无 CraftEngine 也可启动。
- 保留 2.7.0 的公开重建接口与现有状态保留规则，清理相关未使用 import，维护来源审查与配置/接口文档。
- 验证：372 项单元测试，369 项通过、3 项缺外部参考输入而跳过，无失败。隔离 Paper 26.2 build 123 沙箱通过 24 项比较断言（含实际 PAPI 与 CE API），实际 NI 配置副本加载/生成 653 件，无生成失败。配置副本的两处未展开 tooltip_style 与一处未知 test 节点仍有诊断；坏配置探针故意产生的错误已原字节恢复。
- 未验证：真实客户端 Tooltip、字形素材、CE 配方组合与多人负载。生成事件尚未完成时提前自行发包、未登记且不在库存/GUI 的外部候选仍可能只显示单条比较。GitHub 发布与生产部署由统一收尾执行。

## 2.7.0 — 2026-10-14

- 新增公开接口 `ItemLoom.rebuild(item, viewer, overrides, keepPdcKeys)`，按覆盖的节点值重建已有物品，返回 `ItemRebuildResult`（成功时为新物品，失败时给出状态与原因）。原物品在成功和失败时都不被修改；配置错误、非 ItemLoom 物品、未知物品 ID 与生成失败都以结果返回，不抛出异常。接口须在服务器主线程调用。
- 重建保留数量、NI 自定义耐久与充能（按新定义的上限钳制，新定义无上限时丢弃）、原版耐久伤害、附魔与存储附魔集合，以及配置的 `options.update.protect` / `protect-components` 列表（不受 update 开关限制）。调用方可通过 `keepPdcKeys` 指定要保留的 PDC 键，`ItemLoom.KEEP_ALL_PDC` 保留整个 PDC。
- 重建仍通过物品定义生成，`ItemGenerateEvent` 照常触发，监听器可在保留规则之前修改 Lore 等内容；保留的状态随后恢复。`identify` 沿用原有实现，返回物品的 ID 与当前节点值。
- SX 物品使用同一接口；SX 的 `ProtectNBT` 按更新路径的规则恢复。外部提供者物品不支持重建，返回 `UNSUPPORTED_FORMAT`。
- 来源清单更新为 2.7.0 对应的 264 个生产输入，新增接口与规则文件均已逐文件记录。开始本版时工程工作树没有未提交改动，因此没有需要保留的遗留改动。
- 测试：核心模块新增 6 项、运行模块新增 12 项纯规则测试，全部通过；完整构建的单元测试为 364 项（361 项通过，3 项因未提供外部参考 JAR 或真实配置输入而跳过，无失败）。
- 运行验证：在隔离 Paper 26.2 build 123 沙箱中，使用 NI 配置副本加载 653 个物品，并通过合成控制台探针完成 25 项检查：覆盖等级后仅该行 Lore 变化、数量、耐久、附魔、指定 PDC 与未指定 PDC、事件触发、非 ItemLoom 与未知 ID 的失败及原物品不变。日志无 ERROR 或异常。
- 未覆盖：真实客户端显示、多人负载；SX 物品与外部提供者物品的重建路径；原版耐久伤害（无自定义耐久的物品）的保留路径；任意第三方插件在重建期间修改物品的行为。这些路径已在代码中实现，但本版未单独运行验证。

## 2.6.1 — 2026-10-12

- 重写中英文 README，以插件用途、主要功能、安装示例、管理命令、已有配置和插件联动组织入门内容；两种语言保留独立介绍与互相链接。
- 将重构历史和实现细节留在对应文档中，补齐使用、构建、架构、更新日志和来源记录的入口；核对命令参数、配置路径、依赖和兼容范围。
- 修正使用说明的过时适用版本，区分当前文档版本与 2.6.0 的运行验证记录。插件功能、公开 API、配置与物品数据契约保持不变。
- 完整构建通过，343 项测试通过，3 项因未提供外部参考 JAR 或真实配置输入而跳过，无失败；未变化输入使用 Gradle 缓存。33 个本地文档链接、261 个生产输入及成品审查通过；与 2.6.0 相比，成品仅版本描述变化，全部 2,107 个 class 字节一致。本轮未启动验证服务器。

## 2.6.0 — 2026-10-12

- 全面重构自有实现，覆盖配置读取、生成、脚本、动作、NBT、保存、维护、掉落、显示、命令及插件联动。按职责组合运行服务，NI／SX 原配置仍直接读取，无需转换；保留 2.5.0 公开 API、已有物品数据及已支持行为。
- 按行为契约重建异步动作、版本发布和数据提交边界，清理被替换的实现与重复调度路径。生成缓存只复用外观计划，继续逐次计算节点、随机值、有效期和外部物品，并隔离可变组件。
- 保留必要的脚本名称、配置词汇、数据键和最小公开适配器；逐文件说明保留、替代及依赖用途。来源清单覆盖 216 份生产 Java 源码和 45 个构建、资源与法律输入。
- 配置普查改为只读配置和脚本文本；加强成品许可证、署名、描述文件和重复 ZIP 条目校验，加入损坏产物拒绝检查。依赖版本与来源保持锁定，保留 GPL-3.0、准确署名、Git 历史和历史 Releases。
- 346 项单元／参考测试通过，无失败或跳过；同一成品通过 38 组常规运行检查、8 组 NI 参考对照及 7 组实际 CraftEngine／MythicMobs／PAPI／Vault 联动检查。与 2.5.0 的 1,739 项运行观察一致，公开 API 和脚本兼容声明检查通过，72 个调用方未发现新增链接问题。
- 更新探针对重构后内部结构的接入，补齐合成库存对象和可变组件隔离检查；测试 JAR 不进入发布附件。所有运行检查均在隔离 Paper 环境执行，未做真实客户端或多人负载验证。
- 本轮不部署现有服务器。工程重构及行为验证不构成法律上的 clean-room 或零风险认证。

## 2.5.0 — 2026-10-10

- 按行为契约替换复查确认的五个早期适配方法：状态保留、耐久条换算、NBT Compound/List 比较和物品比较。删除原方法主体，保留所需签名、数据键与结果语义。
- 重写动作上下文、动作/值语法分派及字符串/正则节点；采用显式共享状态、类型化语法和请求记录，保留按需脚本初始化、克隆共享规则及嵌套调度边界。
- 替换 SX 标量/锁定值解码和物品字段生成流程；保留字段展开次序、药水/UUID 转换、组件/NBT 优先级，以及外部物品底稿未覆盖的数据。
- 清理旧分派、转换辅助与字段生成主体，更新逐文件来源清单和中英文介绍。修正此前部分保留结论，明确整合者接触过旧源码；继续保留 GPL、真实历史与上游署名。
- 构建通过 331 项单元/参考测试（新增 56 项），无失败或跳过；未变化输入使用 Gradle 缓存。同一探针对照 2.4.0 与新版的 1,739 个运行结果，全部一致；另有 13 组、1,007 项关联运行检查通过。
- 改进开发探针的结果写入错误报告，并以 UTF-16 编码单元保存字符串边界结果；探针不进入发布 JAR。本轮不部署服务器，不将正确性验证描述为性能或法律零风险证明。

## 2.4.0 — 2026-10-10

- 定位 Sparrow 内嵌 SnakeYAML 分支的精确公开源码，固定 Catnies 提交与源码归档 SHA-256，关闭此前“修改源码未定位”的具体缺口。
- 从 136 份主源码重建，223 个运行时类全部通过源码/原二进制/成品比对；210 个重建类字节相同，13 个仅在源码/行号/局部变量调试元数据归一化后相同。保留反射可见的方法参数；被排除的模块描述符单独说明，不宣称整个 JAR 字节复现。
- 增加可复现的哈希、源码编译及重定位 class 比对工具；补充 SnakeYAML、Google GData 与 Catnies 署名，扩展许可和来源漂移检查。
- 保留已验证的 Sparrow/YAML 实现和所有配置行为。最终 JAR 的全部 class 与 2.3.0 相同；更新来源说明并清理现行文档中过时的源码缺口和版本描述。
- 构建通过 275 项单元/参考测试，无失败或跳过；未变化输入使用 Gradle 缓存。本轮未重启验证服务器、部署、执行真实客户端或负载测试。
- 保留 GPL、NI/SX 历史来源和既有 Releases；此版本不构成零版权风险或法律 clean-room 认证。

## 2.3.0 — 2026-10-10

- 将 SX 旧数字/旧名称材质转换改为只读的 Paper 26.2 映射表，移除运行时 CraftLegacy/DFU 初始化、可变转换缓存及逐次正则编译；保持现代名称优先、数据值与耐久后缀语义。
- 在相同 Paper 26.2 build 123、Java 25、1 GB 堆环境各测三次新进程：首次转换由 10.47–11.27 秒降到最终 JAR 的 5.48–6.74 毫秒，热态旧材质调用中位数由约 2.50 微秒降到 0.53 微秒；微基准不等于整服 TPS 或多人负载结论。
- 对照全部 118,528 种旧材质数据组合、463 个旧名称和语法边界，共 119,009 条运行断言一致。
- 补齐此前产物缺少的 Nashorn、ASM、Sparrow 与内嵌组件的完整许可证/署名，记录精确依赖二进制和来源 URL；明确保留 SnakeYAML fork 的修改源码尚未定位这一缺口。
- 来源清单扩展到生产资源、构建输入、法律文本和发布工具；打包锁定运行依赖哈希，拒绝未知本地依赖，校验成品许可证和材质映射内容。
- 保留 GPL、NI/SX 历史来源署名与已支持的配置/脚本入口；本轮未发现新的实质 NI/SX 复制证据，不宣称零版权风险。

- 最终构建通过 275 项单元/参考测试、9 组/779 项集成断言与上述全量材质对照，API 检查 0 个问题；未部署现有服务器，未做真实客户端或多人负载测试。

## 2.2.0 — 2026-10-10

- 审查 137 个原有自有生产 Java 文件，记录保留理由；最终生产源码清单包含逐文件决定和规范化 SHA-256，发布前检查覆盖与哈希。
- 按行为契约重写 NI 集合节点、百分号占位符、转义 NBT 路径、字面文本编辑、库存需求和展示模板，以及 SX 算式与脚本调用边界。保留支持范围内的配置原文和脚本入口。
- 重写展示凭据、耐久、掉落几何和触发/消耗决策；在回调之间检查物理来源、身份、会话和配置版本，保留余量交付边界。
- 展示排队、事件回调和回传证据隔离可变 NBT、文本及已审查组件；补充 26.2 硫方块嵌套物品检查。修正空槽位快照与复杂文本的复制边界。
- 构建时剔除 ItemBridge 的 NI/SX 提供者及原发现类，使用明确署名的发现定制；成品审查不再允许 NI/SX JVM 类型链接例外。
- 保留 GPL、上游署名、Git 历史与历史 Release；工程重写不构成法律上的 clean-room 或无风险保证。发布仍只含插件 JAR 与校验和。
- 完整构建统计 275 项单元/参考测试与 29 组、2154 项运行断言通过；检查范围内的 API 问题为 0。未部署现有服务器，未做真实客户端或多人负载测试；首次转换 SX 数字材质的 Paper 兼容初始化仍有卡顿开销。

## 2.1.0 — 2026-10-10

- 内嵌 MIT 许可的 ItemBridge 1.0.32；NI `material` / `static.material` 与 SX `ID` 支持 `itembridge:<provider>:<id>` 完整物品底稿。
- 每次向提供者重新生成并克隆，保留未覆盖的组件、PDC、NBT 和数量；配置明确字段覆盖，物品身份交由 ItemLoom 管理。检查提供者可用性并拒绝 NI/SX 回调来源。
- 删除来自 NI 的动作辅助 JS 资源，使用独立 Java 实现与作用域函数绑定；按行为契约替换算式分词、渐变、嵌套 NBT 编辑、名称/Lore 正则编辑、物品包抽样及 SX 分支/时间解析。
- 统一外部物品查询到 ItemBridge，删除重复的提供者反射实现；保留已支持的旧脚本别名和确定的回退顺序。
- 补充完整底稿、玩家隔离、覆盖与更新、失败路径及脚本行为验证；保留来源记录、GPL 和依赖许可。发布仅含 JAR 与校验和。
- 最终构建通过 169 项单元/参考测试及 18 组、1437 项运行断言；验证 NI 参考行为和不安装 NI/SX 的 CE/MM 环境。本轮未部署现有服务器，未进行真实客户端或多人负载测试。

## 2.0.0 — 2026-10-10

- 采用 ItemLoom 名称并建立独立公开源码仓库；插件入口、JAR、日志、命令、权限、API 包与物品身份统一使用新名称。
- 根命令为 `/itemloom`，别名 `/il`，管理权限为 `itemloom.admin`；Java 服务接口为 `dev.itemloom.api.ItemLoom`，物品身份为 `itemloom:items`。
- 保留已实现的 NI/SX 配置前端、普通脚本、动作、物品包、战利品袋、PAPI 和 MythicMobs 接入。MM 原生掉落类型改为 `itemloom`。
- 这是命名空间与 Java API 的重大版本变更。外部 API 调用方需要重新编译；此前独立版本的配置目录和已生成物品须在插件外迁移，主插件不自动猜测或接管其他产品的私有标识。
- 重写中英文 README，补充独立构建说明，整理使用说明和当前待办；公开树只包含通用源码、示例及合成测试夹具。
- 将实际使用的 Keystone 0.3.6 源码子集作为可构建输入随源码提供，PlaceholderAPI 改用公开 Maven 依赖；保留 GPL 和第三方来源署名。
- 发布附件保持插件 JAR 与 `SHA256SUMS.txt`，不附带服务器素材、部署配置、专用迁移工具或验证归档。

## 1.1.0 — 2026-10-09

以下为公开仓库建立前的功能演进记录，不表示本仓库存在对应的旧版本标签。

- 新增 SX-Item 4.5.11 内置配置前端，直接读取 `Item/`、`RandomString/`、`Scripts/` 与 `Config.yml`，无需安装 SX 插件。
- 支持 Default/Import、现代及旧式材质输入、物品字段、NBT/组件、权重与锁定随机、嵌套表达式、JS/PAPI、Update 与 ProtectNBT。
- NI/SX 配置共同验证和发布；冲突、非法配置、别名循环或脚本加载失败保留当前目录。静态 SX 配方在准备阶段验证，未启用更新时不增加库存扫描。
- 管理命令、Java API 和 MM 原生掉落可生成 SX 定义。修正参考实现的部分别名、负数 max 和药水选择缺陷，适配现代 UUID 编码。

## 1.0.1 — 2026-10-09

- 发布附件精简为插件与 SHA256 校验文件。
- 源码示例改用普通材质；将部署素材和专用迁移内容与通用插件工程分离。
- 增加发布准备工具及源码/JAR 内容检查。

## 1.0.0 — 2026-10-09

- 建立 Java + NMS / Paper 26.2 的独立物品核心、NI 配置前端、状态协议、管理命令与 Java API。
- 接入节点、主要脚本适配、动作与调度、物品事件、编辑/刷新、耐久、充能、到期与自动维护。
- 接入物品包、掉落归属与隐藏、NI 占位符的异步缓存读取，以及可选网络展示和回传保护。
- 增加 MythicMobs 原生物品掉落与装备、独立 provider、搜索/检查/保存/批量给物和可选使用限制。
- 增加战利品袋，可引用物品包、MM 物品表或共享/专属权重列表；先生成奖励，确认来源并扣袋后交付。
- 优化重复物品/物品包解析、按需脚本初始化、只读身份查询、显示比较快照和 MM 表绑定；增加袋子工作预算与奖励限额。
- 保留配置兼容、真实客户端、剩余第三方联动与完整负载测试的后续验收工作。
