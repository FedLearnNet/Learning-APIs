package rest.importer;

import bio.cosy.feddb.core.api.datamodler.validation.ValidationErrorKind;
import bio.cosy.feddb.local.api.cohort.CohortEntity;
import bio.cosy.feddb.local.api.importer.connector.ConnectorEntity;
import bio.cosy.feddb.local.api.importer.run.ConnectorRunEntity;
import bio.cosy.feddb.local.api.importer.run.ImportStatusEnum;
import bio.cosy.feddb.local.api.importer.run.patientlog.ConnectorRunPatientLogAO;
import bio.cosy.feddb.local.api.importer.run.patientlog.ConnectorRunPatientLogEntity;
import bio.cosy.feddb.local.api.importer.run.patientlog.ConnectorRunPatientLogType;
import io.quarkus.narayana.jta.QuarkusTransaction;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import io.restassured.path.json.JsonPath;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import rest.resource.PatientDataTestResource;

import java.util.List;
import java.util.UUID;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;

/** The grouped patient-error endpoints of a connector run, over rows written the way the ETL writes them. */
@QuarkusTest
class PatientErrorGroupsTest {

    private static final long COHORT_ID = PatientDataTestResource.TEST_COHORT_ID;
    private static final String LEGACY_MESSAGE = "Value x is not allowed for data type D";
    private static final String OTHER_MESSAGE = "Patient processing failed: boom";

    @Inject
    EntityManager em;

    @Inject
    ConnectorRunPatientLogAO logAO;

    private Long connectorId;
    private Long runId;
    private Long otherRunId;
    private Long unknownRowId;
    private Long otherRunRowId;

    @BeforeEach
    void createRunWithErrors() {
        QuarkusTransaction.requiringNew().run(() -> {
            CohortEntity cohort = em.getReference(CohortEntity.class, COHORT_ID);
            ConnectorEntity connector = new ConnectorEntity();
            connector.setName("patient-error-groups-" + UUID.randomUUID());
            connector.setCohort(cohort);
            em.persist(connector);
            connectorId = connector.getId();

            ConnectorRunEntity run = run(cohort, connector);
            ConnectorRunEntity otherRun = run(cohort, connector);
            runId = run.getId();
            otherRunId = otherRun.getId();

            row(run, "P1", 21L, "cat", "Diabetes Typ 1", ValidationErrorKind.NOT_ALLOWED_VALUE, "Value Diabetes Typ 1 is not allowed for data type Category");
            row(run, "P1", 21L, "cat2", "Diabetes Typ 1", ValidationErrorKind.NOT_ALLOWED_VALUE, "Value Diabetes Typ 1 is not allowed for data type Category");
            row(run, "P2", 21L, "cat", "Diabetes Typ 1", ValidationErrorKind.NOT_ALLOWED_VALUE, "Value Diabetes Typ 1 is not allowed for data type Category");
            row(run, "P3", 21L, "cat", "Diabetes Typ 1", ValidationErrorKind.NOT_ALLOWED_VALUE, "Value Diabetes Typ 1 is not allowed for data type Category");
            row(run, "P1", 14L, "14", "3", ValidationErrorKind.MIN, "Value must be at least 5.0 for data type TestFloat");
            row(run, "P4", 14L, "14", "", ValidationErrorKind.REQUIRED, "Value is required");
            row(run, "P5", null, null, null, ValidationErrorKind.OTHER, OTHER_MESSAGE);
            row(run, "P6", null, null, null, ValidationErrorKind.OTHER, OTHER_MESSAGE);
            ConnectorRunPatientLogEntity legacy1 = row(run, "P7", null, null, null, null, LEGACY_MESSAGE);
            legacy1.setField("21");
            row(run, "P8", null, null, null, null, LEGACY_MESSAGE).setField("21");
            row(run, "P9", null, null, null, ValidationErrorKind.OTHER, null);
            row(run, "P10", null, null, null, ValidationErrorKind.OTHER, null);
            unknownRowId = row(run, "Unknown", null, null, null, null, "Missing external patient ID for row with data: {}").getId();
            otherRunRowId = row(otherRun, "P1", 21L, "cat", "Diabetes Typ 1", ValidationErrorKind.NOT_ALLOWED_VALUE, "other run").getId();
        });
    }

    @AfterEach
    void deleteConnector() {
        QuarkusTransaction.requiringNew().run(() ->
                em.remove(em.find(ConnectorEntity.class, connectorId)));
    }

    @Test
    @TestSecurity(user = "admin", roles = "admin")
    void groupsAreOneRowPerNodeKindAndValueOrderedByAffectedPatients() {
        JsonPath page = groups("");

        org.junit.jupiter.api.Assertions.assertEquals(6, page.getInt("totalCount"));
        org.junit.jupiter.api.Assertions.assertEquals(6, page.getList("results").size());

        org.junit.jupiter.api.Assertions.assertEquals(21, page.getInt("results[0].schemaNodeId"));
        org.junit.jupiter.api.Assertions.assertEquals("NOT_ALLOWED_VALUE", page.getString("results[0].errorKind"));
        org.junit.jupiter.api.Assertions.assertEquals("Diabetes Typ 1", page.getString("results[0].givenValue"));
        org.junit.jupiter.api.Assertions.assertEquals(3, page.getInt("results[0].affectedPatients"));
        org.junit.jupiter.api.Assertions.assertEquals(4, page.getInt("results[0].errorCount"));
        org.junit.jupiter.api.Assertions.assertEquals(List.of("cat", "cat2"), page.getList("results[0].sourceColumns"));

        org.junit.jupiter.api.Assertions.assertNull(page.get("results[1].schemaNodeId"));
        org.junit.jupiter.api.Assertions.assertEquals("OTHER", page.getString("results[1].errorKind"));
        org.junit.jupiter.api.Assertions.assertEquals(OTHER_MESSAGE, page.getString("results[1].message"));
        org.junit.jupiter.api.Assertions.assertEquals(2, page.getInt("results[1].affectedPatients"));

        org.junit.jupiter.api.Assertions.assertNull(page.get("results[2].errorKind"));
        org.junit.jupiter.api.Assertions.assertEquals(LEGACY_MESSAGE, page.getString("results[2].message"));
        org.junit.jupiter.api.Assertions.assertEquals(2, page.getInt("results[2].affectedPatients"));

        List<String> givenValues = page.getList("results.givenValue");
        org.junit.jupiter.api.Assertions.assertTrue(givenValues.contains(""), "REQUIRED group keeps the empty given value: " + givenValues);
    }

    @Test
    @TestSecurity(user = "admin", roles = "admin")
    void ascendingDirectionPutsAOnePatientGroupFirst() {
        JsonPath page = groups("?direction=ASC");

        org.junit.jupiter.api.Assertions.assertEquals(1, page.getInt("results[0].affectedPatients"));
        org.junit.jupiter.api.Assertions.assertEquals(3, page.getInt("results[5].affectedPatients"));
    }

    @Test
    @TestSecurity(user = "admin", roles = "admin")
    void groupsArePaged() {
        JsonPath page = groups("?size=2&page=1");

        org.junit.jupiter.api.Assertions.assertEquals(6, page.getInt("totalCount"));
        org.junit.jupiter.api.Assertions.assertEquals(2, page.getList("results").size());
        org.junit.jupiter.api.Assertions.assertEquals(LEGACY_MESSAGE, page.getString("results[0].message"));
        org.junit.jupiter.api.Assertions.assertNull(page.get("results[1].message"));
    }

    @Test
    @TestSecurity(user = "admin", roles = "admin")
    void groupErrorsListOnlyTheRowsOfThatGroupSortedByPatient() {
        long nodeGroup = groups("").getLong("results[0].groupId");

        given().when().get(errorsPath(runId, nodeGroup, ""))
                .then().statusCode(200)
                .body("totalCount", equalTo(4))
                .body("results.patientId", contains("P1", "P1", "P2", "P3"))
                .body("results.sourceColumn", contains("cat", "cat2", "cat", "cat"))
                .body("results[0].givenValue", equalTo("Diabetes Typ 1"));
    }

    @Test
    @TestSecurity(user = "admin", roles = "admin")
    void groupErrorsFilterByPatientCaseInsensitivelyAndPage() {
        long nodeGroup = groups("").getLong("results[0].groupId");

        given().when().get(errorsPath(runId, nodeGroup, "?patient=p2"))
                .then().statusCode(200)
                .body("totalCount", equalTo(1))
                .body("results.patientId", contains("P2"));
        given().when().get(errorsPath(runId, nodeGroup, "?size=1"))
                .then().statusCode(200)
                .body("totalCount", equalTo(4))
                .body("results.size()", equalTo(1));
    }

    @Test
    @TestSecurity(user = "admin", roles = "admin")
    void legacyGroupErrorsAreMatchedByMessage() {
        long legacyGroup = groups("").getLong("results[2].groupId");

        given().when().get(errorsPath(runId, legacyGroup, ""))
                .then().statusCode(200)
                .body("results.patientId", contains("P7", "P8"));
    }

    @Test
    @TestSecurity(user = "admin", roles = "admin")
    void groupErrorsOfAGroupWithoutAMessageAreStillListed() {
        JsonPath page = groups("");
        int index = page.getList("results.message").indexOf(null);
        // the only group without a message holds the rows of P9 and P10
        org.junit.jupiter.api.Assertions.assertEquals(2, page.getInt("results[" + index + "].affectedPatients"));
        long noMessageGroup = page.getLong("results[" + index + "].groupId");

        given().when().get(errorsPath(runId, noMessageGroup, ""))
                .then().statusCode(200)
                .body("totalCount", equalTo(2))
                .body("results.patientId", contains("P10", "P9"));
    }

    @Test
    @TestSecurity(user = "admin", roles = "admin")
    void rowsWithoutAPatientAndRowsOfAnotherRunAreNotFound() {
        given().when().get(errorsPath(runId, unknownRowId, "")).then().statusCode(404);
        given().when().get(errorsPath(runId, otherRunRowId, "")).then().statusCode(404);
    }

    @Test
    @TestSecurity(user = "not-a-member", roles = "user")
    void nonMembersOfTheCohortAreForbidden() {
        given().when().get("/connectors/runs/" + runId + "/patient-error-groups").then().statusCode(403);
        given().when().get(errorsPath(runId, 1L, "")).then().statusCode(403);
    }

    private JsonPath groups(String query) {
        return given().when().get("/connectors/runs/" + runId + "/patient-error-groups" + query)
                .then().statusCode(200).extract().jsonPath();
    }

    private static String errorsPath(long run, long groupId, String query) {
        return "/connectors/runs/" + run + "/patient-error-groups/" + groupId + "/errors" + query;
    }

    private ConnectorRunEntity run(CohortEntity cohort, ConnectorEntity connector) {
        ConnectorRunEntity run = new ConnectorRunEntity();
        run.setCohort(cohort);
        run.setConnector(connector);
        run.setKeycloakId("admin");
        run.setStatus(ImportStatusEnum.FINISHED);
        run.setProgress(100L);
        em.persist(run);
        return run;
    }

    private ConnectorRunPatientLogEntity row(ConnectorRunEntity run, String patientId, Long nodeId, String column,
                                             String value, ValidationErrorKind kind, String message) {
        ConnectorRunPatientLogEntity row = new ConnectorRunPatientLogEntity();
        row.setRun(run);
        row.setPatientId(patientId);
        row.setSchemaNodeId(nodeId);
        row.setSourceColumn(column);
        row.setGivenValue(value);
        row.setErrorKind(kind);
        row.setMessage(message);
        row.setLogType(ConnectorRunPatientLogType.MAPPING);
        logAO.persist(row);
        return row;
    }
}
