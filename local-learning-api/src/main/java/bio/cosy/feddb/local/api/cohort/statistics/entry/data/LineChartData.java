package bio.cosy.feddb.local.api.cohort.statistics.entry.data;

import bio.cosy.feddb.local.api.cohort.statistics.entry.CustomStatisticType;
import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonAutoDetect.Visibility;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

// fields, not getters: getXValues() would map to "xvalues"
@JsonAutoDetect(fieldVisibility = Visibility.ANY, getterVisibility = Visibility.NONE,
        isGetterVisibility = Visibility.NONE, setterVisibility = Visibility.NONE)
@Data
@NoArgsConstructor
@AllArgsConstructor
public final class LineChartData implements CustomStatisticData {
    private List<String> xValues;
    private List<ChartSeries> series;

    @Override
    public CustomStatisticType type() {
        return CustomStatisticType.LINE;
    }
}
