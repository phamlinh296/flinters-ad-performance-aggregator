package vn.flinters.challenge;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class AggregatorTest {
    private static final String HEADER = "campaign_id,date,impressions,clicks,spend,conversions\n";
    @TempDir Path temp;

    private Path input(String text) throws IOException {
        return Files.writeString(temp.resolve("input.csv"), text, StandardCharsets.UTF_8);
    }

    @Test void aggregatesManualFixtureWithoutAveragingRecordRatios() throws Exception {
        var result = new CsvAggregator().aggregate(Path.of("fixtures/manual.csv"));
        assertEquals(5, result.records());
        assertEquals(3, result.campaigns().size());
        var a = result.campaigns().get("CMP001");
        assertAll(() -> assertEquals(26000, a.impressions()), () -> assertEquals(640, a.clicks()),
                () -> assertEquals(new BigDecimal("93.70"), a.spend()), () -> assertEquals(27, a.conversions()));
        new ResultWriter().write(Path.of("fixtures/manual.csv"), temp, new CampaignRanking().select(result.campaigns().values()));
        for (String name : List.of("top10_ctr.csv", "top10_cpa.csv")) {
            assertEquals(Files.readAllLines(Path.of("fixtures/manual-expected", name)), Files.readAllLines(temp.resolve(name)));
        }
    }

    @Test void supportsBomReorderedHeadersAndQuotedMultilineIds() throws Exception {
        Path source = input("\ufeffconversions,spend,clicks,impressions,date,campaign_id\r\n"
                + "1,0.001,2,10,2024-02-29,\"a,\"\"b\"\"\nline\"\r\n");
        var result = new CsvAggregator().aggregate(source);
        assertEquals(1, result.records());
        assertEquals(new BigDecimal("0.001"), result.campaigns().get("a,\"b\"\nline").spend());
        new ResultWriter().write(source, temp.resolve("quoted"), new CampaignRanking().select(result.campaigns().values()));
        try (var reader = Files.newBufferedReader(temp.resolve("quoted/top10_ctr.csv"));
             var parser = org.apache.commons.csv.CSVFormat.RFC4180.parse(reader)) {
            var records = parser.getRecords(); // Tiny test output only.
            assertEquals("a,\"b\"\nline", records.get(1).get(0));
            assertEquals("0.001", records.get(1).get(3));
        }
    }

    @Test void weightedMetricsCannotBeReplacedByAverageRecordRates() throws Exception {
        Path source = Path.of("fixtures/weighted.csv");
        var result = new CsvAggregator().aggregate(source);
        new ResultWriter().write(source, temp, new CampaignRanking().select(result.campaigns().values()));
        // CTR: (5+0)/(10+90)=.05, not (.5+0)/2=.25.
        // CPA: (9+9)/(1+9)=1.8, not (9+1)/2=5.
        for (String name : List.of("top10_ctr.csv", "top10_cpa.csv")) {
            assertEquals(Files.readAllLines(Path.of("fixtures/weighted-expected", name)), Files.readAllLines(temp.resolve(name)));
        }
    }

    @Test void headerOnlyIsValidButEmptyFileIsNot() throws Exception {
        var result = new CsvAggregator().aggregate(input(HEADER));
        assertEquals(0, result.records());
        assertTrue(result.campaigns().isEmpty());
        assertTrue(assertThrows(IOException.class, () -> new CsvAggregator().aggregate(input(""))).getMessage().contains("record 1"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"campaign_id,date,impressions,clicks,spend", "campaign_id,date,impressions,clicks,spend,spend",
            "campaign_id,date,impressions,clicks,spend,unknown", "campaign_id,date,impressions,clicks,spend,conversions,extra"})
    void rejectsInvalidSchema(String header) throws Exception {
        assertTrue(assertThrows(IOException.class, () -> new CsvAggregator().aggregate(input(header + "\n")))
                .getMessage().contains("field 'header'"));
    }

    @ParameterizedTest
    @CsvSource({"0,'',campaign_id", "1,2025-02-29,date", "1,2025-1-01,date", "2,-1,impressions", "2,9223372036854775808,impressions",
            "3,1.5,clicks", "4,NaN,spend", "4,Infinity,spend", "4,-0.01,spend", "5,'',conversions"})
    void rejectsInvalidFieldsWithRecordAndFieldContext(int index, String value, String field) throws Exception {
        String[] values = {"A", "2025-01-01", "10", "2", "0.10", "1"};
        values[index] = value;
        String message = assertThrows(IOException.class,
                () -> new CsvAggregator().aggregate(input(HEADER + String.join(",", values) + "\n"))).getMessage();
        assertTrue(message.contains("record 2"), message);
        assertTrue(message.contains("field '" + field + "'"), message);
    }

    @ParameterizedTest
    @ValueSource(strings = {"A,2025-01-01,10,2,1", "A,2025-01-01,10,2,1,1,extra", "\n", "\"unclosed", "\"A\"oops,2025-01-01,10,2,1,1"})
    void rejectsMalformedRecords(String row) throws Exception {
        assertThrows(IOException.class, () -> new CsvAggregator().aggregate(input(HEADER + row)));
    }

    @ParameterizedTest @ValueSource(ints = {2, 3, 5})
    void detectsAggregateCounterOverflow(int column) throws Exception {
        String[] values = {"A", "2025-01-01", "0", "0", "0", "0"};
        values[column] = Long.toString(Long.MAX_VALUE);
        String first = String.join(",", values);
        values[column] = "1";
        String message = assertThrows(IOException.class, () -> new CsvAggregator().aggregate(
                input(HEADER + first + "\n" + String.join(",", values) + "\n"))).getMessage();
        assertTrue(message.contains("record 3"));
        assertTrue(message.contains("overflow"));
    }

    @Test void rejectsInvalidUtf8() throws Exception {
        Path path = temp.resolve("bad.csv");
        byte[] bytes = (HEADER + "A,2025-01-01,10,2,1,1\n").getBytes(StandardCharsets.UTF_8);
        bytes[bytes.length - 2] = (byte) 0xff;
        Files.write(path, bytes);
        assertThrows(IOException.class, () -> new CsvAggregator().aggregate(path));
    }

    @Test void preservesPrecisionAndFormatsCanonicalSpendWithoutRoundingIt() throws Exception {
        Path source = input(HEADER + "A,2025-01-01,10,1,0.1000,1\nA,2025-01-02,20,2,0.0001,1\n");
        var result = new CsvAggregator().aggregate(source);
        assertEquals(0, new BigDecimal("0.1001").compareTo(result.campaigns().get("A").spend()));
        new ResultWriter().write(source, temp.resolve("precise"), new CampaignRanking().select(result.campaigns().values()));
        assertEquals("A,30,3,0.1001,2,0.1000,0.05", Files.readAllLines(temp.resolve("precise/top10_ctr.csv")).get(1));
    }

    private CampaignTotals total(String id, long impressions, long clicks, String spend, long conversions) {
        var total = new CampaignTotals(id);
        total.add(impressions, clicks, new BigDecimal(spend), conversions);
        return total;
    }

    @Test void ranksBeforeRoundingAndAvoidsCrossProductOverflow() {
        var rounded = new CampaignRanking().select(List.of(total("A", 1000000, 100001, "10.004", 1),
                total("Z", 1000000, 100002, "10.003", 1)));
        assertEquals(List.of("Z", "A"), rounded.ctr().stream().map(c -> c.campaignId).toList());
        assertEquals(List.of("Z", "A"), rounded.cpa().stream().map(c -> c.campaignId).toList());
        var huge = new CampaignRanking().select(List.of(
                total("Z", Long.MAX_VALUE, Long.MAX_VALUE - 1, "9223372036854775808.01", Long.MAX_VALUE),
                total("A", Long.MAX_VALUE - 1, Long.MAX_VALUE - 2, "9223372036854775808.02", Long.MAX_VALUE)));
        assertEquals("Z", huge.ctr().getFirst().campaignId);
        assertEquals("Z", huge.cpa().getFirst().campaignId);
    }

    @Test void selectsTenAndBreaksExactTiesByIdRegardlessOfInputOrder() {
        var campaigns = new ArrayList<CampaignTotals>();
        for (int i = 14; i >= 0; i--) {
            campaigns.add(total("C%02d".formatted(i), 10L * (i + 1), i + 1, Integer.toString(i + 1), i + 1));
        }
        List<String> expected = java.util.stream.IntStream.range(0, 10).mapToObj(i -> "C%02d".formatted(i)).toList();
        for (int seed = 0; seed < 5; seed++) {
            Collections.shuffle(campaigns, new Random(seed));
            var lists = new CampaignRanking().select(campaigns);
            assertEquals(expected, lists.ctr().stream().map(c -> c.campaignId).toList());
            assertEquals(expected, lists.cpa().stream().map(c -> c.campaignId).toList());
        }
    }

    @Test void topTenBoundaryUsesExactRatiosBeforeFormattingForBothMetrics() throws Exception {
        StringBuilder csv = new StringBuilder(HEADER);
        List<String> expectedIds = new ArrayList<>();
        for (int i = 1; i <= 9; i++) {
            String id = "W%02d".formatted(i);
            csv.append(id).append(",2025-01-01,10,9,1.00,10\n");
            expectedIds.add(id);
        }
        // Both boundary CTRs render as .1000 and CPAs as 10.00. Sorting
        // rendered metrics would incorrectly favor A and exclude Z at rank 10.
        csv.append("A_ROUNDED_TIE,2025-01-01,1000000,100001,10.004,1\n");
        csv.append("Z_EXACT_WINNER,2025-01-01,1000000,100002,10.003,1\n");
        expectedIds.add("Z_EXACT_WINNER");
        Path source = input(csv.toString());
        var totals = new CsvAggregator().aggregate(source);
        var lists = new CampaignRanking().select(totals.campaigns().values());
        assertEquals(expectedIds, lists.ctr().stream().map(c -> c.campaignId).toList());
        assertEquals(expectedIds, lists.cpa().stream().map(c -> c.campaignId).toList());
        Path output = temp.resolve("boundary");
        new ResultWriter().write(source, output, lists);
        for (String name : List.of("top10_ctr.csv", "top10_cpa.csv")) {
            assertEquals("Z_EXACT_WINNER,1000000,100002,10.003,1,0.1000,10.00",
                    Files.readAllLines(output.resolve(name)).get(10));
        }
    }

    @Test void filtersByAggregateDenominatorsAndWritesNulls() throws Exception {
        Path source = input(HEADER + "CTR,2025-01-01,10,1,0.1,0\nCPA,2025-01-01,0,0,0,1\nNONE,2025-01-01,0,0,0,0\n");
        var result = new CsvAggregator().aggregate(source);
        var lists = new CampaignRanking().select(result.campaigns().values());
        assertEquals(List.of("CTR"), lists.ctr().stream().map(c -> c.campaignId).toList());
        assertEquals(List.of("CPA"), lists.cpa().stream().map(c -> c.campaignId).toList());
        new ResultWriter().write(source, temp.resolve("zero"), lists);
        assertEquals("CTR,10,1,0.10,0,0.1000,null", Files.readAllLines(temp.resolve("zero/top10_ctr.csv")).get(1));
        assertEquals("CPA,0,0,0.00,1,null,0.00", Files.readAllLines(temp.resolve("zero/top10_cpa.csv")).get(1));
    }
}
