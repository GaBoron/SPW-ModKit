package io.github.gaboron.spwhooks;

import io.github.gaboron.spwhooks.navigation.DesktopDiscovery;
import io.github.gaboron.spwhooks.navigation.HostBytecodeIndex;
import io.github.gaboron.spwhooks.navigation.HostUiDiscovery;
import java.util.List;
import static io.github.gaboron.spwhooks.SpwHooks.*;

public class Verify {
    public static void main(String[] args) throws Exception {
        if (!VERSION.equals(args[0])) throw new AssertionError("version mismatch");
        MiniPlayerFixtureKt.checkMiniPlayer();
        QueueFixture.check();
        LyricFixtureKt.checkLyricStructure();
        var probe = io.github.gaboron.spwhooks.lyrics.ObjectGraphProbe.INSTANCE;
        var candidate = new Object();
        if (probe.find(List.of(candidate, candidate), 0, ignored -> true, ignored -> false) != candidate
                || probe.find(List.of(candidate, new Object()), 0, ignored -> true, ignored -> false) != null)
            throw new AssertionError("ambiguous graph match");
        CacheFixture.check();
        ArchiveScanFixture.check();
        HostVariationFixture.check();
        try {
            WorkshopLifecycle.resolve(Verify.class);
            throw new AssertionError("Unrelated Workshop implementation");
        } catch (ReflectiveOperationException expected) {
            if (!expected.getMessage().contains("Workshop plugin list")) throw expected;
        }
        var hooks = new SpwHooks(Verify.class.getClassLoader());
        var custom = new Point<>("test", host -> new Object());
        if (hooks.resolve(custom) != hooks.resolve(custom)
                || hooks.resolve(custom) == new SpwHooks(hooks.loader()).resolve(custom)) throw new AssertionError();
        for (var values : List.of(new Integer[0], new Integer[]{1, 2})) {
            try {
                hooks.resolve(new Point<>("ambiguous", h -> unique(values, v -> true, "number")));
                throw new AssertionError("unsafe match");
            } catch (ReflectiveOperationException expected) {
                if (!expected.getMessage().contains("ambiguous")) throw expected;
            }
        }
        if (args[1].isEmpty()) {
            System.out.println("No -PspwArchive supplied, skipping SPW checks");
            return;
        }
        // Keep real player classes out of the synthetic fixtures' parent loader.
        var archive = java.nio.file.Path.of(args[1]).toUri().toURL();
        try (var loader = new java.net.URLClassLoader(new java.net.URL[]{archive}, hooks.loader())) {
            verifyWorkshop(loader, args[1]);
            verifyHost(new SpwHooks(loader));
        }
    }

    private static void verifyWorkshop(ClassLoader loader, String archive) throws Exception {
        var owners = new java.util.ArrayList<String>();
        try (var jar = new java.util.jar.JarFile(archive)) {
            for (var entry : jar.stream().filter(e -> e.getName().endsWith(".class")).toList()) {
                try (var input = jar.getInputStream(entry)) {
                    var bytes = input.readAllBytes();
                    if (!new String(bytes, java.nio.charset.StandardCharsets.ISO_8859_1)
                            .contains("com/xuncorp/spw/workshop/api/WorkshopApi")) continue;
                    var model = java.lang.classfile.ClassFile.of().parse(bytes);
                    if (model.interfaces().stream().anyMatch(i -> i.asInternalName()
                            .equals("com/xuncorp/spw/workshop/api/WorkshopApi")))
                        owners.add(model.thisClass().asInternalName().replace('/', '.'));
                }
            }
        }
        var owner = SpwHooks.unique(owners.toArray(String[]::new), name -> true, "WorkshopApi owner");
        System.out.println(WorkshopLifecycle.resolve(loader.loadClass(owner)));
    }

    private static void verifyHost(SpwHooks hooks) throws Exception {
        for (var point : List.of(PLAYBACK, SERVICE_FIELD, SPEED, CHANGE_SPEED, CHANGE_VOLUME,
                QUEUE_FLOW, CHANGE_MODE, ENTRY_KEY, TITLE, ARTIST, LYRICS_CLOCK,
                AudioHooks.FILE_STREAM, AudioHooks.FILE_DECODER, AudioHooks.SOURCE,
                DesktopHooks.NAVIGATION, DesktopHooks.PLAYER_MENU))
            System.out.println(hooks.resolve(point));
        var monitor = hooks.loader().loadClass("com.xuncorp.voxzen.service.PlaybackMonitor");
        var line = QueueLayout.element(monitor.getMethod("getLyricsLine").getGenericReturnType());
        new io.github.gaboron.spwhooks.lyrics.LyricStructure(line);
        var controller = hooks.resolve(PLAYBACK);
        var device = QueueLayout.element(controller.getMethod("getOutputDevices").getGenericReturnType());
        ModelFields.getter(device, "id", String.class);
        ModelFields.getter(device, "enabled", boolean.class);
        ModelFields.getter(device, "flags", int.class);
        ModelFields.field(device, "default", boolean.class);
        new io.github.gaboron.spwhooks.audio.AudioImportTargets(hooks.loader());
        var info = controller.getMethod("getPiscesInfo").getReturnType();
        ModelFields.getter(info, "freq", int.class);
        ModelFields.getter(info, "chans", int.class);
        var exclusive = hooks.loader().loadClass("com.xuncorp.voxzen.util.AppConfig")
                .getMethod("getExclusiveProperties").getReturnType();
        ModelFields.getter(exclusive, "exclusive", boolean.class);
        var nebula = hooks.loader().loadClass("com.xuncorp.nebula.Nebula");
        var entry = unique(nebula.getMethods(), m -> m.getParameterCount() == 1
                && m.getParameterTypes()[0] == String.class
                && HostSymbols.hasType(m.getReturnType(), "Lcom/xuncorp/nebula/LibraryEntry;"), "library").getReturnType();
        ModelFields.getter(entry, "fields", java.util.Map.class);
        var audio = unique(entry.getMethods(), m -> HostSymbols.hasType(m.getReturnType(),
                "Lcom/xuncorp/nebula/AudioInfo;"), "info").getReturnType();
        ModelFields.getter(audio, "sampleRate", int.class);
        ModelFields.getter(audio, "bitsPerSample", int.class);
        ModelFields.getter(audio, "bitrate", long.class);
        ModelFields.field(audio, "channels", int.class);
        ModelFields.field(audio, "codec", String.class);
        var mix = io.github.gaboron.spwhooks.audio.MixTargets.INSTANCE.resolve(
                io.github.gaboron.spwhooks.audio.MixTargets.INSTANCE.archive(hooks.loader()), hooks.loader());
        if (!mix.getId().equals(hooks.resolve(MEDIA_ID))) throw new AssertionError("mix identity");
        var archive = io.github.gaboron.spwhooks.audio.MixTargets.INSTANCE.archive(hooks.loader());
        var index = HostBytecodeIndex.read(archive.toPath());
        HostUiDiscovery.discover(index);
        DesktopDiscovery.discoverUi(index);
        DesktopDiscovery.discoverState(index, hooks.loader());
        DesktopDiscovery.discoverModeControl(index);
        DesktopDiscovery.discoverQueueControl(index);
        DesktopDiscovery.discoverPlayerMenu(index);
        io.github.gaboron.spwhooks.lyrics.NativeLyricsTarget.Companion.discover(archive, HookPointCache.disabled());
        var nativePlayer = io.github.gaboron.spwhooks.compose.NativePlayerTarget.Companion.discover(archive);
        if (nativePlayer.getMoreMenu() == null) throw new AssertionError("missing moreMenu");
        System.out.println("Native moreMenu " + nativePlayer.getMoreMenu());
        io.github.gaboron.spwhooks.compose.HostPlayerTarget.discover(archive.toPath());
        var sidebar = io.github.gaboron.spwhooks.compose.SidebarSymbols.Companion.resolve(hooks.loader());
        System.out.println("Sidebar caller " + sidebar.getRowCaller());
        var reload = new io.github.gaboron.spwhooks.lyrics.LyricsReloadTarget(
                hooks.loader().loadClass("com.xuncorp.voxzen.service.PlaybackLyricsLoader"));
        System.out.println("Lyrics reload " + reload.getReload());
        var submenu = io.github.gaboron.spwhooks.compose.PlayerPopupsKt.lyricsSubmenu(
                hooks.loader().loadClass("com.xuncorp.spw.workshop.api.WorkshopApi"));
        System.out.println("Lyrics submenu " + submenu);
        var api = hooks.loader().loadClass("com.xuncorp.spw.workshop.api.WorkshopApi");
        var search = io.github.gaboron.spwhooks.library.LibrarySearchTargets.Companion.resolve(api);
        if (search.getPoints().size() < 8) {
            throw new AssertionError("library search targets: " + search.getPoints().size());
        }
        System.out.println("Library search points " + search.getPoints().size());
        var trackQueue = io.github.gaboron.spwhooks.queue.TrackQueueActions.Companion.resolve(api);
        System.out.println("Track queue actions " + trackQueue);
        var balance = new io.github.gaboron.spwhooks.audio.ReplayGainBindings(hooks.loader());
        System.out.println(balance.getApplied() + " -> " + balance.getGain());
        for (var event : HostEvent.values()) event.resolve(hooks.loader());
        System.out.println("Verified " + HostEvent.values().length + " host events");
        var media = hooks.loader().loadClass(MEDIA).getConstructors()[0]
                .newInstance("id", "title", "artist", "album", "albumArtist", "path");
        for (var field : java.util.Map.of(MEDIA_ID, "id", TITLE, "title", ARTIST, "artist", MEDIA_PATH, "path").entrySet())
            if (!field.getValue().equals(hooks.resolve(field.getKey()).invoke(media))) throw new AssertionError(field);
        var q = hooks.resolve(QUEUE);
        var mode = q.mode().getReturnType().getEnumConstants()[0];
        var a = q.entry().getConstructors()[0].newInstance(7, "A");
        var b = q.entry().getConstructors()[0].newInstance(8, "B");
        var state = q.state().getConstructors()[0].newInstance(mode, List.of(a,b), 0, List.of(b,a), 1, true);
        if (q.mode().invoke(state) != mode || !q.original().invoke(state).equals(List.of(a,b))
                || !q.shuffled().invoke(state).equals(List.of(b,a)) || (int) q.index().invoke(state) != 0
                || (int) q.shuffledIndex().invoke(state) != 1 || !(boolean) q.ready().invoke(state)
                || (int) q.slot().invoke(a) != 7 || !"B".equals(q.media().invoke(b))) throw new AssertionError(q);
    }
}
