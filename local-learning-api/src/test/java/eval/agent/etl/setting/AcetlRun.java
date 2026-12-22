package eval.agent.etl.setting;

import eval.agent.etl.pojo.AcetlDataset;
import eval.agent.etl.pojo.AcetlFieldResult;
import io.quarkus.logging.Log;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.apache.commons.csv.CSVRecord;
import org.eclipse.microprofile.config.ConfigProvider;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * acetl-fields.csv of a run, results/eval/<model>/<mode>/run-<n>: one row per target field, written dataset by dataset,
 * so a stopped run continues with the datasets it has no rows for. acetl-eval/eval-summary.py scores it.
 */
public final class AcetlRun {

    public static final String FILE = "acetl-fields.csv";

    public static Path directory(String model) {
        return Path.of("results", "eval", model.replace(":latest", ""), mode(), "run-" + System.getProperty("eval.run", "1"));
    }

    /**
     * The datasets of the task with rows; with -Deval.replace=true the rows of the given datasets are dropped first.
     */
    public static Set<String> done(Path directory, String task, List<AcetlDataset> datasets) throws IOException {
        Path file = directory.resolve(FILE);
        if (!Files.exists(file)) {
            return Set.of();
        }
        List<CSVRecord> rows = read(file);
        if (Boolean.getBoolean("eval.replace")) {
            Set<String> names = datasets.stream().map(AcetlDataset::getName).collect(Collectors.toSet());
            List<CSVRecord> kept = rows.stream()
                    .filter(row -> !row.get("task").equals(task) || !names.contains(row.get("dataset")))
                    .toList();
            List<List<String>> rewritten = new ArrayList<>(List.of(AcetlFieldResult.HEADER));
            kept.forEach(row -> rewritten.add(List.of(row.values())));
            write(file, rewritten, StandardOpenOption.TRUNCATE_EXISTING);
            Log.infof("[AcETL] Dropped %d rows of %s to start again", rows.size() - kept.size(), task);
            return Set.of();
        }
        return rows.stream().filter(row -> row.get("task").equals(task)).map(row -> row.get("dataset"))
                .collect(Collectors.toSet());
    }

    public static void append(Path directory, List<AcetlFieldResult> fields) throws IOException {
        Files.createDirectories(directory);
        Path file = directory.resolve(FILE);
        List<List<String>> rows = new ArrayList<>();
        if (!Files.exists(file)) {
            rows.add(AcetlFieldResult.HEADER);
        }
        fields.forEach(field -> rows.add(field.cells()));
        write(file, rows, StandardOpenOption.APPEND);
    }

    private static List<CSVRecord> read(Path file) throws IOException {
        try (Reader reader = Files.newBufferedReader(file)) {
            return CSVFormat.DEFAULT.builder().setHeader().get().parse(reader).getRecords();
        }
    }

    private static void write(Path file, List<List<String>> rows, StandardOpenOption mode) throws IOException {
        try (Writer writer = Files.newBufferedWriter(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE, mode);
             CSVPrinter csv = new CSVPrinter(writer, CSVFormat.DEFAULT.builder().setRecordSeparator("\n").get())) {
            for (List<String> row : rows) {
                csv.printRecord(row);
            }
        }
    }

    private static String mode() {
        String data = flag("flnet.connector.agent.synthetic-data.enabled") ? "synthetic" : "real";
        return (flag("flnet.connector.agent.use-statistic-privacy") ? data + "-privacy" : data) + setting();
    }

    // The configuration of the setting, nothing for the full agent
    private static String setting() {
        if (flag("flnet.connector.agent.matcher-only")) {
            return "-matcher-only";
        }
        if (!ConfigProvider.getConfig().getOptionalValue("flnet.connector.agent.review-agents", Boolean.class).orElse(true)) {
            return "-no-review";
        }
        return ConfigProvider.getConfig().getOptionalValue("flnet.connector.agent.writer", Boolean.class).orElse(true)
                ? "" : "-no-writer";
    }

    private static boolean flag(String name) {
        return ConfigProvider.getConfig().getOptionalValue(name, Boolean.class).orElse(false);
    }
}
