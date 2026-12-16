package vn.flinters.challenge;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;

final class ResultWriter {
    static final List<String> HEADER = List.of("campaign_id", "total_impressions", "total_clicks",
            "total_spend", "total_conversions", "CTR", "CPA");

    static void validatePaths(Path input, Path output) throws IOException {
        for (String name : List.of("top10_ctr.csv", "top10_cpa.csv")) {
            Path target = output.resolve(name);
            // isSameFile catches hard links and aliases through symlinked parent directories.
            if (target.toAbsolutePath().normalize().equals(input.toAbsolutePath().normalize())
                    || (Files.exists(target) && Files.isSameFile(input, target))) {
                throw new IOException("Output would overwrite input: " + target);
            }
            if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)
                    && (!Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS))) {
                throw new IOException("Output target must be a regular file, not a directory or symbolic link: " + target);
            }
        }
    }

    void write(Path input, Path output, CampaignRanking.Lists results) throws IOException {
        validatePaths(input, output);
        Files.createDirectories(output);
        Path ctrTemp = Files.createTempFile(output, ".top10_ctr-", ".tmp");
        Path cpaTemp = null;
        boolean firstReplaced = false;
        try {
            cpaTemp = Files.createTempFile(output, ".top10_cpa-", ".tmp");
            writeCsv(ctrTemp, results.ctr());
            writeCsv(cpaTemp, results.cpa());
            validatePaths(input, output);
            replace(ctrTemp, output.resolve("top10_ctr.csv"));
            firstReplaced = true;
            replace(cpaTemp, output.resolve("top10_cpa.csv"));
        } catch (IOException ex) {
            String state = firstReplaced
                    ? " First output was replaced; the output pair may contain different runs. Rerun after fixing the error."
                    : " No complete output pair was published; check existing files before reuse.";
            throw new IOException("Output failed: " + ex.getMessage() + state, ex);
        } finally {
            // Try both cleanups; never let a cleanup failure hide the processing exception.
            cleanup(ctrTemp);
            cleanup(cpaTemp);
        }
    }

    private static void cleanup(Path file) {
        if (file != null) {
            try {
                Files.deleteIfExists(file);
            } catch (IOException ex) {
                System.err.println("Warning: could not remove temporary file " + file + ": " + ex.getMessage());
            }
        }
    }

    private static void replace(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException ex) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void writeCsv(Path file, List<CampaignTotals> results) throws IOException {
        try (CSVPrinter printer = new CSVPrinter(Files.newBufferedWriter(file, StandardCharsets.UTF_8),
                CSVFormat.RFC4180.builder().setHeader(HEADER.toArray(String[]::new)).get())) {
            for (CampaignTotals c : results) {
                BigDecimal spend = c.spend().stripTrailingZeros();
                printer.printRecord(c.campaignId, c.impressions(), c.clicks(),
                        spend.setScale(Math.max(2, spend.scale())).toPlainString(), c.conversions(),
                        metric(BigDecimal.valueOf(c.clicks()), c.impressions(), 4),
                        metric(c.spend(), c.conversions(), 2));
            }
        }
    }

    private static String metric(BigDecimal numerator, long denominator, int scale) {
        return denominator == 0 ? "null" : numerator.divide(BigDecimal.valueOf(denominator), scale,
                RoundingMode.HALF_UP).toPlainString();
    }
}
