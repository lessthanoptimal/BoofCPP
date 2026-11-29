package org.boofcpp;

import org.boofcpp.testing.BoofCPPStandardJUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class TestNativeLoader extends BoofCPPStandardJUnit {
    @AfterEach void restore() {
        NativeLoader.requireSameCommit = true;
    }

    /// A library which isn't anywhere fails without throwing
    @Test public void missing() {
        assertFalse(NativeLoader.load("JNIBoofCPPMissing", "boofcpp-missing-jni"));
    }

    /// The SHA is the word after the last "git ", with or without " (dirty)" after it
    @Test public void commitOf() {
        assertEquals("abc123", NativeLoader.commitOf("GCC 13, Release, -O3, git abc123"));
        assertEquals("abc123", NativeLoader.commitOf("GCC 13, Release, -O3, git abc123 (dirty)"));
        assertEquals("unknown", NativeLoader.commitOf("GCC 13, Release, -O3"));
    }

    /// A native library from the Java code's commit passes, one from another throws unless the check is turned off
    @Test public void checkCommit() {
        NativeLoader.checkCommit("strict", "GCC, git " + BoofCPPVersion.GIT_SHA);
        NativeLoader.checkCommit("strict", "GCC, git " + BoofCPPVersion.GIT_SHA + " (dirty)");
        var e = assertThrows(IllegalStateException.class, () -> NativeLoader.checkCommit("strict", "GCC, git 0000"));
        assertTrue(e.getMessage().contains("0000"), e.getMessage());
        assertThrows(IllegalStateException.class, () -> NativeLoader.checkCommit("strict", "GCC"));

        NativeLoader.requireSameCommit = false;
        NativeLoader.checkCommit("strict", "GCC, git 0000");
    }
}
