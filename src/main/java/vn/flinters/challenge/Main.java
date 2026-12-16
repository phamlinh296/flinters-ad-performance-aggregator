package vn.flinters.challenge;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public final class Main {
    private Main() {}

    public static void main(String[] args) {
        System.exit(run(args, System.out, System.err));
    }

    static int run(String[] args, PrintStream out, PrintStream err) {
        Map<String, String> options = new HashMap<>();
        try {
            if (args.length == 1 && args[0].equals("--help")) {
                usage(out);
                return 0;
            }
            for (int i = 0; i < args.length; i += 2) {
                if ((!args[i].equals("--input") && !args[i].equals("--output")) || i + 1 >= args.length
                        || args[i + 1].isBlank() || args[i + 1].startsWith("--")
                        || options.put(args[i], args[i + 1]) != null) {
                    throw new IllegalArgumentException("Unknown, duplicate, or incomplete option: " + args[i]);
                }
            }
            if (options.size() != 2) {
                throw new IllegalArgumentException("Both --input and --output are required");
            }
            Path input = Path.of(options.get("--input")).toAbsolutePath().normalize();
            Path output = Path.of(options.get("--output")).toAbsolutePath().normalize();
            if (!Files.isRegularFile(input)) {
                throw new IOException("Input is not a readable regular file: " + input);
            }
            ResultWriter.validatePaths(input, output);
            long started = System.nanoTime();
            CsvAggregator.Result aggregate = new CsvAggregator().aggregate(input);
            long aggregated = System.nanoTime();
            var rankings = new CampaignRanking().select(aggregate.campaigns().values());
            new ResultWriter().write(input, output, rankings);
            long ended = System.nanoTime();
            out.printf(Locale.ROOT,
                    "records=%d campaigns=%d invalid_records=0 aggregation_seconds=%.6f ranking_and_output_seconds=%.6f total_seconds=%.6f heap_max_bytes=%d%n",
                    aggregate.records(), aggregate.campaigns().size(), (aggregated - started) / 1e9,
                    (ended - aggregated) / 1e9, (ended - started) / 1e9, Runtime.getRuntime().maxMemory());
            return 0;
        } catch (IllegalArgumentException ex) {
            err.println("Argument error: " + ex.getMessage());
            usage(err);
            return 2;
        } catch (IOException | ArithmeticException | SecurityException ex) {
            err.println("Processing failed: " + ex.getMessage());
            return 1;
        }
    }

    private static void usage(PrintStream out) {
        out.println("Usage: java -jar ad-performance-aggregator.jar --input <csv> --output <directory>");
    }
}
