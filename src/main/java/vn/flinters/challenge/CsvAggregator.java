package vn.flinters.challenge;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PushbackReader;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;

final class CsvAggregator {
    static final List<String> HEADER = List.of("campaign_id", "date", "impressions", "clicks", "spend", "conversions");
    private static final CSVFormat FORMAT = CSVFormat.RFC4180.builder()
            .setIgnoreEmptyLines(false).setLenientEof(false).setTrailingData(false).get();

    record Result(Map<String, CampaignTotals> campaigns, long records) {}

    Result aggregate(Path input) throws IOException {
        var decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT);
        Map<String, CampaignTotals> campaigns = new HashMap<>();
        long records = 0;
        long nextRecord = 1;
        try (var reader = new PushbackReader(new BufferedReader(
                new InputStreamReader(Files.newInputStream(input), decoder), 64 * 1024), 1)) {
            int first = reader.read();
            if (first != -1 && first != '\ufeff') {
                reader.unread(first);
            }
            try (CSVParser parser = FORMAT.parse(reader)) {
                Iterator<CSVRecord> iterator = parser.iterator();
                if (!iterator.hasNext()) {
                    throw invalid(1, "header", "input is empty; expected " + HEADER);
                }
                int[] columns = headerColumns(iterator.next());
                nextRecord = 2;
                while (iterator.hasNext()) {
                    CSVRecord row = iterator.next();
                    long number = row.getRecordNumber();
                    nextRecord = number;
                    if (row.size() != HEADER.size()) {
                        throw invalid(number, "row", "expected 6 fields, found " + row.size());
                    }
                    String id = field(row, columns, 0);
                    if (id.isBlank()) {
                        throw invalid(number, "campaign_id", "must not be empty or blank");
                    }
                    String date = field(row, columns, 1);
                    try {
                        if (date.length() != 10) {
                            throw new DateTimeParseException("Expected YYYY-MM-DD", date, 0);
                        }
                        LocalDate.parse(date);
                    } catch (DateTimeParseException ex) {
                        throw invalid(number, "date", "expected a valid YYYY-MM-DD date");
                    }
                    long impressions = counter(row, columns, 2);
                    long clicks = counter(row, columns, 3);
                    BigDecimal spend = spend(row, columns);
                    long conversions = counter(row, columns, 5);
                    CampaignTotals total = campaigns.computeIfAbsent(id, CampaignTotals::new);
                    try {
                        total.add(impressions, clicks, spend, conversions);
                    } catch (ArithmeticException ex) {
                        throw invalid(number, ex.getMessage().split(" ")[0], "numeric overflow for campaign " + id);
                    }
                    records = Math.incrementExact(records);
                    nextRecord = number + 1;
                }
            }
        } catch (UncheckedIOException ex) {
            throw new IOException("At or after CSV record " + nextRecord + ": malformed CSV or read failure: "
                    + ex.getCause().getMessage(), ex);
        } catch (java.nio.charset.CharacterCodingException ex) {
            throw new IOException("At or after CSV record " + nextRecord + ": input is not valid UTF-8", ex);
        }
        return new Result(campaigns, records);
    }

    private static int[] headerColumns(CSVRecord header) throws IOException {
        if (header.size() != HEADER.size()) {
            throw invalid(1, "header", "expected exactly these columns: " + HEADER);
        }
        Map<String, Integer> positions = new HashMap<>();
        for (int i = 0; i < header.size(); i++) {
            String name = header.get(i);
            if (!HEADER.contains(name) || positions.put(name, i) != null) {
                throw invalid(1, "header", "unknown or duplicate column: " + name);
            }
        }
        return HEADER.stream().mapToInt(positions::get).toArray();
    }

    private static String field(CSVRecord row, int[] columns, int logicalColumn) {
        return row.get(columns[logicalColumn]);
    }

    private static long counter(CSVRecord row, int[] columns, int column) throws IOException {
        String text = field(row, columns, column);
        try {
            long value = Long.parseLong(text);
            if (value < 0) {
                throw new NumberFormatException("negative");
            }
            return value;
        } catch (NumberFormatException ex) {
            throw invalid(row.getRecordNumber(), HEADER.get(column), "expected a non-negative 64-bit integer");
        }
    }

    private static BigDecimal spend(CSVRecord row, int[] columns) throws IOException {
        try {
            BigDecimal value = new BigDecimal(field(row, columns, 4));
            if (value.signum() < 0) {
                throw new NumberFormatException("negative");
            }
            return value;
        } catch (NumberFormatException ex) {
            throw invalid(row.getRecordNumber(), "spend", "expected a finite non-negative decimal");
        }
    }

    private static IOException invalid(long record, String field, String message) {
        return new IOException("CSV record " + record + ", field '" + field + "': " + message);
    }
}
