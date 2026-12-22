package eval.agent.etl.setting;

import bio.cosy.feddb.local.api.importer.extract.SheetMergeResultDTO;
import eval.agent.etl.pojo.AcetlDataset;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The datasets of the AcETL evaluation, each a source table with a ground truth original_name,target_name:
 * US-130 Sites 2-5 and the MIMIC-IV demo onto the US-130 schema (truth from the reference connectors, see
 * acetl-eval/make-ground-truth.py), the ten GDC-SM studies onto GDC and the eight Synthea tables of OMAP with a ground truth onto
 * the eight OMOP tables of the benchmark, like ReMatch (truth of the benchmarks, download-gdc-sm.sh and
 * download-synthea-omop.sh). -Deval.datasets selects some of them.
 */
public final class AcetlDatasets {

    /**
     * The file the US-130 sites are harmonized onto, and its key.
     */
    public static final String HARMONIZATION_REFERENCE = "/connectors/clinic_001.csv";
    public static final String HARMONIZATION_KEY = "patient_nbr";
    private static final String US_130_SCHEMA_ID = "c4877033-3619-47c2-bf7d-37f48a2934b3";
    // Root ids of datamodeler-imports: the 78 GDC fields of the ground truth, all 736, and the 8 OMOP tables of the benchmark
    private static final String GDC_SCHEMA_ID = "5e9db229-c847-50b6-925f-78c9681faed9";
    private static final String FULL_GDC_SCHEMA_ID = "9b722d97-3195-5a23-ab68-4bdf33028c41";
    private static final String OMOP_SCHEMA_ID = "95fae617-4fb5-5847-a811-e8fc2812afe3";
    private static final String GDC = "/eval/gdc";
    private static final String SYNTHEA = "/eval/synthea-omop";

    private AcetlDatasets() {
    }

    public static List<AcetlDataset> matching() {
        return Stream.of(Stream.of(2, 3, 4, 5).map(site -> site(site, "/eval/us-130/ground-truth/site_%02d.csv")),
                        Stream.of(mimic()),
                        Stream.of(gdc("Cao", "case_id"), gdc("Clark", "Case_ID"), gdc("Dou", "Proteomics_Participant_ID"),
                                gdc("Gillette", "Participant"), gdc("Huang", "case_id"), gdc("Krug", "Sample.ID"),
                                gdc("McDermott", "CPTAC Case ID"), gdc("Satpathy", "Participant"),
                                gdc("Vasaikar", "SampleID"), gdc("Wang", "case_id")),
                        // careplans, imaging_studies, organizations and providers have no ground truth
                        Stream.of("allergies", "conditions", "encounters", "immunizations", "medications", "observations",
                                "patients", "procedures").map(AcetlDatasets::synthea))
                .flatMap(Function.identity())
                .toList();
    }

    public static List<AcetlDataset> harmonization() {
        return Stream.of(2, 3, 4, 5).map(site -> site(site, "/eval/us-130/ground-truth-harmonization/site_%02d.csv")).toList();
    }

    /**
     * The datasets of the benchmarks, only those -Deval.datasets names if given.
     */
    public static List<AcetlDataset> selected(List<AcetlDataset> datasets, String... benchmarks) {
        List<String> names = Arrays.stream(System.getProperty("eval.datasets", "").split(",")).map(String::strip)
                .filter(name -> !name.isEmpty()).toList();
        return datasets.stream()
                .filter(dataset -> List.of(benchmarks).contains(dataset.getBenchmark()))
                .filter(dataset -> names.isEmpty() || names.contains(dataset.getName()))
                .toList();
    }

    private static AcetlDataset site(int site, String truth) {
        return new AcetlDataset("us130", "US 130 Site " + site, "/connectors/site_%02d.csv".formatted(site),
                truth.formatted(site), site == 3 ? ";" : ",", "patient_nbr", US_130_SCHEMA_ID, null,
                "/connectors/clinic_%03d.csv".formatted(site));
    }

    private static AcetlDataset mimic() {
        List<String> tables = List.of("admissions", "diagnoses_icd", "labevents", "omr", "patients", "prescriptions",
                "procedures_icd", "services");
        Map<String, String> idPerTable = tables.stream().collect(Collectors.toMap(Function.identity(), table -> "subject_id"));
        return new AcetlDataset("mimic", "MIMIC IV Demo", "/connectors/mimic-iv-demo-2.2.zip",
                "/eval/mimic-iv-demo/ground-truth/mimic-iv-demo-2.2.csv", ",", "subject_id", US_130_SCHEMA_ID,
                new SheetMergeResultDTO("subject_id", idPerTable, "subject_id"), null);
    }

    private static AcetlDataset gdc(String study, String idColumn) {
        // -Deval.gdc.schema=full maps onto all GDC fields, another installation passes its id with -Deval.gdc.schema-id
        String schemaId = System.getProperty("eval.gdc.schema-id",
                "full".equals(System.getProperty("eval.gdc.schema")) ? FULL_GDC_SCHEMA_ID : GDC_SCHEMA_ID);
        return new AcetlDataset("gdc", "GDC " + study, GDC + "/source-tables/" + study + ".csv",
                GDC + "/ground-truth/" + study + ".csv", ",", idColumn, schemaId, null, null);
    }

    private static AcetlDataset synthea(String table) {
        // The table of patients is keyed by Id, the others refer to a patient
        String idColumn = "patients".equals(table) ? "Id" : "PATIENT";
        return new AcetlDataset("synthea", "Synthea " + table, SYNTHEA + "/source-tables/" + table + ".csv",
                SYNTHEA + "/ground-truth/" + table + ".csv", ",", idColumn,
                System.getProperty("eval.synthea.schema-id", OMOP_SCHEMA_ID), null, null);
    }
}
