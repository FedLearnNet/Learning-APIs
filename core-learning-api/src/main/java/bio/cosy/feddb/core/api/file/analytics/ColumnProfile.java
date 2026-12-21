package bio.cosy.feddb.core.api.file.analytics;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import tools.jackson.databind.annotation.JsonDeserialize;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * <p>The {@code @JsonDeserialize} annotations below make Quarkus skip the reflection-free
 * serializer for this class, because its code generator only supports a fixed set of Jackson
 * annotations. The reflective fallback is intentional: the deserializer has to travel with the
 * type so a plain {@code ObjectMapper} - such as the one reading the {@code transformed_statistics}
 * jsonb column - can restore the entries. Registering it on a module or mixin would not cover
 * those callers.</p>
 */
// record order, kept for stored profiles and prompts
@JsonPropertyOrder({"name", "type", "count", "missing", "uniqueValues", "mean", "std", "min", "p25", "median", "p75",
        "max", "topCategories", "valueCounts", "missingValues"})
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ColumnProfile {
    private String name;
    private String type;              // INTEGER | NUMBER | BOOLEAN | DATETIME | TEXT
    private long count;               // rows scanned
    private long missing;
    private int uniqueValues;         // may be null for large TEXT
    private Double mean;
    private Double std;
    private Double min;
    private Double p25;
    private Double median;
    private Double p75;
    private Double max;
    // for categorical/text-ish
    @JsonDeserialize(contentUsing = StringIntegerEntryDeserializer.class)
    private List<Map.Entry<String, Integer>> topCategories;
    // complete distinct-value frequencies for file mapping
    @JsonDeserialize(contentUsing = StringIntegerEntryDeserializer.class)
    private List<Map.Entry<String, Integer>> valueCounts;
    // texts counted as missing, e.g. 'NULL' or ' none ', with frequencies
    @JsonDeserialize(contentUsing = StringIntegerEntryDeserializer.class)
    private List<Map.Entry<String, Integer>> missingValues;

    public ColumnProfile(
            String name,
            String type,
            long count,
            long missing,
            int uniqueValues,
            Double mean,
            Double std,
            Double min,
            Double p25,
            Double median,
            Double p75,
            Double max,
            List<Map.Entry<String, Integer>> topCategories,
            List<Map.Entry<String, Integer>> valueCounts
    ) {
        this(name, type, count, missing, uniqueValues, mean, std, min, p25, median, p75, max, topCategories, valueCounts, null);
    }

    public ColumnProfile(
            String name,
            String type,
            long count,
            long missing,
            int uniqueValues,
            Double mean,
            Double std,
            Double min,
            Double p25,
            Double median,
            Double p75,
            Double max,
            List<Map.Entry<String, Integer>> topCategories
    ) {
        this(name, type, count, missing, uniqueValues, mean, std, min, p25, median, p75, max,
                topCategories, null);
    }

    public ColumnProfile withName(String newName) {
        return Objects.equals(name, newName)
                ? this
                : new ColumnProfile(newName, type, count, missing, uniqueValues, mean, std, min, p25,
                median, p75, max, topCategories, valueCounts, missingValues);
    }
}
