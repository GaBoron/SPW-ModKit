# 接入指南

## 接入前需要知道什么

SPW ModKit 的 Hook Helper 模块是一个随插件打包的 JVM 库。它提供宿主内部方法、字段以及 Compose 调用点的可靠定位能力。插件仍通过 SPW 的 Workshop API 注册 Hook、接收回调和管理生命周期。

例如，读取播放进度优先考虑 Workshop API；当正式 API 无法提供歌词渲染时钟、内部页面入口或混音生命周期时，才使用 Helper 找到相应宿主成员。

### 准备工作

- 一个能在 SPW 中正常加载的 Kotlin 插件工程，已接入 Workshop API。
- JDK 25、Gradle 9+。
- 已发布的 Helper JAR。本文示例使用 0.2.2。
- 根据插件实际用途声明并取得宿主权限；注册 Hook 时需要 CLASS_TRANSFORM。

::: tip 从已有插件开始
如果你的项目还不是 SPW 插件，先完成官方插件模板对应的入口、依赖和打包配置。这份文档从现有可运行的插件工程开始。
:::

### 接入后文件应该在哪里

以下是最小的工程结构示意，使用已有的插件源码和构建任务：

```text
my-plugin/
  settings.gradle.kts    # 配置 Helper 资产仓库
  gradle.properties      # 声明所需版本
  build.gradle.kts       # 编译依赖及嵌入 JAR
  src/main/kotlin/       # 编写插件代码
```

Helper 的类最终进入插件的 classes 目录；不要作为另一个 SPW 插件安装，也不要只把 JAR 放在本机绝对路径上。

先在原插件工程执行 `gradlew.bat --version`（Windows）或 `./gradlew --version`（Linux/macOS）确认实际 Gradle JVM。文档里的配置片段是加入现有插件工程的增量配置，不是用于覆盖整个 build.gradle.kts 的完整构建文件。

## 1. 声明版本

在插件的根目录 `gradle.properties` 中锁定所需的 Helper 版本：

```properties
spwHookHelperVersion=0.2.2
```

## 2. 配置 Gradle

在插件 `settings.gradle.kts` 的 `dependencyResolutionManagement.repositories` 中加入：

```kotlin
exclusiveContent {
    forRepository {
        ivy("https://github.com/GaBoron/SPW-ModKit/releases/download") {
            patternLayout { artifact("v[revision]/[artifact]-[revision].[ext]") }
            metadataSources { artifact() }
        }
    }
    filter { includeModule("io.github.gaboron", "spw-hook-helper") }
}
```

::: info 依赖来源
Gradle 将从对应 GitHub Release 获取 `spw-hook-helper-<版本>.jar`，并使用标准依赖缓存。联合开发可使用下文的[本地源码联调](#本地源码联调)。
:::

在 `build.gradle.kts` 中声明依赖，并将 Helper 嵌入现有 `plugin` 打包任务：

```kotlin
val hookVersion = providers.gradleProperty("spwHookHelperVersion").get()
val embeddedHooks = configurations.create("embeddedHooks") {
    isCanBeConsumed = false
    isTransitive = false
}
dependencies.add(embeddedHooks.name, "io.github.gaboron:spw-hook-helper:$hookVersion")
configurations.compileOnly { extendsFrom(embeddedHooks) }
configurations.testImplementation { extendsFrom(embeddedHooks) }

tasks.named<Zip>("plugin") {
    into("classes") {
        from(embeddedHooks.elements.map { files ->
            val jar = files.single().asFile
            check(jar.name == "spw-hook-helper-$hookVersion.jar") { "Unexpected SPW Hook Helper: $jar" }
            zipTree(jar)
        }) {
            include("io/github/gaboron/spwhooks/**", "META-INF/spw-hook-helper.kotlin_module")
        }
    }
}
```

Kotlin、Workshop API、Compose 与 Salt UI 由运行环境提供。使用 `NativeLyricsTarget`、`NativePlayerTarget` 或 `MixTargets` 时，还需要由调用方提供 OW2 ASM（当前 Helper 编译使用 9.10.1）。例如项目尚未配置 ASM 时，先按已有依赖体系引入对应版本：

```kotlin
dependencies {
    implementation("org.ow2.asm:asm:9.10.1")
}
```

这行只声明 Gradle 依赖，是否随插件打包取决于已有 plugin 打包任务。确认实际运行环境能加载 ASM；如果宿主提供兼容 ASM，使用项目相应的 compileOnly 方式即可。避免重复打入不同版本的同名类。

## 3. 调用接口

以下代码在插件运行期间使用宿主类加载器定位曲目标题的读取方法：

```kotlin
import com.xuncorp.spw.workshop.api.WorkshopApi
import io.github.gaboron.spwhooks.SpwHooks

private val hooks = SpwHooks(WorkshopApi::class.java.classLoader)

fun readTitle(mediaItem: Any): String? =
    hooks.resolve(SpwHooks.TITLE).invoke(mediaItem) as? String
```

解析失败时应在插件的功能边界处理异常，而不是让整个插件停止工作。点位缓存、进阶调用方式及能力索引见 [接口索引](/hook-helper/HOOKS)。

第一次注册 Hook 可以参考[从定位到注册的完整教程](first-hook.md)。

## 4. 构建并打包

在插件根目录执行它原有的 plugin 任务：

::: code-group

```powershell [Windows]
.\gradlew.bat plugin
```

```bash [Linux / macOS]
./gradlew plugin
```

:::

确认生成的 `.spmod` 包含 Helper 的类文件、Kotlin 模块元数据及许可声明。

## 本地源码联调

在同一插件工程的 `settings.gradle.kts` 末尾，可选用 Gradle composite build。以下配置允许通过本机 Gradle 属性指定源码目录，并使正式构建使用相应发布资产：

```kotlin
val localHelper = providers.gradleProperty("spwHookHelperLocalDir").orNull
    ?: System.getenv("SPW_HOOK_HELPER_LOCAL_DIR")
val isRelease = System.getenv("CI").equals("true", ignoreCase = true) ||
    providers.gradleProperty("release").orNull.equals("true", ignoreCase = true) ||
    providers.gradleProperty("spwHookHelperDisableLocalOverride").orNull
        .equals("true", ignoreCase = true)

if (!isRelease && !localHelper.isNullOrBlank()) {
    val helperDir = java.io.File(localHelper).let {
        if (it.isAbsolute) it else settingsDir.resolve(it)
    }
    require(helperDir.resolve("settings.gradle.kts").isFile)
    includeBuild(helperDir)
}
```

::: details 本机源码覆盖设置
在用户级 `~/.gradle/gradle.properties` 写入 `spwHookHelperLocalDir`（绝对路径或插件工程相对路径），也可在构建时传入：

```powershell
.\gradlew.bat plugin "-PspwHookHelperLocalDir=C:/projects/SPW-ModKit"
```

本地 Helper 工程的版本应与 `spwHookHelperVersion` 一致，以满足包名检查。正式构建可设置 `-Prelease=true`。
:::

## 检查插件包

将生成的 `.spmod` 作为 ZIP 检查，应包含：

- `classes/io/github/gaboron/spwhooks/`：Helper 类文件、LICENSE 和 NOTICE。
- `classes/META-INF/spw-hook-helper.kotlin_module`：Kotlin 模块元数据。

再在 SPW 中启用插件，检查插件所使用的宿主能力与业务功能。宿主版本是验证基准，实际可用能力取决于解析结果。
