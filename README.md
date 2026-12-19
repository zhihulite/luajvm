# luajvm

Lua 5.5.1 C 源码的**纯 Java 移植**，同时可用于 JVM 与 Android。

- 逐文件逐函数对齐官方 Lua 5.5.1，基线为 [github.com/lua/lua](https://github.com/lua/lua) 的 [`7579fc9d`](https://github.com/lua/lua/commit/7579fc9d)
- 同步上游对 NaN 数值循环、负零减法和尾调用 `extraargs` 的修复，复测方法见 [docs/GATES.md](docs/GATES.md)。
- 纯 Java、Java 21 LTS；无运行时字节码生成、无 JNI C 后端、无 GraalVM native image
- 协程兼容 ART/Dalvik
- 官方测试套件全部通过（`final OK !!!`），另有 Java API 合约、内存泄漏等门禁

制品发布到 [zhihulite/maven-repository](https://github.com/zhihulite/maven-repository)。

## 导入

### settings.gradle

```groovy
dependencyResolutionManagement {
    repositories {
        maven {
            name = 'zhihulite-releases'
            url = 'https://raw.githubusercontent.com/zhihulite/maven-repository/main/repository/releases'
            content {
                includeGroup 'io.github.zhihulite'
            }
        }
        google()
        mavenCentral()
    }
}
```

Kotlin DSL 写法一样，只是 `url = '...'` 换成 `url = uri("...")`。

### build.gradle

Android 工程：

```groovy
dependencies {
    implementation 'io.github.zhihulite:luajvm-core-android:VERSION'
}
```

纯 JVM 工程：

```groovy
implementation 'io.github.zhihulite:luajvm-core:VERSION'
```

`VERSION` 取 `gradle.properties` 里的 `luajvmVersion`。

### 版本目录写法

`gradle/libs.versions.toml`：

```toml
[versions]
luajvm = "VERSION"

[libraries]
luajvm-core = { group = "io.github.zhihulite", name = "luajvm-core", version.ref = "luajvm" }
luajvm-core-android = { group = "io.github.zhihulite", name = "luajvm-core-android", version.ref = "luajvm" }
```

### 网络连不上时

`raw.githubusercontent.com` 在某些网络环境下可能连不通，可以换镜像域名，`repository/releases` 后面的路径不变。

## 在 Android 上使用

本仓库只有引擎内核，宿主层（Activity、布局、HTTP、文件选择等）由使用方自己写。

| 使用方 | 说明 |
|---|---|
| [Hydrogen](https://github.com/zhihulite/Hydrogen) | 知乎第三方客户端，`luajvm-core-android` 的实际使用方。宿主层在 `app/src/main/java/io/github/zhihulite/hydrogen/lua/`，入口是 `LuaActivity` |
| [`sample/`](sample) | 最小示例 APK：`MainActivity` 执行 `assets/hello.lua`，把 `print` 输出显示到屏幕 |

带页面的宿主，最小的接法如下（节选自 Hydrogen 的 `LuaActivity`）：

```java
BaseLib.setLuacPreferred(true);                       // 同名 .luac 优先
Globals g = Platform.standardGlobals();
JavaLib.forGlobals(g).setLuaContext(new MyLuaJavaContext(this));   // luajava.createProxy / luajava.override
LuaTable pkg = (LuaTable) g.get("package");
pkg.set("path", LuaString.newStr(getFilesDir() + "/?.lua;" + getFilesDir() + "/?/init.lua"));
JavaCall.set(g, "activity", this);                    // Lua 里的全局 activity

Varargs loaded = g.baselib.loadFile(getFilesDir() + "/main.lua", "bt", g);   // 第二个返回值是错误消息
if (loaded.arg1().isfunction()) JavaCall.call(loaded.arg1());

// 生命周期转给脚本的全局函数
LuaValue fn = g.get("onResume");
if (fn.isfunction()) JavaCall.call(fn);

// 页面销毁
JavaLib.forGlobals(g).setLuaContext(null);
g.close();
```

```lua
-- main.lua
import "android.widget.Toast"

function onResume()
  Toast.makeText(activity, "hello", Toast.LENGTH_SHORT).show()
end
```

宿主要提供的东西：

- `org.luajvm.spi.LuaJavaContext`：`luajava.createProxy` / `luajava.override` 的实现。Hydrogen 用 JDK Proxy 和 dexmaker 实现，见 `lua/AndroidLuaJavaContext` 与 `lua/proxy/`。
- `Loggers.setLogger`：引擎日志接口 `org.luajvm.spi.Logger`，默认 no-op，Hydrogen 接到 logcat。
- R8 规则：Lua 经反射访问的类要保留，见 Hydrogen 的 `app/proguard-rules.pro`。

协程线程由 `luajvm-core-android` 自带的 `AndroidCoroutineThreads` 提供，不用配置。

## 模块结构

```
luajvm/
├── luajvm-core/          # 纯 Java 内核（无 Android 依赖）
│   ├── src/main/java/org/luajvm/
│   │   ├── core/         # LuaValue/LuaTable/LuaString/LuaThread/LuaGC/Globals 等内核类型
│   │   ├── compiler/     # 5.5.1 编译器（Opcodes/Lexer/Parser/CodeGen/SyntaxNodes）
│   │   ├── lib/          # 标准库（base/string/table/math/os/io/utf8/debug/coroutine/package）
│   │   ├── vm/           # LuaVM 解释器 + FlatTFor/FlatIFor 扁平通道 + LuaChunk
│   │   ├── bind/         # Java 互操作（Coercion/JavaObject/JavaLib/反射绑定）
│   │   ├── spi/          # 可插拔 SPI（Compiler/Loader/Logger/LuaConfig/LuaJavaContext）
│   │   └── tools/        # LuacCompiler（把 .lua 预编译成 .luac）
│   ├── src/test/java/    # 官方套件 runner + Java API 合约 + 泄漏门禁
│   └── src/test/resources/  # official_tests/(lua-5.5.1-tests) + luajvm_tests/ + benchmarks/
├── luajvm-core-android/  # core 的 Android 兼容版：core 源码直编 + jar 期字节码重写
│   └── src/main/java/org/luajvm/android/compat/  # JavaApiCompat（超版本 API 等价实现）
└── sample/               # 最小示例 APK：在 Android 上跑 assets/hello.lua
```

没有独立的门禁模块——测试代码与被测代码同模块。

## 运行与测试

测试任务**自动先编译再执行，无需单独编译**，不构建 JAR：门禁任务是手写
JavaExec/Exec（Gradle 标准 test 任务已禁用）。逐项通过条件见 `docs/GATES.md`。

```bash
# 纯 JVM 全量门禁（含 C 行为对照；check 挂的是它）
./gradlew :luajvm-core:runCoreTests

# 分项
./gradlew :luajvm-core:officialTests     # 官方单文件测试
./gradlew :luajvm-core:officialAllTests  # luajvm 跑 official_tests/run.lua
./gradlew :luajvm-core:lua55DebugTests   # lua55-debug 对照基准
./gradlew :luajvm-core:luajvmTests       # Java 绑定测试
./gradlew :luajvm-core:javaApiTests      # Java 公共 API 合约

# 执行单个 Lua 文件
./gradlew :luajvm-core:runLuaFile --args="<lua文件路径> [超时秒]"

# LuaVM.execute 方法体大小检查（C2 HugeMethodLimit）
./gradlew :luajvm-core:checkVMExecuteMethodSize

# 打示例 APK
./gradlew :sample:assembleDebug
```

完整的 Lua 对照必须先跑 debug 版 C Lua，再跑 luajvm（`lua55DebugTests` 和 `officialAllTests`），两路都必须以 `final OK !!!` 结束。

### lua55-debug 二进制

`lua55DebugTests` 需要 `build/lua55-debug/lua55-debug-5.5.1.exe` —— 由 Lua 5.5.1 的 debug/ltests 构建（同样是基线 `7579fc9d`），**不随仓库分发**，缺了这个文件该任务直接报错退出。它的 ltests.h 宏覆盖必须逐条对齐，否则行为和字节码都会不一样，判据见 `docs/GATES.md`。

## 发布制品

发布往 `zhihulite/maven-repository` 的本地工作副本写文件，再由那个仓库 `git commit` + `git push` 分发。制品仓库 clone 到与本仓库**并排**的位置：

```
GitHub/
├── luajvm/             # 本仓库
└── maven-repository/   # 制品仓库
```

```bash
./gradlew publish                                   # 默认写入 ../maven-repository/repository/releases
./gradlew publish -PmavenRepoDir=<制品仓库路径>       # 换位置
./gradlew publish -PluajvmVersion=VERSION            # 改版本号
./gradlew publish -PluajvmVersion=VERSION-SNAPSHOT   # 发 snapshot
```

版本号带 `-SNAPSHOT` 落到 `repository/snapshots/`，否则落到 `repository/releases/`。两个制品共用 `gradle.properties` 的 `luajvmVersion`。

发布前先跑门禁：`luajvm-core` 跑核心测试套件（officialTests/luajvmTests/javaApiTests），`luajvm-core-android` 跑 `sniffArtifact`（机制见 `docs/android-compat.md`）。门禁不过制品不出仓。

写入完成后到制品仓库提交推送：

```bash
cd ../maven-repository
git add -A && git commit -m "release luajvm VERSION" && git push
```

## 架构要点

- **reference** 是逐函数对齐 Lua 5.5.1 C 源码的语义基线，对应 commit [`7579fc9d`](https://github.com/lua/lua/commit/7579fc9d)
- **FlatTFor** 是 `pairs`/`ipairs` 泛型 for 的扁平通道，**FlatIFor** 是数值 for 的扁平通道，其余循环形态走装箱路径
- 保真优先：`T.querytab`、`T.alloccount`、错误文本和整数边界行为必须和 C 一致

### 双平台硬约束

1. 引擎纯 Java，禁止运行时字节码生成
2. 使用 Java 21 LTS，禁止 JDK 22+ 预览功能
3. 禁止 JNI 调 C 后端和 GraalVM native image
4. 协程必须兼容 ART/Dalvik
5. 所有优化必须在 JVM 和 Android 上都能编译
6. `LuaVM.execute` 方法体不能超过 C2 HugeMethodLimit（8000 字节 code_length）

## 文档

| 文档 | 内容 |
|---|---|
| `AGENTS.md` | 项目规范唯一维护处（C 对齐、双平台约束、命名与注释、性能工作流、测试、发布） |
| `docs/GATES.md` | 当前门禁表 |
| `docs/android-compat.md` | Android 兼容层：制品、字节码重写、API 24 签名核对门禁、协程 SPI |
| `docs/performance.md` | 性能结论、写代码模式与禁忌、Continuation、测量纪律、泄漏排查与判据 |
| `docs/globals-lifecycle.md` | Globals 生命周期、并发语义、结构差异与静态字段归属 |
| `docs/mapping.md` | C↔Java 映射表（文件级 + 函数级 + java-only 清单，`scripts/gen-mapping.py` 生成） |
| （注释规范） | 见 AGENTS.md「注释与命名规范」 |

## License

MIT，见 [LICENSE](LICENSE)。
