# Hot Reload

Hot Reload 是运行在 SPW 内部的开发插件，配合 PowerShell 构建脚本，在 Gradle 成功生成新包后重新加载正在运行的本地 Workshop 插件。不必每次手动导入、关闭播放器或提高插件版本号。

**宿主验证基准：SPW 1.21.0 · Workshop API dev25**

| 组成 | 用途 |
| --- | --- |
| `spw-hot-reload-<版本>.spmod` | 安装在开发机的 SPW 中，接收构建请求、调用宿主更新流程并检查运行状态 |
| [reload.ps1](https://github.com/GaBoron/SPW-ModKit/blob/v0.2.2/spw-hot-reload/reload.ps1) | 在待调试插件的工程中执行构建，将本次产物提交给 Hot Reload |
| `%USERPROFILE%\.spw-modkit\projects.txt` | 登记插件 ID 和构建输出目录，支持多个插件 |

待调试插件无需引入 Hot Reload 依赖，也不需要将开发脚本或 Hot Reload 打进正式发布包。Hot Reload 内部使用 Hook Helper 寻找宿主生命周期入口。

## 首次配置

[安装与配置](getting-started.md)介绍开发插件安装、目标插件 ID 和构建目录登记方法。

## 构建并更新

[日常开发](usage.md)：运行脚本、指定多模块构建任务、接入 IDE，验证同版本热更新。

## 生命周期与恢复

[更新原理与边界](lifecycle.md)：理解新旧实例替换、数据保留及回滚的实际边界。遇到超时或启动异常，参见[故障排查](troubleshooting.md)。

## 适用场景

- 调整界面布局、样式、动画或业务功能后，在同一个 SPW 进程中反复检验。
- 同时维护多个本地插件，各自工程的构建脚本使用不同 ID。
- 不适用于自动更新 Steam 创意工坊插件、替宿主授权或保证所有运行时资源无损迁移。
