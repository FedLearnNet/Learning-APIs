package eval.agent.etl.setting;

import io.quarkus.test.junit.QuarkusTestProfile;

import java.util.HashMap;
import java.util.Map;

public class AcetlEvaluationProfile implements QuarkusTestProfile {

    // Realm whose tokens the datamodeler of eval-dind accepts
    private static final String GLOBAL_AUTH_URL = "https://staging.featurecloud.ai/feddb/global-auth/realms/FederatedDB_Global";

    @Override
    public Map<String, String> getConfigOverrides() {
        Map<String, String> overrides = new HashMap<>(Map.of(
                "quarkus.oidc.enabled", "false",
                "flnet.global.socket.enabled", "false",
                // A harmonization sends the whole table in one message, over the default 1 MB with many added columns
                "flnet.connector.app-transform-max-message-bytes", "16777216",
                "quarkus.test.hang-detection-timeout", "60m"));
        // The step log of the agent per node only with -Deval.agent-log=true; AcetlProgress logs the progress
        if (!Boolean.getBoolean("eval.agent-log")) {
            overrides.put("quarkus.log.category.\"bio.cosy.feddb.local.agent.etl.transform.helper.EtlAgentLog\".level", "WARN");
        }
        // The datamodeler needs a login: a token of the test user (flnet.global.auth), as in the dev profile
        overrides.put("quarkus.oidc-client.global-websocket.auth-server-url",
                System.getProperty("eval.global-auth-url", GLOBAL_AUTH_URL));
        // The configuration of the setting ends the mode, e.g. real-no-review (see eval-dind/run_protocol.sh)
        String mode = System.getProperty("eval.mode", "");
        if (mode.endsWith("-matcher-only")) {
            overrides.put("flnet.connector.agent.matcher-only", "true");
        } else if (mode.endsWith("-no-review")) {
            overrides.put("flnet.connector.agent.review", "false");
            overrides.put("flnet.connector.agent.review-agents", "false");
        } else if (mode.endsWith("-no-writer")) {
            overrides.put("flnet.connector.agent.writer", "false");
        }
        return overrides;
    }
}
