package io.github.gaboron.spwhooks.queue

import io.github.gaboron.spwhooks.Members
import io.github.gaboron.spwhooks.SpwHooks
import java.lang.classfile.ClassFile
import java.lang.reflect.Array as ReflectArray
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.net.JarURLConnection

enum class QueueInsertPosition {
    AfterCurrent,
    AfterLastAdded,
    AtQueueEnd,
}

class TrackQueueActions private constructor(
    private val controllerField: Field,
    private val addToPlayNext: Method,
    private val modes: Map<QueueInsertPosition, Any>,
    private val trackType: Class<*>,
    private val mediaItemType: Class<*>,
    private val trackToMediaItem: Method,
) {
    private val controller: Any by lazy {
        checkNotNull(controllerField.get(null)) { "PlaybackController.INSTANCE is null" }
    }

    fun addTrack(track: Any, position: QueueInsertPosition) {
        require(trackType.isInstance(track)) {
            "Expected ${trackType.name}, got ${track.javaClass.name}"
        }
        val mode = checkNotNull(modes[position]) { "Missing queue insert mode: $position" }
        val mediaItem = checkNotNull(trackToMediaItem.invoke(null, track)) {
            "Track to PiscesMediaItem conversion returned null"
        }
        val items = ReflectArray.newInstance(mediaItemType, 1)
        ReflectArray.set(items, 0, mediaItem)
        addToPlayNext.invoke(controller, mode, items)
    }

    companion object {
        private const val TRACK_CLASS = "com.xuncorp.voxzen.data.entity.Track"
        private const val MEDIA_ITEM_CLASS = "com.xuncorp.pisces.PiscesMediaItem"
        private const val CONVERTER_DESC =
            "(Lcom/xuncorp/voxzen/data/entity/Track;)Lcom/xuncorp/pisces/PiscesMediaItem;"

        fun resolve(host: Class<*>): TrackQueueActions {
            val loader = host.classLoader
            val hooks = SpwHooks(loader)
            val controllerType = hooks.resolve(SpwHooks.PLAYBACK)
            val controllerField = controllerType.getField("INSTANCE").also { field ->
                check(Modifier.isStatic(field.modifiers) && field.type == controllerType) {
                    "Unexpected PlaybackController.INSTANCE field: $field"
                }
            }
            val trackType = loader.loadClass(TRACK_CLASS)
            val mediaItemType = loader.loadClass(MEDIA_ITEM_CLASS)
            val mediaItemArrayType = ReflectArray.newInstance(mediaItemType, 0).javaClass

            val addMethod = controllerType.declaredMethods.singleOrNull { method ->
                method.name == "addToPlayNext" &&
                    !Modifier.isStatic(method.modifiers) &&
                    method.parameterCount == 2 &&
                    method.parameterTypes[0].isEnum &&
                    method.parameterTypes[1] == mediaItemArrayType
            }?.apply { isAccessible = true }
                ?: error("无法唯一确认 PlaybackController.addToPlayNext")

            val modeEnum = addMethod.parameterTypes[0]
            val constants = modeEnum.enumConstants
                ?.filterIsInstance<Enum<*>>()
                ?.associateBy { it.name }
                ?: error("无法读取 addToPlayNext 模式枚举常量")
            val modes = QueueInsertPosition.entries.associateWith { position ->
                constants[position.name] ?: error("缺少播放队列插入模式常量: ${position.name}")
            }

            val converter = resolveTrackToMediaItem(host, loader)
            return TrackQueueActions(
                controllerField = controllerField,
                addToPlayNext = addMethod,
                modes = modes,
                trackType = trackType,
                mediaItemType = mediaItemType,
                trackToMediaItem = converter,
            )
        }

        private fun resolveTrackToMediaItem(host: Class<*>, loader: ClassLoader): Method {
            val resource = checkNotNull(host.getResource("/" + host.name.replace('.', '/') + ".class")) {
                "无法定位 SPW 宿主归档"
            }
            val connection = resource.openConnection() as JarURLConnection
            connection.useCaches = false
            val parser = ClassFile.of()
            val matches = ArrayList<Method>()
            connection.jarFile.use { jar ->
                val entries = jar.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    val name = entry.name
                    if (!name.endsWith(".class")) continue
                    if (!name.startsWith("com/xuncorp/") && !name.startsWith("androidx/compose/ui/")) continue
                    val bytes = jar.getInputStream(entry).use { it.readBytes() }
                    val latin = bytes.toString(Charsets.ISO_8859_1)
                    if ("com/xuncorp/voxzen/data/entity/Track" !in latin ||
                        "com/xuncorp/pisces/PiscesMediaItem" !in latin
                    ) continue
                    val model = parser.parse(bytes)
                    val owner = model.thisClass().asInternalName()
                    for (method in model.methods()) {
                        if (!method.methodType().equalsString(CONVERTER_DESC)) continue
                        if (!Modifier.isStatic(method.flags().flagsMask())) continue
                        matches += Members.method(
                            loader,
                            owner,
                            method.methodName().stringValue(),
                            CONVERTER_DESC,
                        )
                    }
                }
            }
            return matches.singleOrNull()
                ?: error("无法唯一确认 Track 到 PiscesMediaItem 转换方法（找到 ${matches.size} 个）")
        }
    }
}
