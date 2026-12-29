package bio.cosy.feddb.local.api.cohort.statistics.entry.data;

import bio.cosy.feddb.local.api.cohort.statistics.entry.CustomStatisticType;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public final class HistogramData implements CustomStatisticData {
    private List<HistogramBin> bins;

    @Override
    public CustomStatisticType type() {
        return CustomStatisticType.HISTOGRAM;
    }
}
