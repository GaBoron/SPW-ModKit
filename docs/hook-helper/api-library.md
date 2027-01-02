# 队列与曲库

队列入口用于解析原始队列、随机队列、索引和槽位关系；曲库入口用于读取内部曲目、回放增益及歌单成员等字段。

## 入口

| 入口 | 主要用途 |
| --- | --- |
| `QueueLayout` | 原始与随机队列、索引及槽位结构 |
| `queue.QueueCommands`、<br>`queue.HostQueueSelection`、<br>`queue.TrackQueueActions`、<br>`queue.PlaybackModes` | 队列命令、选曲、单曲插队/追加与播放模式 |
| `library.LibraryRefresh`、`library.LibraryIndexTargets`、`library.LibrarySearchTargets`、`library.TrackRowTargets` | 曲库刷新、分类索引、搜索过滤、歌曲行调用点与列表/网格状态 |
| `library.TrackRows`、`library.PlaylistRows` | 曲目、回放增益、歌单及成员 |

## 解析队列布局

```kotlin
import com.xuncorp.spw.workshop.api.WorkshopApi
import io.github.gaboron.spwhooks.SpwHooks
import io.github.gaboron.spwhooks.QueueLayout

fun resolveQueueLayout(): QueueLayout {
    val hooks = SpwHooks(WorkshopApi::class.java.classLoader)
    return hooks.resolve(SpwHooks.QUEUE)
}
```

`QueueLayout` 提供队列状态与条目类型，以及 `mode()`、`original()`、`index()`、`shuffled()`、`shuffledIndex()`、`ready()`、`slot()` 和 `media()` 等反射方法。应在同一已读取的队列快照上调用这些成员，保持索引与顺序一致。

## 曲库数据来源

- `library.TrackRows` 提供曲目仓库、挂起查询方法、ID、音频字段、回放增益与已有音频哈希的访问成员。
- `library.PlaylistRows` 提供歌单仓库、歌单流、指定歌单的成员流及相关访问成员。
- `library.LibraryRefresh` 和 `library.LibraryIndexTargets` 用于刷新与界面索引定位。

访问曲库时检查 `LIBRARY_READ` 及所需 Hook 权限。挂起方法和 Flow 应由插件在合适的协程上下文处理，避免将数据库查询放到 UI 渲染热路径。

## 读取当前队列快照

```kotlin
import com.xuncorp.spw.workshop.api.WorkshopApi
import io.github.gaboron.spwhooks.SpwHooks
import kotlinx.coroutines.flow.StateFlow

data class QueueSnapshot(
    val mode: String,
    val normalIndex: Int,
    val randomIndex: Int,
    val normalCount: Int,
    val randomCount: Int,
)

fun readQueue(): QueueSnapshot? {
    val hooks = SpwHooks(WorkshopApi::class.java.classLoader)
    val controller = hooks.resolve(SpwHooks.PLAYBACK)
        .getField("INSTANCE").get(null)
    val flow = hooks.resolve(SpwHooks.QUEUE_FLOW)
        .invoke(controller) as StateFlow<*>
    val state = flow.value ?: return null
    val layout = hooks.resolve(SpwHooks.QUEUE)

    return QueueSnapshot(
        mode = (layout.mode().invoke(state) as Enum<*>).name,
        normalIndex = layout.index().invoke(state) as Int,
        randomIndex = layout.shuffledIndex().invoke(state) as Int,
        normalCount = (layout.original().invoke(state) as List<*>).size,
        randomCount = (layout.shuffled().invoke(state) as List<*>).size,
    )
}
```

这个例子里每次调用都会构造解析器以便独立演示；在真实插件中应把解析器和已定位的成员保存在实例中。

`original()` 是原始队列；`shuffled()` 是随机队列。两者的索引不能交换。空列表或未选中的索引可能不可用，访问前检查 `index in list.indices`。不要将队列槽位当成歌曲 ID，同一首歌可能在队列上出现多次。

从任意队列条目读取媒体时，传入真实条目对象：

```kotlin
val media = layout.media().invoke(entry)
val slot = layout.slot().invoke(entry) as Int
```

此片段依赖上面的 `layout` 和取自快照的 `entry`，不能把曲库的 Track 直接作为 entry。

## 根据条目身份选曲

`HostQueueSelection(controller)` 提供 `play(id, completed)`，隔离宿主与插件 Kotlin 类加载器之间的 Continuation 差异。

```kotlin
import com.xuncorp.spw.workshop.api.WorkshopApi
import io.github.gaboron.spwhooks.SpwHooks
import io.github.gaboron.spwhooks.queue.HostQueueSelection

fun selectQueueEntry(id: String, done: (Throwable?) -> Unit) {
    val hooks = SpwHooks(WorkshopApi::class.java.classLoader)
    val controller = hooks.resolve(SpwHooks.PLAYBACK)
        .getField("INSTANCE").get(null)
    HostQueueSelection(controller).play(id, done)
}
```

`id` 是队列条目身份，不是媒体文件的 ID。可通过 `SpwHooks.ENTRY_KEY` 解析条目身份 getter。回调可能在方法返回前同步执行，也可能在协程挂起后执行；`null` 表示没有传回失败异常，非空意味着操作失败。反射调用本身也可能抛出异常，因此在业务边界处理两种失败路径。

`QueueCommands(loader)` 用于继承，暴露受保护的 `states`、`layout`、`entryId`、`title`、`artist`、`remove`、`select`、`move`、`clear` 等成员。后四者是实际挂起方法的反射绑定，应使用正确的宿主 Continuation 并确认接收者类型。

`queue.PlaybackModes(loader)` 封装队列模式 getter 和 setter；`navigation.PlaybackModes()` 则提供可直接调用的 `cycle()` 和 `select(name)`。不要因名称相同而导错包。

## 曲库曲目和回放增益

`TrackRows(loader)` 提供：

- `repo`：曲目仓库实例。
- `method`：查询曲目的挂起方法，不能无参数直接调用。
- `model`、`id`：Track 类型与 ID getter。
- `gain`、`gainFields`：回放增益模型与各字段的 getter。
- `scalars`：采样率、原始码率、位深、文件字节数、加入及修改时间。
- `hash`：已有音频哈希 getter；不重新计算文件哈希。

已取得真实曲库 Track 时：

```kotlin
import io.github.gaboron.spwhooks.library.TrackRows

fun readTrackGain(rows: TrackRows, track: Any): Number? {
    if (!rows.model.isInstance(track)) return null
    val replayGain = rows.gain.invoke(track) ?: return null
    return rows.gainFields["replayGainTrackDb"]
        ?.invoke(replayGain) as? Number
}
```

曲目/专辑增益键分别为 `replayGainTrackDb`、`replayGainAlbumDb`，峰值键为 `replayGainTrackPeak`、`replayGainAlbumPeak`。增益与峰值的单位和用途不同；缺失字段不是零增益。

## 观察歌单

```kotlin
import com.xuncorp.spw.workshop.api.WorkshopApi
import io.github.gaboron.spwhooks.library.PlaylistRows
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect

suspend fun collectPlaylistTitles(
    onTitles: (List<String>) -> Unit,
) {
    val rows = PlaylistRows(WorkshopApi::class.java.classLoader)
    val flow = rows.flow.invoke(rows.repo) as Flow<*>

    flow.collect { value ->
        val list = value as? List<*> ?: return@collect
        onTitles(list.mapNotNull { playlist ->
            playlist?.let { rows.title.invoke(it) as? String }
        })
    }
}
```

`membership.invoke(repo, playlistId)` 返回指定歌单及其有序曲目关系的 Flow；`rows` 方法读取成员列表，`item` 从关系对象获取 Track，`itemId` 读取 Track ID。排序方向、排序模式和创建日期由对应的 getter 获取。这里的调用是观察，不修改歌单与文件。

如果在插件的宿主环境中 Flow 类加载器不兼容，不要强制转换后忽略异常；应在对应加载器边界适配。

## 曲库刷新与 UI 索引

```kotlin
import io.github.gaboron.spwhooks.library.LibraryRefresh

val isStartupComplete = LibraryRefresh.startupComplete()
val refreshMethod = LibraryRefresh.resolve()
val refreshState = LibraryRefresh.active(refreshMethod)
// 用户主动要求刷新且宿主就绪时：
// if (isStartupComplete()) refreshMethod.invoke(null)
```

`startupComplete()` 返回检测启动是否完成的函数，并不是刷新动作本身；`resolve()` 返回静态刷新方法；`active(refreshMethod)` 返回刷新状态流。刷新会影响整个宿主曲库，禁止每次渲染或每次切歌触发。

`LibraryIndexTargets.resolve(hostClass)` 返回 `tracks`、`artists`、`albums` 三种 UI 结构。TrackTargets 含列表及滚动条调用点、分组构建器、选择状态和懒列表状态 getter；GridTargets 含网格及滚动条调用点、状态类型、分组 getter 以及可选降序 getter。GridTargets.extractStateFromLambda 用于从实际的内容 lambda 中定位预期状态类型。它们是曲库界面的结构，而不是曲库数据仓库。


### 分组字段 GroupFields

TrackTargets.builder 和 GridTargets.builder 都是 GroupFields。其字段包括：

- keyField：分组键。
- itemsField：分组内条目。
- charKeyType：字符分组键的实际类型。
- charKeyField：字符键字段，可为空。
- hasHeader：该结构是否拥有分组标题。

GridTargets.groupsGetter 获取网格状态中的实际分组集合；descendingGetter 为可选降序状态访问方法。TrackTargets.selectableStateGetter 与 lazyListStateGetter 则分别读取选择状态与列表滚动状态。

```kotlin
import com.xuncorp.spw.workshop.api.WorkshopApi
import io.github.gaboron.spwhooks.library.LibraryIndexTargets

val targets = LibraryIndexTargets.resolve(
    WorkshopApi::class.java
)
println(targets.tracks.builder.hasHeader)
println(targets.artists.stateType.name)
```

这个示例只检查结构，不会取得曲库的所有歌曲。调用 groupsGetter 必须提供对应网格状态；stateType 与 content lambda 内捕获对象的实际类型不匹配时，GridTargets.extractStateFromLambda 返回空值。不同页面的分组和滚动状态不能混用。

## 曲库搜索过滤

`LibrarySearchTargets.resolve(hostClass)` 动态定位各曲库搜索页面（歌曲、艺术家、专辑及歌单/专辑/艺术家/流派/文件夹详情页）的过滤点位（`SearchFilterPoint`）。

- 每个 `SearchFilterPoint` 提供 `method`（`invokeSuspend(Object)`）与 `prefilter(instance, shouldPrefilter, matches)`。
- 在 `method` 执行前调用 `prefilter`：若命中非空结果，会临时替换捕获的条目集合并清空搜索词以复用宿主原生排序与分组逻辑，返回 `Restoration` 供调用结束后还原字段；若无命中，保持原字段不变以保留宿主原生无结果状态。

## 歌曲列表行与快捷加队

- `library.TrackRowTargets.resolve(hostClass)` 动态定位 `TrackLazyColumn` 调用的歌曲行组件 `TrackItem`（返回 `trackItemSite: Site` 与 `trackType: Class<*>`），覆盖曲库全部歌曲、专辑、艺术家、歌单、文件夹和流派等列表页，不误匹配歌曲详情或自定义排序页。
- `queue.TrackQueueActions.resolve(hostClass)` 动态定位 `PlaybackController.addToPlayNext`、对应模式枚举（`QueueInsertPosition.AfterCurrent`、`AfterLastAdded`、`AtQueueEnd`）及 `Track` 到 `PiscesMediaItem` 的转换方法，提供 `addTrack(track, position)` 供插件在用户主动点击时插队或追加至队尾。
