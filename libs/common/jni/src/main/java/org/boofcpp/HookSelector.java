package org.boofcpp;

import boofcv.override.BOverrideUnsupportedException;
import boofcv.struct.image.ImageBase;
import boofcv.struct.image.ImageGray;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;

/// Registers the hooks of BoofCPP libraries, using each only where saved benchmark times, [HookTimes], show it's
/// faster on this machine. Each hook field in the times starts as null, BoofCV's Java code, then the libraries are
/// registered in the order given, as their own initialize() would, e.g.
///
///     HookSelector.initialize(new ConfigHookSelection(), times, BoofCPPStrict.LIBRARY, BoofCPPFast.LIBRARY);
///
/// After a library registers its hooks, each hook field it changed is decided for every image type and thread count
/// in its times:
///
///     cases = its times with that image type, thread count and values of the key parameters: each op and other
///             parameters
///     speedup of a case = Java's time / the library's time
///     slower = speedups below minSpeedup
///     not used if any case is slower (ANY_SLOWER) or if every case is (ALL_SLOWER)
///
/// A hook's key parameters, e.g. block matching's error type, are those in [HookTimes#keys] if the library reads their
/// values from a call, see [HookLibrary#keys]. A call uses the thread count in the times closest to
/// NativeConcurrency's, the lower one if two are as close, the image type of its first image or image class, and its
/// key values. Times without an image type count for every image type that has none of its own with the same key
/// values. Times without one of the key parameters are left out. Where a library isn't used, the hook it replaced is,
/// e.g. strict's for fast, or BoofCV's Java code if it replaced none. A library is used wherever there are no times,
/// and a hook without times is kept.
///
/// Every library is compared with Java, so a library like fast that passes some image types to the hook it replaced
/// is judged by that hook's times for them.
///
/// A hook used for only some cases is wrapped in a proxy of its interface, which picks the library or the hook it
/// replaced on each call. When the replaced hook is Java's code, the proxy throws, so BoofCV runs Java
public class HookSelector {
    /// What was decided for a hook a library registered
    public static class Decision {
        /// The hook field, e.g. boofcv.alg.filter.blur.BOverrideBlurImageOps.mean
        public final String hook;
        public final String library;
        /// True if it's used for at least one image type and thread count
        public final boolean kept;
        /// The image types and thread counts it isn't used for, e.g. "type=F64 threads=32". Image types without
        /// their own times are "type=*"
        public final List<String> notUsed;
        /// Its speedup in each case, by op, parameters and threads. Empty if there were no times
        public final Map<String, Double> speedups;

        Decision( String hook, String library, boolean kept, List<String> notUsed, Map<String, Double> speedups ) {
            this.hook = hook;
            this.library = library;
            this.kept = kept;
            this.notUsed = notUsed;
            this.speedups = speedups;
        }

        @Override public String toString() {
            String use = !kept ? " removed " : notUsed.isEmpty() ? " kept " : " kept except " + notUsed + " ";
            return library + " " + hook + use + speedups;
        }
    }

    /// Image type of times without one, which counts for every image type without its own
    static final String ANY_IMAGE_TYPE = "*";

    /// Registers the libraries' hooks and returns what was decided for each hook in 'times'
    public static List<Decision> initialize( ConfigHookSelection config, HookTimes times,
                                             HookLibrary... libraries ) {
        config.checkValidity();
        Map<String, Field> fields = new LinkedHashMap<>();
        for (HookTimes.Time t : times.times)
            fields.computeIfAbsent(t.hook, HookSelector::field);
        for (Field f : fields.values())
            set(f, null);

        List<String> mismatches = times.mismatches(libraries);
        if (!mismatches.isEmpty()) {
            String message = "The hook times weren't measured with this machine and build: " +
                    String.join("; ", mismatches);
            switch (config.onMismatch) {
                case THROW: throw new IllegalArgumentException(message);
                case SKIP_FILE:
                    System.err.println(message + ". Every hook is kept");
                    for (HookLibrary library : libraries)
                        library.initialize.run();
                    return List.of();
                case USE_ANYWAY: System.err.println(message + ". They're used anyway"); break;
            }
        }

        List<Decision> decisions = new ArrayList<>();
        for (HookLibrary library : libraries) {
            Map<String, Object> before = new HashMap<>();
            for (Map.Entry<String, Field> e : fields.entrySet())
                before.put(e.getKey(), get(e.getValue()));
            library.initialize.run();
            for (Map.Entry<String, Field> e : fields.entrySet()) {
                String hook = e.getKey();
                Object replaced = before.get(hook);
                Object own = get(e.getValue());
                if (own == replaced)
                    continue;
                Function<Object[], Map<String, String>> keys = library.keys.get(hook);
                List<String> keyNames = keys == null ? List.of() : times.keys.getOrDefault(hook, List.of());
                Map<String, Double> speedups = new LinkedHashMap<>();
                Choice choice = choose(config, times, hook, library.name, keyNames, speedups);
                List<String> notUsed = choice.notUsed();
                boolean removed = choice.usedNowhere();
                if (removed)
                    set(e.getValue(), replaced);
                else if (!notUsed.isEmpty())
                    set(e.getValue(), proxy(e.getValue().getType(), own, replaced, choice, keys));
                decisions.add(new Decision(hook, library.name, !removed, notUsed, speedups));
            }
        }
        return decisions;
    }

    /// Whether a library is used for each group of a hook's times, by key values and image type, at each thread count
    static class Choice {
        /// Thread counts in the times, in increasing order
        final int[] threads;
        /// The hook's key parameters
        final List<String> keyNames;
        /// For each group, e.g. "error=SAD type=U8", whether it's used at each of 'threads'. A group without a time at
        /// a thread count is used there
        final Map<String, boolean[]> used = new TreeMap<>();

        Choice( int[] threads, List<String> keyNames ) {
            this.threads = threads;
            this.keyNames = keyNames;
        }

        /// Whether the library is used for the key values 'keys', an image type, e.g. "U8", and 'threadCount' threads
        boolean isUsed( Map<String, String> keys, String imageType, int threadCount ) {
            boolean[] u = used.get(group(keyNames, keys, imageType));
            if (u == null)
                u = used.get(group(keyNames, keys, ANY_IMAGE_TYPE));
            return u == null || u[closestThreadKnot(threadCount)];
        }

        /// Index of the thread count closest to 'count', the lower one if two are as close
        int closestThreadKnot( int count ) {
            int best = 0;
            for (int i = 1; i < threads.length; i++) {
                if (Math.abs(threads[i] - count) < Math.abs(threads[best] - count))
                    best = i;
            }
            return best;
        }

        List<String> notUsed() {
            List<String> found = new ArrayList<>();
            for (Map.Entry<String, boolean[]> e : used.entrySet()) {
                for (int i = 0; i < threads.length; i++) {
                    if (!e.getValue()[i])
                        found.add(e.getKey() + " threads=" + threads[i]);
                }
            }
            return found;
        }

        /// True if no call can use the library: it's slower in every case, none of the times has an image type, so no
        /// image type falls back to being used, and there are no key parameters, whose other values would be
        boolean usedNowhere() {
            String any = group(keyNames, Map.of(), ANY_IMAGE_TYPE);
            if (!keyNames.isEmpty() || used.size() != 1 || !used.containsKey(any))
                return false;
            for (boolean u : used.get(any)) {
                if (u)
                    return false;
            }
            return true;
        }
    }

    /// Decides where the library is used, and adds its speedup in each case to 'speedups'
    static Choice choose( ConfigHookSelection config, HookTimes times, String hook, String library,
                          List<String> keyNames, Map<String, Double> speedups ) {
        var counts = new TreeSet<Integer>();
        Map<String, Double> java = new HashMap<>();
        for (HookTimes.Time t : times.times) {
            if (!t.hook.equals(hook))
                continue;
            counts.add(t.threads);
            if (t.impl.equals("java"))
                java.put(t.op + " " + t.params + " threads=" + t.threads, t.milliseconds);
        }
        var choice = new Choice(counts.stream().mapToInt(Integer::intValue).toArray(), keyNames);

        // Number of cases and of slower cases, by group, at each thread count
        Map<String, int[]> cases = new HashMap<>();
        Map<String, int[]> slower = new HashMap<>();
        for (HookTimes.Time t : times.times) {
            String key = t.op + " " + t.params + " threads=" + t.threads;
            if (!t.hook.equals(hook) || !t.impl.equals(library) || !java.containsKey(key))
                continue;
            double speedup = java.get(key)/t.milliseconds;
            speedups.put(key, speedup);
            Map<String, String> params = params(t.params);
            if (!params.keySet().containsAll(keyNames))
                continue;
            String group = group(keyNames, params, typeParam(t.params));
            int index = choice.closestThreadKnot(t.threads);
            cases.computeIfAbsent(group, k -> new int[choice.threads.length])[index]++;
            if (speedup < config.minSpeedup)
                slower.computeIfAbsent(group, k -> new int[choice.threads.length])[index]++;
        }
        for (Map.Entry<String, int[]> e : cases.entrySet()) {
            int[] s = slower.getOrDefault(e.getKey(), new int[choice.threads.length]);
            boolean[] used = new boolean[choice.threads.length];
            for (int i = 0; i < used.length; i++) {
                int n = e.getValue()[i];
                used[i] = n == 0 ||
                        (config.rule == ConfigHookSelection.Rule.ANY_SLOWER ? s[i] == 0 : s[i] < n);
            }
            choice.used.put(e.getKey(), used);
        }
        return choice;
    }

    /// The group of times with 'keys' values of the parameters 'names' and an image type, e.g. "error=SAD type=U8"
    static String group( List<String> names, Map<String, String> keys, String imageType ) {
        var out = new StringBuilder();
        for (String name : names)
            out.append(name).append('=').append(keys.get(name)).append(' ');
        return out.append("type=").append(imageType).toString();
    }

    /// An op's parameters, e.g. {radius: 5, type: U8} from "radius=5 type=U8"
    static Map<String, String> params( String params ) {
        Map<String, String> found = new HashMap<>();
        for (String p : params.split(" ")) {
            int split = p.indexOf('=');
            if (split > 0)
                found.put(p.substring(0, split), p.substring(split + 1));
        }
        return found;
    }

    /// The image type in an op's parameters, e.g. "U8" from "radius=5 type=U8", or [#ANY_IMAGE_TYPE] if there's none
    static String typeParam( String params ) {
        for (String p : params.split(" ")) {
            if (p.startsWith("type="))
                return p.substring(5);
        }
        return ANY_IMAGE_TYPE;
    }

    /// Image type of a call: its first image, or class of an image, as the benchmarks name it, e.g. "U8" for GrayU8.
    /// [#ANY_IMAGE_TYPE] if it has neither
    static String typeOf( Object[] args ) {
        if (args == null)
            return ANY_IMAGE_TYPE;
        for (Object a : args) {
            if (a instanceof ImageBase)
                return TYPE_NAMES.get(a.getClass());
            if (a instanceof Class && ImageBase.class.isAssignableFrom((Class<?>)a))
                return TYPE_NAMES.get((Class<?>)a);
        }
        return ANY_IMAGE_TYPE;
    }

    private static final ClassValue<String> TYPE_NAMES = new ClassValue<>() {
        @Override protected String computeValue( Class<?> type ) {
            String name = type.getSimpleName();
            return ImageGray.class.isAssignableFrom(type) && name.startsWith("Gray") ? name.substring(4) : name;
        }
    };

    /// Hook of interface 'type' that calls 'own' where 'choice' uses it, and otherwise 'replaced', or if that's null
    /// throws so BoofCV runs Java. 'keys' reads a call's key values, and is null without key parameters
    static Object proxy( Class<?> type, Object own, Object replaced, Choice choice,
                         Function<Object[], Map<String, String>> keys ) {
        InvocationHandler handler = ( proxy, method, args ) -> {
            if (method.getDeclaringClass() == Object.class)
                return objectMethod(proxy, method, args);
            Map<String, String> values = choice.keyNames.isEmpty() ? Map.of() : keys.apply(args);
            Object target = choice.isUsed(values, typeOf(args), NativeConcurrency.getMaxThreads()) ? own : replaced;
            if (target == null)
                throw UseJava.INSTANCE;
            try {
                return method.invoke(target, args);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        };
        return Proxy.newProxyInstance(type.getClassLoader(), new Class[]{type}, handler);
    }

    private static Object objectMethod( Object proxy, Method method, Object[] args ) {
        switch (method.getName()) {
            case "equals": return proxy == args[0];
            case "hashCode": return System.identityHashCode(proxy);
            default: return "HookSelector proxy of " + proxy.getClass().getInterfaces()[0].getName();
        }
    }

    /// Thrown so BoofCV runs its Java code. Without a stack trace, since it's thrown on every such call
    static class UseJava extends BOverrideUnsupportedException {
        static final UseJava INSTANCE = new UseJava();

        private UseJava() {
            super("HookSelector uses BoofCV's Java code here", null, false, false);
        }
    }

    private static Field field( String hook ) {
        int split = hook.lastIndexOf('.');
        try {
            return Class.forName(hook.substring(0, split)).getField(hook.substring(split + 1));
        } catch (ReflectiveOperationException | RuntimeException e) {
            throw new IllegalArgumentException("Unknown hook field " + hook, e);
        }
    }

    private static Object get( Field field ) {
        try {
            return field.get(null);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void set( Field field, Object value ) {
        try {
            field.set(null, value);
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }
}
