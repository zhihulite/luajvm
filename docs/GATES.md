# LuaJVM 项目门禁

## 两层测试：纯 JVM 与真机 APK

分层判据是「这个用例读什么」，不是「代码属于哪个模块」：

| 用例读什么 | 例子 | 层 | 理由 |
|---|---|---|---|
| `.java` 源码文本 | `BitmapHeaderContractTest`、`InstallDirSemanticsTest` | 只能纯 JVM | APK 里没有源码 |
| `.class` 常量池 | `LayerContractTest`/`HostContractTest`/`ThreadEntryContractTest` | 只能纯 JVM | d8 之后设备上只有 dex |
| 反射签名、纯算法 | `SyncHttpAnrContractTest`、`LuaUtilContractTest`、`FilePathResolverContractTest`、`LuaLogConcurrencyTest` | 纯 JVM | 两边都能跑，上设备零收益且慢得多 |
| 碰 Android API | `ClassProxyInstrumentedTest`（dexmaker）、`JsonInstrumentedTest`（Android 自带 org.json） | 必须 APK | 桌面实现与设备实现行为不同 |

第四类的代价是实打实的：`json` 用例曾留在纯 JVM 层依赖 Maven 的 `org.json:json`，而设备上是
Android 自带那份 —— `opt()` 对 JSON null 返回 `JSONObject.NULL` 哨兵而非 Java `null`。JVM 上
恒绿，搬到设备立刻暴露 `json.decode` 把哨兵包成 userdata、Lua 里 `t.a == nil` 为假。

## 怎么跑

测试代码与被测代码同模块，没有独立的门禁模块：

| 层 | 入口 | 代码在 | 跑在 |
|---|---|---|---|
| 纯 JVM | `:luajvm-core:runCoreTests` | `luajvm-core/src/test`、`luajvm-android/src/test` | 桌面 JVM |
| 真机 APK | `:luajvm-android:runAndroidTests` | `luajvm-android/src/androidTest` | 设备/模拟器的 ART |

```bash
./gradlew :luajvm-core:runCoreTests        # 纯 JVM 全量，check 挂的是它
./gradlew :luajvm-android:runAndroidTests  # 真机 APK，需连接设备
./gradlew :luajvm-core:androidGates        # 只跑 android 侧的纯 JVM 部分
./gradlew :luajvm-core:officialTests       # 单项
```

两条命令合起来即全量。`runCoreTests` 已含 `:luajvm-android:testDebugUnitTest`，故改了
android 源码也不会漏跑。

`luajvm-android` 按普通 Android 项目对待：`src/test` 是纯 JVM 单测、`src/androidTest` 是仪器化
测试，各自只带自己的资源。测试 APK 的 assets 只有 `apk_probe.lua` 一个文件 —— Lua 套件
（`official_tests`/`luajvm_tests`/`benchmarks`）是 `luajvm-core` 的测试资源，仪器化测试不读它们。

android 侧的四个静态门禁（`LayerContractTest`/`HostContractTest`/`ThreadEntryContractTest`/
`BaselineProfileTest`）在 `luajvm-android/src/test/.../gate/`，由 `AndroidStaticGatesTest` 经
JUnit 转发到各自 `main()`——它们零 `System.exit`、全走 `AssertionError`，故可安全包装。
找不到编译产物时自行 SKIP 并打印原因，不静默通过。

`runAndroidTests` 前置 `uninstallTestApks`（`adb uninstall`）：全新 `filesDir` 才能测到 assets
解压与 `pm clear` 语义，残留目录会让 `extractAssetsIfNeeded` 走错分支、把缺陷测成通过。
设备不在线时 `connectedDebugAndroidTest` 直接失败退出，不静默跳过。

`src/androidTest/AndroidManifest.xml` 指定 `LuaApplication` 为 Application 并声明
`LuaActivity`（主清单是空清单，库不声明组件）：宿主的 Application 即继承 `LuaApplication`，
`luajava.override` 的 dex 缓存目录、`sGlobalData`、SharedData 都挂在它上面，测试 APK 因此测的
是生产装配而非测试专用旁路。`LuaActivity` 的主题必须是 AppCompat 系，否则
`AppCompatActivity` 在 `onCreate` 抛 `IllegalStateException`。androidTest 不进 AAR。

不进自动化的两项：无障碍服务与通知监听需用户在系统设置里手动授权，`am instrument` 起不来，
只能人工验证。别把 APK 门禁全绿读成这两项也覆盖了。

## 当前门禁

| 层级 | 入口 | 通过条件 |
|---|---|---|
| 官方 Lua 测试 | `:luajvm-core:officialTests` | 配置的 29 个官方文件全部退出码 0；完整入口末尾为 `final OK !!!` |
| 内部 Lua 特性测试 | `:luajvm-core:luajvmTests` | 单进程执行 `luajvm_tests/run.lua`，依次 `dofile` 27 个用例文件，进程退出码须为 0 |
| LuaJava 互操作 | `:luajvm-core:bindFastPathTests`、`coercionScoreTests`、`loaderCacheTests` | 覆盖跨状态构造、方法及集合返回值、装箱数值、可变参数、类加载器缓存与可变表重新评分 |
| 状态与协程 | `:luajvm-core:globalsRetentionTests`、`concurrencyTests`、`coroThreadLeakTests`、`coroThreadLeakPlatformTests` | 登记表单遍清理弱引用，关闭后拒绝排队回调，宿主中断时虚拟线程和平台线程均完成 resume 交接并保留中断标记 |
| Java API 合约测试 | `:luajvm-core:javaApiTests` | 公共 Java API 合约进程退出码 0；含 userdata 的 Class 判型三件套一致性（`isuserdata(Class)`/`touserdata(Class)`/`optuserdata(Class,d)` 同判据，桩恒 false 会使 loadlayout 构造器缓存、src Drawable 分支、typeface、getter CharSequence 转字符串全部失效） |
| chunk dump/load | `:luajvm-core:chunkTests` | 16 项，覆盖内存流、Lua 5.5 签名、批量预编译和 vanilla 完整及 strip 字节摘要。编译失败时清理旧字节码，`--keep-going` 继续编译其余文件，含以 `.lua` 结尾的子目录中的源码 |
| Continuation 启用条件 | `:luajvm-core:contSupportOffTests`、`contSupportNoExportTests`、`contSupportOnTests` | 三个独立 JVM 分别断言开关、模块导出和实际支持状态。仅开关与导出齐备时启用，三态及线程泄漏测试独立于全局 `-Pcont` |
| Continuation 协程语义 | `:luajvm-core:contModeTests` | 五项：yield/resume、嵌套协程 6 条追踪、错误传播、挂起态 Continuation 可被 GC 回收（残留 0/10）、状态机转移。用例在模式未启用时打印 SKIP 并返回 0，故任务捕获输出、见 SKIP 即 FAIL —— 判别力已对拍：删掉 `jvmArgs` 即 `SKIP` 并中止 |
| Java 方法包装按需构建 | `:luajvm-core:methodGroupCacheTests` | 构造后只缓存 `new`；实际方法名按需加入；2000 个缺失键不写 `methodMap`，负缓存 ≤ 64；构造器、重载与返回值语义正常 |
| 短串驻留可回收 | `:luajvm-core:internPressureTests` | `-Xmx256m` 下生成 40 万互异短串再压到 OOM，purge 后计数须回落（判据取 `SoftReference` 的「抛 OOM 前必被清除」保证） |
| 类初始化顺序 | `:luajvm-core:classInitOrderTests` | 以 `LuaString.newStr` 作为首个 luajvm 调用不得 NPE，且 clinit 重入期 intern 的串身份须与后续一致 |
| C 行为对照 | `lua55-debug run.lua` | debug 版输出成功；禁止使用 release Lua |
| Java 行为对照 | `luajvm RunLuaFile run.lua` | 与 C 输出和退出状态一致，末尾为 `final OK !!!` |
| Android 编译 | `:luajvm-android:compileDebugJavaWithJavac`、`:luajvm-android:assembleRelease` | 全部成功；真机运行另行记录 |
| Android API 面 ≤ minSdk | `:luajvm-android:lintRelease`（挂在 `AbstractPublishToMaven`，发布必跑） | `NewApi` 零命中。javac 用 compileSdk 37 的 android.jar 编译，超过 `minSdk 24` 的调用一律放行，只有 lint 能判；`NewApi` 是 AGP 默认 fatal issue，命中即 `lintRelease FAILED` 且 publish 不执行。判别力已对拍：把 `HttpCore.urlEncode` 换回 API 33 的 `URLEncoder.encode(String, Charset)` 即 1 error 中止发布 |
| android 侧合约门禁 | `:luajvm-core:androidGates`（手动别名；已含于 runCoreTests） | layer/host/threadEntry/baselineProfile 四个合约门禁 + `testDebugUnitTest` 全过 |
| Android 纯 JVM 单元门禁 | `:luajvm-android:testDebugUnitTest`（已接入 `androidGates`） | 65 项，含 HTTPS 配置契约、HTTP 字符集与表单快照、无正文错误响应、安装失败回滚与重试、本地 TCP 对端关闭及重连 |
| Android 仪器化门禁 | `:luajvm-android:runAndroidTests`（手动，需设备） | 6 类共 58 项，含代理与跨层 super、页面错误回调、引擎销毁、异步参数、列表过滤、裁剪像素、资源解析、WebView 退出回调和 chunk 字节摘要。WebView 渲染进程回调需要 API 26 及以上 |
| 运行期性能 | `benchmarks/runtime_app.lua`（手动，需 C 侧对照） | 真实应用形态 4 场景；S1 元表 OOP 已反超 C，S3/S4 仍有差距。`BENCH_ITERS` 钉死迭代数，各配置隔离进程重复取中位 |
| LuaVM.execute 方法大小 | `:luajvm-core:checkVMExecuteMethodSize`（手动） | 解析 class 的 Code attribute，所有方法的 `code_length` ≤ 8000 字节（C2 `HugeMethodLimit`）。`LuaVM.execute` 实测 6882 字节，余量 1118 字节 |

官方 29 文件全部纳入门禁；优先回归：`calls.lua`、`db.lua`、`locals.lua`、`coroutine.lua`、`pm.lua`。

`lua55DebugTests` 与 `officialAllTests` 使用 Lua 5.5.1 发布版套件。
`luajvm_tests/tests/lua55_fixes.lua` 单独对照 [Lua 上游 2026-12-09 源码](https://github.com/lua/lua/tree/bd1578bdc53afd234e4ad8dd59bc0e99ea3ddc1f)
的 `lua55-debug`（启用 `ltests.h`），在 Java 侧随 `luajvmTests` 执行。
覆盖 `lvm.c` 的 NaN 循环边界、`lcode.c` 的负零减法以及 `ldo.c` 的尾调用 `__call` 参数计数。
协程自关闭遵循 5.5.1 发布版的 `coroutine.lua`。

### 字节码与行号

`ChunkTest.testVanillaStringIndices` 的期望值取自 vanilla Lua 5.5.1，用同一段源码、块名
`chunk` 和两种 `strip` 参数生成。175 个字符串跨过变长编号 127/128，两个子函数复用
长串、空串和先前的常量。长串包含零字节和 0xff。JVM 断言 SHA-256，APK 页面经
`LuaUtil.sha1(byte[])` 核对原版摘要并重新加载执行，验证 LuaJava 的二进制参数转换。
`lparser.h` 的 `iwthabs` 是无符号字节，`CodeGen.savelineinfo` 按无符号值比较，
使完整字节码在 128 条指令处写出绝对行号。

### Android 平台检查

`EngineInstrumentedTest.layoutResolvesRelativePaddingInBothDirections` 验证布局表的 `paddingStart`、`paddingEnd`、单侧回退及 RTL 方向切换。只给物理边时，`paddingLeft` 和 `paddingRight` 保持固定。

`LuaLayout` 统一处理脚本运行时传入的资源名。`lookupResource` 的 `getIdentifier`
调用局部豁免 `DiscouragedApi`，设备用例核对系统属性和应用字符串资源的实际 ID 或文本。
分层检查识别 AGP 生成的 `R` 和 `R$string` 类，根包业务类仍受依赖规则约束。
默认 WebView 客户端在渲染进程退出时移除并销毁受影响的视图，安装自定义 `Creator` 时由
宿主回调处理。设备测试直接调用退出回调并核对相邻视图。

`Http` 和 `SyncHttp` 采用 Android 平台证书信任配置。`LuaConfig.setSslTrustAll(boolean)`
保留为已弃用的兼容入口，调用无副作用，`isSslTrustAll()` 返回 `false`。使用私有 CA 的
宿主通过 Android 网络安全配置声明信任。设备测试验证 HTTPS GET 的状态码及响应正文。

### 脚本与安装区

`boundary_align.lua` 由 `lua55-debug` 对照，覆盖长整数键、混合精度比较、循环控制值、
元表副作用、跨缓冲区数字读取和异常格式的消费位置。关闭优化的复核命令为
`gradlew :luajvm-core:luajvmTests -Pifor=false -Pflatloop=false -Pbindfastcall=false -Pbindoverloadcache=false`。

`collection.lua` 同时核对 `pairs` 和 `ipairs` 返回的键能否直接读回原值。Java 数组和直接
构造的 List 使用 0 起始下标，经集合转换返回的 List 使用 1 起始下标。Lua 表按 1 起始。

安装区在同级暂存目录内解压，成功后切换目录。该路径需额外容纳一份解压结果。
两次重命名之间进程退出时，重试会先恢复上次安装缺失的文件，再写入本次解压结果。
应用与欢迎页在成功后更新安装时间。用户文件放在 `getLuaExtDir()`。
