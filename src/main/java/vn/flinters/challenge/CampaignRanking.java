package vn.flinters.challenge;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

final class CampaignRanking {
    private static BigInteger integer(long value) { return BigInteger.valueOf(value); }

    static final Comparator<CampaignTotals> CTR = (a, b) -> {
        int metric = integer(b.clicks()).multiply(integer(a.impressions()))
                .compareTo(integer(a.clicks()).multiply(integer(b.impressions())));
        return metric != 0 ? metric : a.campaignId.compareTo(b.campaignId);
    };
    static final Comparator<CampaignTotals> CPA = (a, b) -> {
        int metric = a.spend().multiply(BigDecimal.valueOf(b.conversions()))
                .compareTo(b.spend().multiply(BigDecimal.valueOf(a.conversions())));
        return metric != 0 ? metric : a.campaignId.compareTo(b.campaignId);
    };

    record Lists(List<CampaignTotals> ctr, List<CampaignTotals> cpa) {}

    Lists select(Collection<CampaignTotals> campaigns) {
        return new Lists(
                campaigns.stream().filter(c -> c.impressions() > 0).sorted(CTR).limit(10).toList(),
                campaigns.stream().filter(c -> c.conversions() > 0).sorted(CPA).limit(10).toList());
    }
}
