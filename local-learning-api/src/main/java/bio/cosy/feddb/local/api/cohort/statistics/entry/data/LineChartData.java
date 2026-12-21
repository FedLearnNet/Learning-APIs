package bio.cosy.feddb.local.api.cohort.statistics.entry.data;

import bio.cosy.feddb.local.api.cohort.statistics.entry.CustomStatisticType;

import java.util.List;

public record LineChartData(
        List<String> xValues,
        List<Series> series
) implements CustomStatisticData {

    @Override
    public CustomStatisticType type() {
        return CustomStatisticType.LINE;
    }

    public record Series(String name, List<Double> values) {
    }
}
