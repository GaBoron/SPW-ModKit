<p align="center">
  <img src="docs/public/assets/spw-hook-helper-logo.svg" width="160" height="160" alt="SPW ModKit 图标">
</p>

<h1 align="center">SPW ModKit</h1>

<p align="center"><a href="https://github.com/GaBoron/SPW-ModKit/releases/tag/v0.2.2"><img src="docs/badges/release.svg" alt="v0.2.2"></a> <img src="docs/badges/spw-compat.svg" alt="SPW 1.21.0 / dev25"> <a href="https://gaboron.github.io/SPW-ModKit/hook-helper/getting-started"><img src="docs/badges/integration.svg" alt="接入指南"></a> <a href="https://gaboron.github.io/SPW-ModKit/hook-helper/HOOKS"><img src="docs/badges/api.svg" alt="接口文档"></a> <a href="https://github.com/GaBoron/SPW-ModKit/issues"><img src="docs/badges/issues.svg" alt="问题反馈"></a> <a href="LICENSE"><img src="docs/badges/gpl.svg" alt="GPL-3.0-only"></a></p>

面向 Salt Player for Windows（SPW）插件开发的工具集。

**验证基准：SPW 1.21.0 · Workshop API dev25**

## 模块

- **[Hook Helper](https://gaboron.github.io/SPW-ModKit/hook-helper/)**：JVM Hook 辅助库，通过签名、类型关系、元数据和字节码动态定位、校验并缓存宿主内部接口。
- **[Hot Reload](https://gaboron.github.io/SPW-ModKit/hot-reload/)**：插件热更新工具，构建成功后根据插件 ID 自动识别本次产物并更新运行中的插件，支持同版本调试、升版和失败恢复。

## Hook Helper

主要能力：

- [播放与状态](https://gaboron.github.io/SPW-ModKit/hook-helper/api-playback)：播放控制、进度、音量、音源、设备与媒体会话。
- [队列与曲库](https://gaboron.github.io/SPW-ModKit/hook-helper/api-library)：播放队列、曲库索引、曲目和歌单。
- [歌词与音频](https://gaboron.github.io/SPW-ModKit/hook-helper/api-lyrics-audio)：原生歌词、播放时钟、歌词行、解码、混音和标签读取。
- [导航与界面](https://gaboron.github.io/SPW-ModKit/hook-helper/api-navigation-ui)：页面栈、路由、窗口、菜单与 Compose UI 调用点。
- [点位解析](https://gaboron.github.io/SPW-ModKit/hook-helper/resolution)：反射签名校验、字节码扫描与缓存。

在插件工程中声明 Helper 版本：

```properties
spwHookHelperVersion=0.2.2
```

依赖坐标：`io.github.gaboron:spw-hook-helper`。通过 Gradle 获取对应 Release JAR，并内嵌至插件包。完整配置及调用示例见[接入指南](https://gaboron.github.io/SPW-ModKit/hook-helper/getting-started)。

Helper 根据实际宿主结构解析点位，无法唯一确认时拒绝绑定。业务 Hook 注册、回调和权限由调用插件管理。

## Hot Reload

从 [GitHub Releases](https://github.com/GaBoron/SPW-ModKit/releases/latest) 下载 Hot Reload 插件，在 SPW 中安装并启用；在本机登记目标插件 ID 与构建输出目录，通过配套 PowerShell 脚本构建并热更新。

详见[安装与配置](https://gaboron.github.io/SPW-ModKit/hot-reload/getting-started)及[日常开发](https://gaboron.github.io/SPW-ModKit/hot-reload/usage)。

## 文档

[在线开发者文档](https://gaboron.github.io/SPW-ModKit/) · [纯文本文档](https://gaboron.github.io/SPW-ModKit/llms-full.txt)

## 许可证

[GNU GPL v3.0 only](LICENSE)。使用或再分发时请保留随附许可与署名文件。依赖和打包说明见[第三方声明](https://gaboron.github.io/SPW-ModKit/THIRD_PARTY_NOTICES)。
