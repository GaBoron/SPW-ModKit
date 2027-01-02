# 安装与配置

## 环境准备

- SPW 1.21.0（Workshop API dev25），仅运行一个 SPW 实例。
- PowerShell 7；JDK 25 与 Gradle 9+ 用于从源码构建 ModKit。
- 待调试插件能够独立构建出有效的 `.spmod` 包。

只登记自己信任的工程，避免将配置目录及构建产物放在其他用户可写的位置。

## 安装 Hot Reload

从 [GitHub Releases](https://github.com/GaBoron/SPW-ModKit/releases/latest) 下载与所需版本对应的 `spw-hot-reload-<版本>.spmod`。

也可以从对应标签的源码构建。在 ModKit 工程根目录运行：

~~~powershell
gradle :spw-hot-reload:plugin --no-daemon
Get-ChildItem .\spw-hot-reload\build\libs\*.spmod
~~~

将下载或生成的 `spw-hot-reload-<版本>.spmod` 通过 SPW 插件管理界面手动导入并启用，按宿主提示授予插件声明的 `class-transform` 权限。无需额外安装 Helper JAR，构建产物已包含 Helper。

从与开发插件相同版本的源码获取 [reload.ps1](https://github.com/GaBoron/SPW-ModKit/blob/v0.2.2/spw-hot-reload/reload.ps1)，可以复制到固定的开发工具目录，供各个工程调用。

## 安装待调试插件

以 Demo Player 示例工程为例：

1. 按目标工程正常方式构建插件。
2. 将生成的 `.spmod` 导入 SPW，完成授权并启用。首次安装由宿主完成，Hot Reload 不负责安装尚未运行的插件。
3. 确认该插件已启动，且其安装目录旁边的原始 `.spmod` 包仍然存在。

## 获取 ID 和构建目录

插件 ID 不是插件显示名称或工程名称。用压缩包查看工具打开 `.spmod`，在 `classes/META-INF/MANIFEST.MF` 中找到 `Plugin-Id`，例如：

~~~text
Plugin-Id: demo-player
Plugin-Name: Demo Player
Plugin-Version: 1.0.0
~~~

假设打包任务输出到 `build/libs`，在待调试工程根目录查看实际文件路径：

~~~powershell
Get-ChildItem .\build\libs\*.spmod | Select-Object FullName
~~~

多模块工程使用实际打包的子模块目录。配置指向工程构建输出，而不是 SPW 已安装的文件。

## 登记工程

在 PowerShell 7 中创建配置目录并打开配置文件：

~~~powershell
$root = Join-Path $HOME '.spw-modkit'
New-Item -ItemType Directory -Path $root -Force | Out-Null
notepad (Join-Path $root 'projects.txt')
~~~

保存为 UTF-8 无 BOM，每行写入一个插件 ID 和构建输出目录的绝对路径，以等号分隔。

~~~text
demo-player=D:\Projects\Demo Player\build\libs
demo-lyrics=D:\Projects\Demo Lyrics\desktop\build\libs
~~~

- ID 必须与 Manifest 中的 `Plugin-Id` 完全相同，不可重复。
- 填写直接生成 `.spmod` 的目录。首次构建前目录可以不存在。路径含空格也不加引号，不使用通配符或环境变量。
- 不要登记 Hot Reload 本身。
- 同一目录可登记多个不同的 ID。只要目录和 ID 不变，升版或改包名都无需修改配置。

完成后进入[日常开发](usage.md)，用一次真实构建确认更新流程。
