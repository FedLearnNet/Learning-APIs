package bio.cosy.feddb.local.api.cohort.statistics.entry.data;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public final class PieChartSlice {
    private String name;
    private double value;
}
