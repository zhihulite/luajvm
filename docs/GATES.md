# LuaJVM 项目门禁

## 怎么跑

测试代码与被测代码同模块（`luajvm-core/src/test`），全部是纯 JVM 用例，在桌面 JVM 上执行；
碰真实 Android API 的行为由宿主在自己的工程里验证。

```bash
./gradlew :luajvm-core:runCoreTests       # 纯 JVM 全量，check 挂的是它
./gradlew :luajvm-core:officialTests       # 单项
```

`runCoreTests` 依赖本机 `build/lua55-debug/lua55-debug-5.5.1.exe`（不随仓库分发）。缺失时
`lua55DebugTests` 直接报错退出、`runCoreTests` 就地终止，其后的门禁根本不跑 ——
别把后面的任务没跑读成通过。

## 当前门禁

| 层级 | 入口 | 通过条件 |
|---|---|---|
| 官方 Lua 测试 | `:luajvm-core:officialTests` | 配置的官方测试文件全部退出码 0；完整入口末尾为 `final OK !!!` |
| 内部 Lua 特性测试 | `:luajvm-core:luajvmTests` | 单进程执行 `luajvm_tests/run.lua`，依次 `dofile` 各用例文件，进程退出码须为 0 |
| LuaJava 互操作 | `:luajvm-core:bindFastPathTests`、`coercionScoreTests`、`loaderCacheTests` | 覆盖跨状态构造、方法及集合返回值、装箱数值、可变参数、类加载器缓存与可变表重新评分 |
| 状态与协程 | `:luajvm-core:globalsRetentionTests`、`concurrencyTests`、`coroThreadLeakTests`、`coroThreadLeakPlatformTests` | 登记表单遍清理弱引用，关闭后拒绝排队回调，宿主中断时虚拟线程和平台线程均完成 resume 交接并保留中断标记 |
| Java API 合约测试 | `:luajvm-core:javaApiTests` | 公共 Java API 合约进程退出码 0；含 userdata 的 Class 判型三件套一致性（`isuserdata(Class)`/`touserdata(Class)`/`optuserdata(Class,d)` 同判据） |
| chunk dump/load | `:luajvm-core:chunkTests` | 覆盖内存流、Lua 5.5 签名、批量预编译和 vanilla 完整及 strip 字节摘要。编译失败时清理旧字节码，`--keep-going` 继续编译其余文件，含以 `.lua` 结尾的子目录中的源码 |
| Continuation 启用条件 | `:luajvm-core:contSupportOffTests`、`contSupportNoExportTests`、`contSupportOnTests` | 三个独立 JVM 分别断言开关、模块导出和实际支持状态。仅开关与导出齐备时启用，三态及线程泄漏测试独立于全局 `-Pcont` |
| Continuation 协程语义 | `:luajvm-core:contModeTests` | yield/resume、嵌套协程、错误传播、挂起态 Continuation 可被 GC 回收、状态机转移。用例在模式未启用时打印 SKIP 并返回 0，故任务捕获输出、见 SKIP 即 FAIL |
| Java 方法包装按需构建 | `:luajvm-core:methodGroupCacheTests` | 构造后只缓存 `new`；实际方法名按需加入；缺失键不写 `methodMap`，负缓存有上限；构造器、重载与返回值语义正常 |
| 短串驻留可回收 | `:luajvm-core:internPressureTests` | 限堆下生成大量互异短串再压到 OOM，purge 后计数须回落（判据取 `SoftReference` 的「抛 OOM 前必被清除」保证） |
| 类初始化顺序 | `:luajvm-core:classInitOrderTests` | 以 `LuaString.newStr` 作为首个 luajvm 调用不得 NPE，且 clinit 重入期 intern 的串身份须与后续一致 |
| C 行为对照 | `lua55-debug run.lua` | debug 版输出成功；禁止使用 release Lua |
| Java 行为对照 | `luajvm RunLuaFile run.lua` | 与 C 输出和退出状态一致，末尾为 `final OK !!!` |
| Android 制品 API 面 | `:luajvm-core-android:sniffArtifact`（挂在发布路径，出仓必跑） | 重写后的 jar 经 Animal Sniffer 核对，无 API 24 之外的可达引用 |
| 示例 APK | `:sample:assembleDebug`（手动） | 打包成功 |
| 运行期性能 | `benchmarks/runtime_app.lua`（手动，需 C 侧对照） | 真实应用形态 4 场景；`BENCH_ITERS` 钉死迭代数，各配置隔离进程重复取中位 |
| LuaVM.execute 方法大小 | `:luajvm-core:checkVMExecuteMethodSize`（手动） | 解析 class 的 Code attribute，所有方法的 `code_length` ≤ 8000 字节（C2 `HugeMethodLimit`） |

配置的官方测试文件全部纳入门禁；优先回归：`calls.lua`、`db.lua`、`locals.lua`、`coroutine.lua`、`pm.lua`。

`lua55DebugTests` 与 `officialAllTests` 使用 Lua 5.5.1 发布版套件。
`luajvm_tests/tests/lua55_fixes.lua` 单独对照 [Lua 上游 2026-12-09 源码](https://github.com/lua/lua/tree/bd1578bdc53afd234e4ad8dd59bc0e99ea3ddc1f)
的 `lua55-debug`（启用 `ltests.h`），在 Java 侧随 `luajvmTests` 执行。
覆盖 `lvm.c` 的 NaN 循环边界、`lcode.c` 的负零减法以及 `ldo.c` 的尾调用 `__call` 参数计数。
协程自关闭遵循 5.5.1 发布版的 `coroutine.lua`。

### 字节码与行号

`ChunkTest.testVanillaStringIndices` 的期望值取自 vanilla Lua 5.5.1，用同一段源码、块名
`chunk` 和两种 `strip` 参数生成。字符串常量跨过变长编号 127/128，两个子函数复用
长串、空串和先前的常量。长串包含零字节和 0xff。JVM 断言 SHA-256。
`lparser.h` 的 `iwthabs` 是无符号字节，`CodeGen.savelineinfo` 按无符号值比较，
使完整字节码在 128 条指令处写出绝对行号。

### 脚本

`boundary_align.lua` 由 `lua55-debug` 对照，覆盖长整数键、混合精度比较、循环控制值、
元表副作用、跨缓冲区数字读取和异常格式的消费位置。关闭优化的复核命令为
`gradlew :luajvm-core:luajvmTests -Pifor=false -Pflatloop=false -Pbindfastcall=false -Pbindoverloadcache=false`。

`collection.lua` 同时核对 `pairs` 和 `ipairs` 返回的键能否直接读回原值。Java 数组和直接
构造的 List 使用 0 起始下标，经集合转换返回的 List 使用 1 起始下标。Lua 表按 1 起始。
