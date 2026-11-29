package org.boofcpp;

import boofcv.BoofVersion;
import boofcv.alg.filter.blur.BOverrideBlurImageOps;
import boofcv.override.BOverrideManager;
import boofcv.struct.image.GrayF32;
import boofcv.struct.image.GrayU16;
import boofcv.struct.image.GrayU8;
import boofcv.struct.image.ImageGray;
import boofcv.struct.image.ImageType;
import boofcv.struct.image.Planar;
import org.boofcpp.testing.BoofCPPStandardJUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class TestHookSelector extends BoofCPPStandardJUnit {
    static final String MEAN = "boofcv.alg.filter.blur.BOverrideBlurImageOps.mean";
    static final int THREADS = NativeConcurrency.getMaxThreads();

    /// Names of the stand-in hooks called, in order
    final List<String> calls = new ArrayList<>();

    // Stand-ins for the hooks of a strict and a fast library
    final BOverrideBlurImageOps.Mean strictMean = hook(BOverrideBlurImageOps.Mean.class, "strict");
    final BOverrideBlurImageOps.Mean fastMean = hook(BOverrideBlurImageOps.Mean.class, "fast");
    final BOverrideBlurImageOps.Gaussian strictGaussian = hook(BOverrideBlurImageOps.Gaussian.class, "strict");
    final HookLibrary strict = new HookLibrary("strict", () -> {
        BOverrideBlurImageOps.mean = strictMean;
        BOverrideBlurImageOps.gaussian = strictGaussian;
    }, () -> "strict build");
    final HookLibrary fast = new HookLibrary("fast", () -> BOverrideBlurImageOps.mean = fastMean, () -> "fast build");

    @AfterEach void clean() {
        BOverrideManager.clear();
        NativeConcurrency.setMaxThreads(THREADS);
    }

    @SuppressWarnings("unchecked")
    <T> T hook( Class<T> type, String name ) {
        return (T)Proxy.newProxyInstance(type.getClassLoader(), new Class[]{type}, ( p, m, a ) -> {
            calls.add(name);
            return null;
        });
    }

    /// Metadata matching this machine and build for java, strict and fast, then the times
    static HookTimes times( String... lines ) throws IOException {
        var text = new StringBuilder();
        for (String impl : new String[]{"java", "strict", "fast"}) {
            text.append("library,").append(impl).append(",platform,").append(MachineInfo.platform()).append('\n');
            text.append("library,").append(impl).append(",boofcv_sha,").append(BoofVersion.GIT_SHA).append('\n');
            text.append("library,").append(impl).append(",boofcpp_sha,").append(BoofCPPVersion.GIT_SHA).append('\n');
        }
        text.append("library,strict,native.strict,strict build\nlibrary,fast,native.fast,fast build\n");
        for (String line : lines)
            text.append(line).append('\n');
        return TestHookTimes.parse(text.toString());
    }

    static String time( String impl, String type, int threads, double ms ) {
        return time(impl, "type=" + type, "Blur.mean", threads, ms);
    }

    static String time( String impl, String params, String op, int threads, double ms ) {
        return "time," + MEAN + "," + op + "," + params + "," + threads + "," + impl + "," + ms;
    }

    /// Calls the mean hook through BoofCV with an image of 'type'. Returns the stand-in hook it called, or "java" if
    /// BoofCV would run its Java code
    <T extends ImageGray<T>> String mean( Class<T> type ) {
        return mean(type, 1);
    }

    <T extends ImageGray<T>> String mean( Class<T> type, int radius ) {
        calls.clear();
        T image = ImageType.single(type).createImage(4, 3);
        boolean processed = BOverrideBlurImageOps.invokeNativeMean(image, image.createSameShape(), radius, radius,
                null);
        assertEquals(processed ? 1 : 0, calls.size());
        return processed ? calls.get(0) : "java";
    }

    /// U8 is faster than Java and F32 slower, so strict is used only for U8 and the types without times. Gaussian
    /// has no times, so it's kept
    @Test void imageType() throws IOException {
        NativeConcurrency.setMaxThreads(1);
        HookTimes times = times(time("java", "U8", 1, 10), time("strict", "U8", 1, 5),
                time("java", "F32", 1, 10), time("strict", "F32", 1, 9.8));
        List<HookSelector.Decision> decisions = HookSelector.initialize(new ConfigHookSelection(), times, strict);
        assertEquals("strict", mean(GrayU8.class));
        assertEquals("java", mean(GrayF32.class));
        assertEquals("strict", mean(GrayU16.class));
        assertSame(strictGaussian, BOverrideBlurImageOps.gaussian);

        assertEquals(1, decisions.size());
        assertTrue(decisions.get(0).kept);
        assertEquals(List.of("type=F32 threads=1"), decisions.get(0).notUsed);
        assertEquals(2, decisions.get(0).speedups.size());
    }

    /// Within an image type and thread count, one case slower: ANY_SLOWER doesn't use the library, ALL_SLOWER does.
    /// A library used everywhere is registered as it is, without a proxy
    @Test void rule() throws IOException {
        NativeConcurrency.setMaxThreads(1);
        HookTimes times = times(time("java", "radius=1 type=U8", "Blur.mean", 1, 10),
                time("strict", "radius=1 type=U8", "Blur.mean", 1, 5),
                time("java", "radius=9 type=U8", "Blur.mean", 1, 10),
                time("strict", "radius=9 type=U8", "Blur.mean", 1, 9.8));
        var config = new ConfigHookSelection();
        HookSelector.initialize(config, times, strict);
        assertEquals("java", mean(GrayU8.class));

        config.rule = ConfigHookSelection.Rule.ALL_SLOWER;
        List<HookSelector.Decision> decisions = HookSelector.initialize(config, times, strict);
        assertSame(strictMean, BOverrideBlurImageOps.mean);
        assertTrue(decisions.get(0).notUsed.isEmpty());
    }

    /// Times without an image type count for every type without its own. Slower in all of them, the hook is removed
    @Test void withoutImageType() throws IOException {
        NativeConcurrency.setMaxThreads(1);
        HookTimes times = times(time("java", "", "Blur.mean", 1, 10), time("strict", "", "Blur.mean", 1, 12));
        List<HookSelector.Decision> decisions = HookSelector.initialize(new ConfigHookSelection(), times, strict);
        assertNull(BOverrideBlurImageOps.mean);
        assertFalse(decisions.get(0).kept);

        times = times(time("java", "", "Blur.mean", 1, 10), time("strict", "", "Blur.mean", 1, 12),
                time("java", "U8", 1, 10), time("strict", "U8", 1, 5));
        HookSelector.initialize(new ConfigHookSelection(), times, strict);
        assertEquals("strict", mean(GrayU8.class));
        assertEquals("java", mean(GrayF32.class));
    }

    /// With radius a key parameter, each radius is decided on its own, times of any image type count for every type
    /// with that radius, and a radius without times uses the library. A library that can't read the radius from a
    /// call decides by image type alone
    @Test void keys() throws IOException {
        NativeConcurrency.setMaxThreads(1);
        HookTimes times = times("key," + MEAN + ",radius",
                time("java", "radius=1 type=U8", "Blur.mean", 1, 10),
                time("strict", "radius=1 type=U8", "Blur.mean", 1, 5),
                time("java", "radius=2 type=U8", "Blur.mean", 1, 10),
                time("strict", "radius=2 type=U8", "Blur.mean", 1, 12),
                time("java", "radius=3 type=*", "Blur.mean", 1, 10),
                time("strict", "radius=3 type=*", "Blur.mean", 1, 12));
        var keyed = new HookLibrary("strict", strict.initialize, strict.buildInfo,
                Map.of(MEAN, args -> Map.of("radius", args[2].toString())));
        List<HookSelector.Decision> decisions = HookSelector.initialize(new ConfigHookSelection(), times, keyed);
        assertEquals("strict", mean(GrayU8.class, 1));
        assertEquals("java", mean(GrayU8.class, 2));
        assertEquals("java", mean(GrayF32.class, 3));
        assertEquals("strict", mean(GrayU8.class, 4));
        assertEquals(List.of("radius=2 type=U8 threads=1", "radius=3 type=* threads=1"), decisions.get(0).notUsed);

        HookSelector.initialize(new ConfigHookSelection(), times, strict);
        assertEquals("java", mean(GrayU8.class, 1));
        assertEquals("java", mean(GrayF32.class, 1));
    }

    /// Every library is compared with Java: fast is kept though it's slower than strict. Where fast is slower than
    /// Java, strict's hook, which fast replaced, is used
    @Test void layered() throws IOException {
        NativeConcurrency.setMaxThreads(1);
        HookTimes times = times(time("java", "U8", 1, 10), time("strict", "U8", 1, 2), time("fast", "U8", 1, 5));
        HookSelector.initialize(new ConfigHookSelection(), times, strict, fast);
        assertSame(fastMean, BOverrideBlurImageOps.mean);

        times = times(time("java", "U8", 1, 10), time("strict", "U8", 1, 2), time("fast", "U8", 1, 12),
                time("java", "F32", 1, 10), time("strict", "F32", 1, 2), time("fast", "F32", 1, 5),
                time("java", "U16", 1, 10), time("strict", "U16", 1, 12), time("fast", "U16", 1, 12));
        HookSelector.initialize(new ConfigHookSelection(), times, strict, fast);
        assertEquals("strict", mean(GrayU8.class));
        assertEquals("fast", mean(GrayF32.class));
        assertEquals("java", mean(GrayU16.class));
    }

    /// Each call uses the times of the thread count closest to NativeConcurrency's, the lower one if two are as close
    @Test void threads() throws IOException {
        HookTimes times = times(time("java", "U8", 1, 10), time("strict", "U8", 1, 5),
                time("java", "U8", 9, 2), time("strict", "U8", 9, 4));
        HookSelector.initialize(new ConfigHookSelection(), times, strict);
        NativeConcurrency.setMaxThreads(1);
        assertEquals("strict", mean(GrayU8.class));
        NativeConcurrency.setMaxThreads(5);
        assertEquals("strict", mean(GrayU8.class));
        NativeConcurrency.setMaxThreads(6);
        assertEquals("java", mean(GrayU8.class));
        NativeConcurrency.setMaxThreads(32);
        assertEquals("java", mean(GrayU8.class));
    }

    /// An image, or the class of one, as the benchmarks name its type. Other images keep their class name
    @Test void typeOf() {
        assertEquals("U8", HookSelector.typeOf(new Object[]{1, new GrayU8(1, 1)}));
        assertEquals("F32", HookSelector.typeOf(new Object[]{"config", GrayF32.class, GrayU8.class}));
        assertEquals("Planar", HookSelector.typeOf(new Object[]{new Planar<>(GrayU8.class, 1, 1, 1)}));
        assertEquals("*", HookSelector.typeOf(new Object[]{1, "a"}));
        assertEquals("*", HookSelector.typeOf(null));
        assertEquals("U8", HookSelector.typeParam("radius=5 type=U8"));
        assertEquals("*", HookSelector.typeParam("radius=5"));
    }

    /// Times of another build: THROW throws, SKIP_FILE keeps every hook, USE_ANYWAY decides from them anyway
    @Test void mismatch() throws IOException {
        HookTimes times = times(time("java", "U8", 1, 10), time("strict", "U8", 1, 20));
        times.metadata.get("strict").put("native.strict", "another build");
        NativeConcurrency.setMaxThreads(1);
        var config = new ConfigHookSelection();
        var e = assertThrows(IllegalArgumentException.class, () -> HookSelector.initialize(config, times, strict));
        assertTrue(e.getMessage().contains("native.strict"), e.getMessage());
        assertNull(BOverrideBlurImageOps.mean);

        config.onMismatch = ConfigHookSelection.OnMismatch.SKIP_FILE;
        HookSelector.initialize(config, times, strict);
        assertSame(strictMean, BOverrideBlurImageOps.mean);

        BOverrideManager.clear();
        config.onMismatch = ConfigHookSelection.OnMismatch.USE_ANYWAY;
        HookSelector.initialize(config, times, strict);
        assertEquals("java", mean(GrayU8.class));
    }

    @Test void checkValidity() {
        var config = new ConfigHookSelection();
        config.minSpeedup = 0;
        assertThrows(IllegalArgumentException.class, config::checkValidity);
    }
}
