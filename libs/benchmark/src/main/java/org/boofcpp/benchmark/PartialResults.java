package org.boofcpp.benchmark;

import org.openjdk.jmh.results.RunResult;
import org.openjdk.jmh.results.format.ResultFormatFactory;
import org.openjdk.jmh.results.format.ResultFormatType;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/// The results of each op a run has finished, so an interrupted run can continue where it stopped. In its directory:
/// `run.txt` has the run's start time and settings, `<impl>/<op>.json` the op's results of an implementation in JMH's
/// format, and `<op>.done` marks an op whose results are all written
public class PartialResults {
    private final File dir;

    public PartialResults( File dir ) {
        this.dir = dir;
    }

    /// Starts a new run with 'settings' at 'start' milliseconds since the epoch, deleting the last run's results
    public void start( String settings, long start ) throws IOException {
        delete(dir.toPath());
        Files.createDirectories(dir.toPath());
        write(new File(dir, "run.txt"), start + "\n" + settings + "\n");
    }

    /// Continues the last run, which must have the same 'settings'. Returns its start time in milliseconds since the
    /// epoch
    public long resume( String settings ) throws IOException {
        File run = new File(dir, "run.txt");
        if (!run.exists())
            throw new IllegalStateException("No run to resume in " + dir);
        String[] lines = Files.readString(run.toPath()).split("\n", 2);
        String last = lines.length > 1 ? lines[1].strip() : "";
        if (!last.equals(settings.strip()))
            throw new IllegalStateException("The run in " + dir + " had other settings, so it can't be resumed.\n" +
                    "  It had: " + last + "\n  Now:    " + settings.strip());
        return Long.parseLong(lines[0].strip());
    }

    /// True if every result of 'op' was written
    public boolean finished( String op ) {
        return new File(dir, op + ".done").exists();
    }

    /// Writes the results of 'op' for each implementation in 'implementations', then marks it finished
    public void add( String op, List<String> implementations, Collection<RunResult> results ) throws IOException {
        for (String implementation : implementations) {
            List<RunResult> own = new ArrayList<>();
            for (RunResult r : results) {
                if (r.getParams().getParam("impl").equals(implementation))
                    own.add(r);
            }
            if (own.isEmpty())
                continue;
            File file = new File(new File(dir, implementation), op + ".json");
            Files.createDirectories(file.getParentFile().toPath());
            var bytes = new ByteArrayOutputStream();
            try (var stream = new PrintStream(bytes, true, StandardCharsets.UTF_8)) {
                ResultFormatFactory.getInstance(ResultFormatType.JSON, stream).writeOut(own);
            }
            write(file, bytes.toString(StandardCharsets.UTF_8));
        }
        write(new File(dir, op + ".done"), "");
    }

    /// The results of 'implementation' for the finished ops in 'ops', in that order, as one JSON array in JMH's
    /// format. Null if there are none
    public String json( String implementation, List<String> ops ) throws IOException {
        List<String> elements = new ArrayList<>();
        for (String op : ops) {
            File file = new File(new File(dir, implementation), op + ".json");
            if (!finished(op) || !file.exists())
                continue;
            String array = Files.readString(file.toPath()).strip();
            String inside = array.substring(1, array.length() - 1).strip();
            if (!inside.isEmpty())
                elements.add("    " + inside);
        }
        return elements.isEmpty() ? null : "[\n" + String.join(",\n", elements) + "\n]\n";
    }

    /// Writes 'text' to 'file' and makes sure it's on the disk before returning. It's written to a temporary file that
    /// then replaces 'file', so a run that's killed never leaves part of a file
    public static void write( File file, String text ) throws IOException {
        File temp = new File(file.getPath() + ".tmp");
        try (var stream = new FileOutputStream(temp)) {
            stream.write(text.getBytes(StandardCharsets.UTF_8));
            stream.flush();
            stream.getFD().sync();
        }
        Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    private static void delete( Path path ) throws IOException {
        if (!Files.exists(path))
            return;
        try (Stream<Path> walk = Files.walk(path)) {
            for (Path p : walk.sorted(Comparator.reverseOrder()).collect(Collectors.toList()))
                Files.delete(p);
        }
    }
}
