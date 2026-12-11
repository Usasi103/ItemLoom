# ItemLoom 2.11.0 发布验证记录

- **版本**：`2.11.0`
- **日期**：`2026-12-11`
- **目标平台**：Paper 26.2 (`26.2.build.123-stable`) / Java 25（`:core`、`:compat-ni`、`:compat-sx` 编译字节码版本 Java 21，`:paper26` Java 25）

## 1 构建与测试

命令：`.\gradlew.bat formatSources build --no-daemon`

| 模块 | 总数 | 通过 | 跳过 | 失败/错误 | 备注 |
| --- | ---: | ---: | ---: | ---: | --- |
| `:core` | 33 | 33 | 0 | 0 | 纯 Java 21 核心逻辑、重建规则与对比计算 |
| `:compat-ni` | 115 | 112 | 3 | 0 | 3 项可选外部 NI 参考对照测试因未提供参考 JAR 跳过 |
| `:compat-sx` | 121 | 121 | 0 | 0 | SX 配置、随机表达式与边界测试 |
| `:paper26` | 110 | 110 | 0 | 0 | 含新增 `BoundItemMailboxTest`、LootBeam SQLite 与 NBT 拆分回归 |
| **合计** | **379** | **376** | **3** | **0** | `sourceFormatCheck` 全模块通过 |

## 2 产物与合规审计

| 检查项 | 结果 |
| --- | --- |
| `dist/ItemLoom-2.11.0.jar` | 4,159,819 bytes，1,856 个 class，SHA-256 `5214d384fbab9cc967b0fdb2a0997346fe7c5ee7241dbcf963a902edc146aabe` |
| `dist/ItemLoom-2.11.0-api.jar`（本地下游构建产物） | 43,491 bytes，35 个 class（含 `BoundItemMailbox`），SHA-256 `ec5c4a4e9b33cbf1d8bf2d25e65b0ab9d8f8a3e2f53971bfc37ee88638f91235` |
| `tools/verify_source_review.py` | 269 项生产输入 0 问题 |
| `tools/verify_artifact.py` | `passed: true`，0 违规（无 `sparrow-yaml`、无 Kotlin/TabooLib、无未重定位 Keystone/ItemBridge、无重复条目、许可证与声明内容逐字节一致） |
| `tools/verify_release_guards.py` | 7 项负向篡改检查全部拒绝通过 |
| 静态合规扫描 | 0 个 > 800 行源码文件（最大 709 行）、0 处不合规 `catch (Throwable)`、0 处 `printStackTrace()`、0 处热路径流式分配、0 处对 `Malkuth` 的反射 |

## 3 未验证边界

- 本版未执行真人客户端连接测试、资源包字形渲染、CraftEngine 配方全组合或多人并发压力测试；本轮未重复启动离线 Paper 探针服务器，既有 Paper 26.2 探针记录见历史变更。
- `test_server` 停机安装与实机加载检查安排在 Wave 1 全部四个插件发布完成后统一执行。
