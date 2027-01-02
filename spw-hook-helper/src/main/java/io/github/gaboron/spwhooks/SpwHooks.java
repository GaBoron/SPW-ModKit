package io.github.gaboron.spwhooks;

import java.lang.classfile.MethodModel;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.reflect.*;
import java.util.*;
import java.util.function.Predicate;

/** One scope per plugin and host loader. Only successful resolutions are retained. */
public final class SpwHooks {
    public static final String VERSION = "0.2.2";
    public static final String HOST_VERSION = "1.21.0";
    public static final String CONTROLLER = "com.xuncorp.voxzen.service.PlaybackController";
    public static final String SERVICE = "com.xuncorp.voxzen.service.PlaybackService";
    public static final String MEDIA = "com.xuncorp.pisces.PiscesMediaItem";
    public static final String NAVIGATION = "com.xuncorp.voxzen.ui.navigation.AppNavigationKt";

    @FunctionalInterface
    public interface Resolver<T> {
        T find(SpwHooks host) throws Exception;
    }

    /** Identity keys allow independent plugins to reuse diagnostic names safely. */
    public static final class Point<T> {
        private final String name;
        private final Resolver<T> resolver;

        public Point(String name, Resolver<T> resolver) {
            this.name = Objects.requireNonNull(name);
            this.resolver = Objects.requireNonNull(resolver);
        }
    }

    private final ClassLoader loader;
    private final HookPointCache persistentCache;
    private final Map<Point<?>, Object> cache = new IdentityHashMap<>();

    public SpwHooks(ClassLoader loader) {
        this(loader, HookPointCache.disabled());
    }

    public SpwHooks(ClassLoader loader, HookPointCache persistentCache) {
        this.loader = Objects.requireNonNull(loader);
        this.persistentCache = Objects.requireNonNull(persistentCache);
    }

    public ClassLoader loader() { return loader; }

    public HookPointCache cache() { return persistentCache; }

    @SuppressWarnings("unchecked")
    public synchronized <T> T resolve(Point<T> point) throws ReflectiveOperationException {
        if (cache.containsKey(point)) return (T) cache.get(point);
        try {
            T result = Objects.requireNonNull(point.resolver.find(this));
            cache.put(point, result);
            return result;
        } catch (Exception | LinkageError failure) {
            throw new ReflectiveOperationException(VERSION + " / " + point.name + ": " + failure, failure);
        }
    }

    public static final Point<Class<?>> PLAYBACK = new Point<>("playback.controller",
            host -> host.loader.loadClass(CONTROLLER));

    public static final Point<Field> SERVICE_FIELD = new Point<>("playback.service", host -> {
        var service = host.loader.loadClass(SERVICE);
        var field = unique(host.loader.loadClass(CONTROLLER).getDeclaredFields(),
                f -> Modifier.isStatic(f.getModifiers()) && f.getType() == service, SERVICE);
        if (!field.trySetAccessible()) throw new IllegalAccessException(field.toString());
        return field;
    });

    public static final Point<Method> SPEED = control("getPlaybackSpeed", float.class);
    public static final Point<Method> CHANGE_SPEED = control("changeSpeed", void.class, float.class);
    public static final Point<Method> CHANGE_VOLUME = control("changeVolume", void.class, float.class);
    public static final Point<Method> QUEUE_FLOW = new Point<>("queue.flow", host -> {
        var method = host.loader.loadClass(CONTROLLER).getMethod("getPlaybackQueueState");
        if (!host.loader.loadClass("kotlinx.coroutines.flow.StateFlow").isAssignableFrom(method.getReturnType()))
            throw new NoSuchMethodException(method.toString());
        return method;
    });
    public static final Point<Method> CHANGE_MODE = new Point<>("queue.changeMode", host ->
            unique(host.loader.loadClass(CONTROLLER).getMethods(), m -> m.getName().equals("changePlaybackMode")
                    && m.getReturnType() == void.class && m.getParameterCount() == 1
                    && m.getParameterTypes()[0].isEnum(), "changePlaybackMode"));

    public static final Point<QueueLayout> QUEUE = new Point<>("queue.layout", host -> {
        var flow = host.resolve(QUEUE_FLOW);
        var state = QueueLayout.element(flow.getGenericReturnType());
        return QueueLayout.inspect(state, host.resolve(CHANGE_MODE).getParameterTypes()[0]);
    });

    public static final Point<Method> ENTRY_KEY = new Point<>("queue.entryKey", host -> {
        var entry = host.resolve(QUEUE).entry();
        var owner = host.loader.loadClass("com.xuncorp.voxzen.service.PlaybackCommand$MoveBefore");
        var method = unique(owner.getDeclaredMethods(), m -> Modifier.isStatic(m.getModifiers())
                && m.getReturnType() == String.class && Arrays.equals(m.getParameterTypes(), new Class<?>[]{entry}),
                "entry key");
        if (!method.trySetAccessible()) throw new IllegalAccessException(method.toString());
        return method;
    });

    private static Point<Method> media(String role) {
        return new Point<>("media." + role, host -> ModelFields.getter(host.loader.loadClass(MEDIA), role, String.class));
    }

    public static final Point<Method> MEDIA_ID = media("id");
    public static final Point<Method> MEDIA_PATH = media("path");
    public static final Point<Method> TITLE = media("title");
    public static final Point<Method> ARTIST = media("artist");
    public static final Point<Method> LYRICS_CLOCK = new Point<>("lyrics.clock", host -> {
        var service = host.loader.loadClass(SERVICE);
        var player = service.getMethod("getPlayer").getReturnType().getName().replace('.', '/');
        var body = unique(HostSymbols.methods(service).toArray(MethodModel[]::new),
                m -> Modifier.isStatic(m.flags().flagsMask())
                        && m.methodType().equalsString("(" + service.descriptorString() + ")J")
                        && m.code().isPresent() && HostSymbols.code(m).stream().anyMatch(op ->
                        op instanceof InvokeInstruction call
                                && call.owner().asInternalName().equals(player) && call.type().equalsString("()J")),
                "lyrics clock");
        return HostSymbols.resolve(host.loader, body);
    });

    private static Point<Method> control(String name, Class<?> result, Class<?>... parameters) {
        return new Point<>("playback." + name, host -> {
            var method = host.loader.loadClass(CONTROLLER).getMethod(name, parameters);
            if (method.getReturnType() != result || Modifier.isStatic(method.getModifiers()))
                throw new NoSuchMethodException(method.toString());
            return method;
        });
    }

    public static <T> T unique(T[] candidates, Predicate<T> predicate, String description)
            throws ReflectiveOperationException {
        var matches = Arrays.stream(candidates).filter(predicate).toList();
        if (matches.size() != 1)
            throw new ReflectiveOperationException(description + " expected one match, found " + matches.size());
        return matches.getFirst();
    }
}
