package io.github.gaboron.spwhooks.library

import io.github.gaboron.spwhooks.compose.DesktopUi
import io.github.gaboron.spwhooks.compose.Site
import java.lang.classfile.MethodModel
import java.lang.classfile.instruction.ConstantInstruction

class TrackRowTargets internal constructor(
    val trackItemSite: Site,
    val trackType: Class<*>,
) {
    companion object {
        private const val TRACK_ITEM_MARKER = "com.xuncorp.voxzen.ui.screen.track.TrackItem ("
        private const val TRACK_LAZY_ANON_MARKER = "com.xuncorp.voxzen.ui.screen.track.TrackLazyColumn.<anonymous> ("
        private const val TRACK_ITEM_PREFIX = "(Lcom/xuncorp/voxzen/data/entity/Track;Landroidx/compose/ui/Modifier;"

        fun resolve(host: Class<*>): TrackRowTargets = with(DesktopUi(host, "screen.track")) {
            val trackItem = methods.singleOrNull { method ->
                method.methodType().stringValue().startsWith(TRACK_ITEM_PREFIX) &&
                    method.hasMarker(TRACK_ITEM_MARKER)
            } ?: error("无法唯一确认 SPW 歌曲行组件 TrackItem")
            val itemOwner = trackItem.owner()
            val itemName = trackItem.methodName().stringValue()
            val itemDescriptor = trackItem.methodType().stringValue()

            val caller = methods.singleOrNull { method ->
                method.hasMarker(TRACK_LAZY_ANON_MARKER) &&
                    method.calls().any { call ->
                        call.owner().asInternalName() == itemOwner &&
                            call.name().equalsString(itemName) &&
                            call.type().equalsString(itemDescriptor)
                    }
            } ?: error("无法唯一确认 SPW 歌曲列表行调用方 TrackLazyColumn")

            val targetMethod = trackItem.target()
            val trackType = targetMethod.parameterTypes[0]
            TrackRowTargets(
                trackItemSite = Site(targetMethod, caller.owner().replace('/', '.')),
                trackType = trackType,
            )
        }

        private fun MethodModel.hasMarker(prefix: String): Boolean =
            code().orElse(null)?.any { element ->
                element is ConstantInstruction && element.constantValue().toString().startsWith(prefix)
            } == true
    }
}
