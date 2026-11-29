package org.boofcpp.benchmark;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class TestBenchmarkRunner {
    /// 1, half the cores and every core, each once
    @Test void defaultThreads() {
        assertArrayEquals(new String[]{"1", "16", "32"}, BenchmarkRunner.defaultThreads(32));
        assertArrayEquals(new String[]{"1", "6", "12"}, BenchmarkRunner.defaultThreads(12));
        assertArrayEquals(new String[]{"1", "3"}, BenchmarkRunner.defaultThreads(3));
        assertArrayEquals(new String[]{"1", "2"}, BenchmarkRunner.defaultThreads(2));
        assertArrayEquals(new String[]{"1"}, BenchmarkRunner.defaultThreads(1));
    }

    /// Counts given on the command line replace the defaults
    @Test void threads() {
        assertArrayEquals(new String[]{"1", "8"}, BenchmarkRunner.threads("1,8"));
    }

    /// Hours and minutes only when there are any, minutes and seconds always with two digits after them
    @Test void duration() {
        assertEquals("7s", TrialProgress.duration(7_999));
        assertEquals("4m 09s", TrialProgress.duration(249_000));
        assertEquals("1h 02m 05s", TrialProgress.duration(3_725_000));
    }

    /// Prints only once the interval has passed since the last print, with the time left estimated from the trials done
    @Test void trialProgress() {
        var progress = new TrialProgress(4, 60_000, 0);
        assertNull(progress.trialEnded(30_000));
        assertEquals("# Elapsed 1m 00s, 2 trials of 4 (50%), ETA ~1m 00s", progress.trialEnded(60_000));
        assertNull(progress.trialEnded(90_000));
        assertEquals("# Elapsed 2m 00s, 4 trials of 4 (100%), ETA ~0s", progress.trialEnded(120_000));
    }

    /// More trials than counted drops the percentage and time left, which would be wrong
    @Test void trialProgressMoreThanCounted() {
        var progress = new TrialProgress(1, 0, 0);
        progress.trialEnded(1_000);
        assertEquals("# Elapsed 2s, 2 trials", progress.trialEnded(2_000));
    }
}
