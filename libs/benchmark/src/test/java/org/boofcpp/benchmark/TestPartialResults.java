package org.boofcpp.benchmark;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class TestPartialResults {
    @TempDir File dir;

    /// A run is resumed only with the settings it started with, and keeps its start time
    @Test void resume() throws IOException {
        var partial = new PartialResults(dir);
        assertThrows(IllegalStateException.class, () -> partial.resume("a"));
        partial.start("a", 1234);
        assertEquals(1234, new PartialResults(dir).resume("a"));
        assertThrows(IllegalStateException.class, () -> new PartialResults(dir).resume("b"));
    }

    /// Starting a run forgets the ops of the last one
    @Test void startDeletesLastRun() throws IOException {
        var partial = new PartialResults(dir);
        partial.start("a", 1);
        partial.add("op1", List.of("java"), List.of());
        assertTrue(partial.finished("op1"));
        partial.start("a", 2);
        assertFalse(partial.finished("op1"));
    }

    /// The finished ops' results in the order of the ops, as one array. Unfinished ops are left out, even with a
    /// results file, since it might be incomplete
    @Test void json() throws IOException {
        var partial = new PartialResults(dir);
        partial.start("a", 1);
        assertNull(partial.json("java", List.of("op1", "op2")));
        writeResults("java", "op1", "[\n    {\n        \"benchmark\" : \"op1\"\n    }\n]\n");
        writeResults("java", "op2", "[\n    {\n        \"benchmark\" : \"op2a\"\n    },\n    {\n        \"benchmark\" : \"op2b\"\n    }\n]\n");
        writeResults("java", "op3", "[\n    {\n        \"benchmark\" : \"op3\"\n    }\n]\n");
        partial.add("op1", List.of(), List.of());
        partial.add("op2", List.of(), List.of());
        String json = partial.json("java", List.of("op2", "op1", "op3"));
        assertNotNull(json);
        assertTrue(json.startsWith("[\n") && json.endsWith("]\n"), json);
        int a = json.indexOf("op2a"), b = json.indexOf("op2b"), one = json.indexOf("\"op1\"");
        assertTrue(a > 0 && a < b && b < one, json);
        assertFalse(json.contains("op3"), json);
        assertEquals(2, json.split("},", -1).length - 1, json);
        assertNull(partial.json("strict", List.of("op1", "op2")));
    }

    private void writeResults( String implementation, String op, String json ) throws IOException {
        File file = new File(new File(dir, implementation), op + ".json");
        Files.createDirectories(file.getParentFile().toPath());
        Files.writeString(file.toPath(), json);
    }
}
