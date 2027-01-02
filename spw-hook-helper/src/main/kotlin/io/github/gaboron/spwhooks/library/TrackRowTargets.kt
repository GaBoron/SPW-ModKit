package io.github.gaboron.spwhooks.library

import io.github.gaboron.spwhooks.HostSymbols
import io.github.gaboron.spwhooks.Members
import io.github.gaboron.spwhooks.compose.DesktopUi
import io.github.gaboron.spwhooks.compose.Site
import java.lang.classfile.MethodModel
import java.lang.classfile.instruction.ConstantInstruction
import java.lang.reflect.Method

class TrackRowTargets internal constructor(
    val trackItemSite: Site,
    val trackType: Class<*>,
    val scopeFactoryMethod: Method,
    private val isHoverMethod: Method,
) {
    fun isRowHovered(scope: Any): Boolean = isHoverMethod.invoke(scope) as Boolean

    companion object {
        private const val TRACK_ITEM_MARKER = "com.xuncorp.voxzen.ui.screen.track.TrackItem ("
        private const val TRACK_LAZY_ANON_MARKER = "com.xuncorp.voxzen.ui.screen.track.TrackLazyColumn.<anonymous> ("
        private const val TRACK_LAZY_CONTENT_ANON_MARKER =
            "com.xuncorp.voxzen.ui.screen.track.TrackLazyColumnContent.<anonymous>."
        private const val SCOPE_FACTORY_MARKER =
            "com.xuncorp.voxzen.ui.component.lazy.SelectableLazyItemScope ("
        private const val TRACK_ITEM_PREFIX = "(Lcom/xuncorp/voxzen/data/entity/Track;Landroidx/compose/ui/Modifier;"
        private const val CHECK_ICON_OWNER = "com/moriafly/salt/ui/icons/CheckKt"
        private const val SELECTABLE_SCOPE_META = "Lcom/xuncorp/voxzen/ui/component/lazy/SelectableLazyItemScope;"
        private const val SCOPE_FACTORY_PREFIX = "(Landroidx/compose/foundation/lazy/LazyItemScope;ZZZ"

        fun resolve(host: Class<*>): TrackRowTargets {
            val loader = host.classLoader
            val trackUi = DesktopUi(host, "screen.track")
            val trackItem = with(trackUi) {
                methods.singleOrNull { method ->
                    method.methodType().stringValue().startsWith(TRACK_ITEM_PREFIX) &&
                        method.hasMarker(TRACK_ITEM_MARKER)
                } ?: error("无法唯一确认 SPW 歌曲行组件 TrackItem")
            }
            val itemOwner = with(trackUi) { trackItem.owner() }
            val itemName = trackItem.methodName().stringValue()
            val itemDescriptor = trackItem.methodType().stringValue()

            val caller = with(trackUi) {
                methods.singleOrNull { method ->
                    method.hasMarker(TRACK_LAZY_ANON_MARKER) &&
                        method.calls().any { call ->
                            call.owner().asInternalName() == itemOwner &&
                                call.name().equalsString(itemName) &&
                                call.type().equalsString(itemDescriptor)
                        }
                } ?: error("无法唯一确认 SPW 歌曲列表行调用方 TrackLazyColumn")
            }

            val rowWrapperModel = with(trackUi) {
                methods.singleOrNull { method ->
                    method.hasMarker(TRACK_LAZY_CONTENT_ANON_MARKER) &&
                        method.calls().any { it.owner().asInternalName() == CHECK_ICON_OWNER && it.name().equalsString("getCheck") }
                } ?: error("无法唯一确认 SPW 歌曲列表行作用域 TrackLazyColumnContent")
            }

            val rowWrapper = with(trackUi) { rowWrapperModel.target() }
            val scopeType = rowWrapper.parameterTypes.singleOrNull { type ->
                HostSymbols.hasType(type, SELECTABLE_SCOPE_META)
            } ?: error("无法唯一确认 SelectableLazyItemScope 参数类型")

            val scopeInternal = scopeType.name.replace('.', '/')
            val calls = with(trackUi) { rowWrapperModel.calls() }
            val checkCallIdx = calls.indexOfFirst {
                it.owner().asInternalName() == CHECK_ICON_OWNER && it.name().equalsString("getCheck")
            }
            val scopeBoolCalls = calls.filter {
                it.owner().asInternalName() == scopeInternal && it.type().equalsString("()Z")
            }
            val distinctNames = scopeBoolCalls.map { it.name().stringValue() }.distinct()
            check(distinctNames.size == 2) {
                "无法唯一区分 SelectableLazyItemScope.isSelected 与 isHover（找到 ${distinctNames.size} 个布尔方法）"
            }
            val selectedName = calls.subList(0, checkCallIdx)
                .lastOrNull { it.owner().asInternalName() == scopeInternal && it.type().equalsString("()Z") }
                ?.name()?.stringValue()
                ?: error("无法定位 Check 图标前的 isSelected 调用")
            val hoverName = distinctNames.single { it != selectedName }
            val isHoverMethod = Members.method(loader, scopeInternal, hoverName, "()Z")

            val componentUi = DesktopUi(host, "component.lazy")
            val scopeFactoryMethod = with(componentUi) {
                val expectedReturn = ")L$scopeInternal;"
                val factoryModel = methods.singleOrNull { method ->
                    val desc = method.methodType().stringValue()
                    desc.startsWith(SCOPE_FACTORY_PREFIX) &&
                        desc.endsWith(expectedReturn) &&
                        method.hasMarker(SCOPE_FACTORY_MARKER)
                } ?: error("无法唯一确认 SelectableLazyItemScope 工厂方法")
                factoryModel.target()
            }

            val targetMethod = with(trackUi) { trackItem.target() }
            val trackType = targetMethod.parameterTypes[0]
            return TrackRowTargets(
                trackItemSite = Site(targetMethod, with(trackUi) { caller.owner() }.replace('/', '.')),
                trackType = trackType,
                scopeFactoryMethod = scopeFactoryMethod,
                isHoverMethod = isHoverMethod,
            )
        }

        private fun MethodModel.hasMarker(prefix: String): Boolean =
            code().orElse(null)?.any { element ->
                element is ConstantInstruction && element.constantValue().toString().startsWith(prefix)
            } == true
    }
}
