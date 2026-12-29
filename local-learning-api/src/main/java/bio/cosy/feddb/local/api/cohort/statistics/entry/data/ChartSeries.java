package bio.cosy.feddb.local.api.cohort.statistics.entry.data;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Series of a bar or line chart.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public final class ChartSeries {
    private String name;
    private List<Double> values;
}
