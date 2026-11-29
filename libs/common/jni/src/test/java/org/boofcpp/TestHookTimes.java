package org.boofcpp;

import org.boofcpp.testing.BoofCPPStandardJUnit;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class TestHookTimes extends BoofCPPStandardJUnit {
    static HookTimes parse( String text ) throws IOException {
        return HookTimes.load(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
    }

    /// Comments and blank lines are skipped, a library's value keeps its commas, and key parameters are split
    @Test void load() throws IOException {
        HookTimes found = parse("# comment\n\nlibrary,strict,native.strict,GCC 13, Release, -O3\n" +
                "key,a.B.match,error variant\ntime,a.B.mean,Blur.mean,type=U8 radius=5,4,strict,2.5\n");
        assertEquals("GCC 13, Release, -O3", found.metadata.get("strict").get("native.strict"));
        assertEquals(List.of("error", "variant"), found.keys.get("a.B.match"));
        HookTimes.Time t = found.times.get(0);
        assertEquals("a.B.mean", t.hook);
        assertEquals("Blur.mean", t.op);
        assertEquals("type=U8 radius=5", t.params);
        assertEquals(4, t.threads);
        assertEquals("strict", t.impl);
        assertEquals(2.5, t.milliseconds);
    }

    /// A malformed line names its line number
    @Test void badLine() {
        var e = assertThrows(IllegalArgumentException.class, () -> parse("# ok\ntime,a.B.c,op,,1,strict\n"));
        assertTrue(e.getMessage().startsWith("Line 2"), e.getMessage());
        assertThrows(IllegalArgumentException.class, () -> parse("speed,a\n"));
    }
}
