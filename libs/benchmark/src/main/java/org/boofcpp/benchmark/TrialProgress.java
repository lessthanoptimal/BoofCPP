package org.boofcpp.benchmark;

import org.openjdk.jmh.infra.BenchmarkParams;
import org.openjdk.jmh.infra.IterationParams;
import org.openjdk.jmh.results.BenchmarkResult;
import org.openjdk.jmh.results.IterationResult;
import org.openjdk.jmh.results.RunResult;
import org.openjdk.jmh.runner.format.OutputFormat;

import java.io.IOException;
import java.util.Collection;

/// Progress of a benchmark run, counted in trials, one benchmark with one set of parameters. After a trial ends, it
/// prints the elapsed time, the trials done and the estimated time left, if at least the interval has passed since it
/// last printed. Printing only between trials keeps JMH's output of a trial together
class TrialProgress {
    final long total;
    final long intervalMillis;
    final long startMillis;
    long done;
    long lastPrintMillis;

    /// @param total Number of trials the run should have
    /// @param intervalMillis Shortest time between two prints
    /// @param startMillis When the run started
    TrialProgress( long total, long intervalMillis, long startMillis ) {
        this.total = total;
        this.intervalMillis = intervalMillis;
        this.startMillis = startMillis;
        this.lastPrintMillis = startMillis;
    }

    /// Counts a trial that ended at 'nowMillis'. Returns the line to print, or null if it's too soon to print
    String trialEnded( long nowMillis ) {
        done++;
        if (nowMillis - lastPrintMillis < intervalMillis)
            return null;
        lastPrintMillis = nowMillis;
        return line(nowMillis);
    }

    /// Elapsed time and trials done. The percentage and time left only if no more trials than counted have ended
    String line( long nowMillis ) {
        long elapsed = nowMillis - startMillis;
        String text = "# Elapsed " + duration(elapsed) + ", " + done + " trials";
        if (done > total)
            return text;
        text += " of " + total + " (" + 100*done/Math.max(1, total) + "%)";
        if (done > 0)
            text += ", ETA ~" + duration(elapsed*(total - done)/done);
        return text;
    }

    /// e.g. "1h 02m 05s", "4m 09s" or "7s"
    static String duration( long millis ) {
        long seconds = millis/1000;
        long h = seconds/3600, m = seconds/60%60, s = seconds%60;
        if (h > 0)
            return String.format("%dh %02dm %02ds", h, m, s);
        if (m > 0)
            return String.format("%dm %02ds", m, s);
        return s + "s";
    }

    /// JMH's output, which also prints the progress after each trial
    OutputFormat wrap( OutputFormat format ) {
        return new OutputFormat() {
            @Override public void endBenchmark( BenchmarkResult result ) {
                format.endBenchmark(result);
                String line = trialEnded(System.currentTimeMillis());
                if (line != null)
                    format.println(line);
            }

            @Override public void iteration( BenchmarkParams b, IterationParams i, int n ) {format.iteration(b, i, n);}
            @Override public void iterationResult( BenchmarkParams b, IterationParams i, int n, IterationResult r ) {
                format.iterationResult(b, i, n, r);
            }
            @Override public void startBenchmark( BenchmarkParams b ) {format.startBenchmark(b);}
            @Override public void startRun() {format.startRun();}
            @Override public void endRun( Collection<RunResult> r ) {format.endRun(r);}
            @Override public void print( String s ) {format.print(s);}
            @Override public void println( String s ) {format.println(s);}
            @Override public void flush() {format.flush();}
            // Runner closes its output after each op's run, which mustn't close System.out
            @Override public void close() {format.flush();}
            @Override public void verbosePrintln( String s ) {format.verbosePrintln(s);}
            @Override public void write( int b ) {format.write(b);}
            @Override public void write( byte[] b ) throws IOException {format.write(b);}
        };
    }
}
