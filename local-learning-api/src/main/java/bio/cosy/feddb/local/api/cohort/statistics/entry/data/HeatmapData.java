package bio.cosy.feddb.local.api.cohort.statistics.entry.data;

import bio.cosy.feddb.local.api.cohort.statistics.entry.CustomStatisticType;
import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonAutoDetect.Visibility;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

// fields, not getters: getXLabels() would map to "xlabels"
@JsonAutoDetect(fieldVisibility = Visibility.ANY, getterVisibility = Visibility.NONE,
        isGetterVisibility = Visibility.NONE, setterVisibility = Visibility.NONE)
@Data
@NoArgsConstructor
@AllArgsConstructor
public final class HeatmapData implements CustomStatisticData {
    private List<String> xLabels;
    private List<String> yLabels;
    private List<HeatmapCell> cells;

    @Override
    public CustomStatisticType type() {
        return CustomStatisticType.HEATMAP;
    }
}
