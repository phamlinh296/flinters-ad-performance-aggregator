package vn.flinters.challenge;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CliTest {
    @TempDir Path temp;

    private int run(Path input, Path output, ByteArrayOutputStream log) {
        return Main.run(new String[]{"--input", input.toString(), "--output", output.toString()},
                new PrintStream(log), new PrintStream(log));
    }

    @Test void rerunReplacesExistingOutputsAndFailedInputPreservesThem() throws Exception {
        Path output = temp.resolve("results");
        var log = new ByteArrayOutputStream();
        assertEquals(0, run(Path.of("fixtures/manual.csv"), output, log));
        Files.writeString(output.resolve("top10_ctr.csv"), "stale");
        assertEquals(0, run(Path.of("fixtures/manual.csv"), output, log));
        String ctr = Files.readString(output.resolve("top10_ctr.csv"));
        String cpa = Files.readString(output.resolve("top10_cpa.csv"));
        Path malformed = Files.writeString(temp.resolve("invalid.csv"), "bad header");
        assertEquals(1, run(malformed, output, log));
        assertEquals(ctr, Files.readString(output.resolve("top10_ctr.csv")));
        assertEquals(cpa, Files.readString(output.resolve("top10_cpa.csv")));
        try (var paths = Files.list(output)) {
            assertEquals(List.of("top10_cpa.csv", "top10_ctr.csv"), paths.map(p -> p.getFileName().toString()).sorted().toList());
        }
    }

    @Test void refusesInputOutputCollisionAndOutputDirectoryAsTarget() throws Exception {
        Path source = temp.resolve("top10_ctr.csv");
        Files.copy(Path.of("fixtures/manual.csv"), source);
        String original = Files.readString(source);
        assertEquals(1, run(source, temp, new ByteArrayOutputStream()));
        assertEquals(original, Files.readString(source));
        Path output = temp.resolve("blocked");
        Files.createDirectories(output.resolve("top10_cpa.csv"));
        assertEquals(1, run(source, output, new ByteArrayOutputStream()));
        assertFalse(Files.exists(output.resolve("top10_ctr.csv")));
    }

    @Test void rejectsMissingFilesAndBadArguments() {
        var log = new ByteArrayOutputStream();
        assertEquals(1, run(temp.resolve("missing.csv"), temp.resolve("out"), log));
        var sink = new PrintStream(log);
        assertEquals(2, Main.run(new String[]{}, sink, sink));
        assertEquals(2, Main.run(new String[]{"--input"}, sink, sink));
        assertEquals(2, Main.run(new String[]{"--unknown", "x"}, sink, sink));
        assertEquals(2, Main.run(new String[]{"--input", "x", "--input", "y"}, sink, sink));
        assertEquals(0, Main.run(new String[]{"--help"}, sink, sink));
    }

    @Test void refusesHardLinkedInputAliasAndNonDirectoryOutput() throws Exception {
        Path source = temp.resolve("source.csv");
        Files.copy(Path.of("fixtures/manual.csv"), source);
        Path output = Files.createDirectory(temp.resolve("hardlinks"));
        Files.createLink(output.resolve("top10_cpa.csv"), source);
        String original = Files.readString(source);
        assertEquals(1, run(source, output, new ByteArrayOutputStream()));
        assertEquals(original, Files.readString(source));
        Path file = Files.writeString(temp.resolve("not-directory"), "keep");
        assertEquals(1, run(source, file, new ByteArrayOutputStream()));
        assertEquals("keep", Files.readString(file));
    }

    @Test void realJavaProcessReturnsExitCodeAndCreatesOutputs() throws Exception {
        Path java = Path.of(System.getProperty("java.home"), "bin", "java");
        Path output = temp.resolve("process");
        Path log = temp.resolve("process.log");
        Process process = new ProcessBuilder(java.toString(), "-cp", System.getProperty("java.class.path"),
                Main.class.getName(), "--input", "fixtures/manual.csv", "--output", output.toString())
                .redirectErrorStream(true).redirectOutput(log.toFile()).start();
        assertTrue(process.waitFor(30, TimeUnit.SECONDS));
        assertEquals(0, process.exitValue(), Files.readString(log));
        assertTrue(Files.readString(log).contains("records=5 campaigns=3"));
        assertTrue(Files.exists(output.resolve("top10_cpa.csv")));
    }
}
