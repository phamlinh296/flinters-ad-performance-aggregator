package vn.flinters.challenge;

import java.math.BigDecimal;

/** One mutable accumulator per campaign; input records are never retained. */
final class CampaignTotals {
    final String campaignId;
    private long impressions;
    private long clicks;
    private BigDecimal spend = BigDecimal.ZERO;
    private long conversions;

    CampaignTotals(String campaignId) {
        this.campaignId = campaignId;
    }

    void add(long impressions, long clicks, BigDecimal spend, long conversions) {
        // Compute checked sums before changing state.
        long nextImpressions = checkedAdd("total_impressions", this.impressions, impressions);
        long nextClicks = checkedAdd("total_clicks", this.clicks, clicks);
        long nextConversions = checkedAdd("total_conversions", this.conversions, conversions);
        BigDecimal nextSpend = this.spend.add(spend);
        this.impressions = nextImpressions;
        this.clicks = nextClicks;
        this.spend = nextSpend;
        this.conversions = nextConversions;
    }

    long impressions() { return impressions; }
    long clicks() { return clicks; }
    BigDecimal spend() { return spend; }
    long conversions() { return conversions; }

    private static long checkedAdd(String field, long a, long b) {
        try {
            return Math.addExact(a, b);
        } catch (ArithmeticException ex) {
            throw new ArithmeticException(field + " overflow");
        }
    }
}
