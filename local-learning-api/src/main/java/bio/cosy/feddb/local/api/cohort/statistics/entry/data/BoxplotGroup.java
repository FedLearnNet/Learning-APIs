package bio.cosy.feddb.local.api.cohort.statistics.entry.data;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public final class BoxplotGroup {
    private String label;
    private double min;
    private double p25;
    private double median;
    private double p75;
    private double max;
    private List<Double> outliers;
}
