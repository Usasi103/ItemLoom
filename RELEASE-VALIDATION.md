# ItemLoom 2.11.1 发布验证记录

- **版本**：`2.11.1`
- **日期**：`2026-12-19`
- **目标平台**：Paper 26.2 (`26.2.build.123-stable`) / Java 25（`:core`、`:compat-ni`、`:compat-sx` 编译字节码版本 Java 21，`:paper26` Java 25）

## 1 构建与测试

命令：`.\gradlew.bat check build :paper26:probeJar --no-daemon`

| 模块 | 总数 | 通过 | 跳过 | 失败/错误 | 备注 |
| --- | ---: | ---: | ---: | ---: | --- |
| `:core` | 33 | 33 | 0 | 0 | 纯 Java 21 核心逻辑、重建规则与对比计算 |
| `:compat-ni` | 115 | 112 | 3 | 0 | 3 项可选外部 NI 参考对照测试因未提供参考 JAR 跳过 |
| `:compat-sx` | 122 | 122 | 0 | 0 | 新增 `SxScriptBoundaryTest` 并发脚本调用同步测试 |
| `:paper26` | 110 | 110 | 0 | 0 | 含 `BoundItemMailboxTest`、LootBeam SQLite 与 NBT 回归 |
| **合计** | **380** | **377** | **3** | **0** | `sourceFormatCheck` 全模块通过 |

## 2 产物、契约与合规审计

| 检查项 | 结果 |
| --- | --- |
| `dist/ItemLoom-2.11.1.jar` | 4,161,435 bytes，1,856 个 class，SHA-256 `42155dee82a1669d2c646ed3aece30ef1716e3a6fb6e22dd004072fe1b55338c` |
| `dist/ItemLoom-2.11.1-api.jar`（本地下游构建产物） | 43,491 bytes，SHA-256 `ec5c4a4e9b33cbf1d8bf2d25e65b0ab9d8f8a3e2f53971bfc37ee88638f91235`（与 2.11.0 逐字节一致） |
| `tools/verify_source_review.py` | 269 项生产输入 0 问题 |
| `tools/verify_artifact.py` | `passed: true`，0 违规 |
| `tools/verify_release_guards.py` | 7 项负向篡改检查全部拒绝通过 |
| `rules_check.py --projects ItemLoom` | `PASS`（`new=0, fixed=1`，移除 `CraftEngineSource` 热路径 `Method.invoke`） |
| `api_contract_check.py`（对比 2.11.0，覆盖全部服务器插件） | `0 problem(s)` |

## 3 隔离 Paper 26.2 + CraftEngine 26.9.1 运行验证

在隔离沙盒（Paper `26.2-123` / Java 25，安装 `CraftEngine 26.9.1`、`PlaceholderAPI 2.12.3`、`ItemLoom 2.11.1`、`ItemLoomProbe 1.0.0`，加载真实 680 件 ItemLoom 配置副本与 `mineral_pack_v1` / `toranca_pack` 真实配方副本，`delay-configuration-load: true`）执行验证：

- **开服异步配方加载**：CraftEngine 加载 272 条配方（含全部 108 条原报错 `external: ItemLoom` 配方）耗时 149.78 ms，0 条 `Failed to build item ... from plugin 'itemloom'` 警告，无死锁，正常 `Done`。
- **`ilprobe equipment-comparison`**：`passed: true`，30/30 项检查通过，包括主线程阻塞 `.join()` 下的异步 `ExternalSourceProcessor` 构建、异步 `ItemSource.id()` 识别、异步缺失 ID 返回 `null`，以及主线程触发 / 异步跳过同步 `ItemGenerateEvent` 校验。
- **运行期 `/ce reload recipe`**：重载全部 272 条配方完成（394 ms async / 1 ms sync），0 警告、0 异常，正常停服（`exit=0`）。

## 4 未验证边界

- 本版未执行真人客户端连接测试、资源包字形渲染或多人并发压力测试。
- 生产目标服 `test_server` 在本次替换前处于已停止状态，已完成同字节 JAR 安装，尚未启动该实例。
