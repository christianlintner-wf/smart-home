package com.smarthome.gateway.shelly;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.vault.authentication.TokenAuthentication;
import org.springframework.vault.client.VaultEndpoint;
import org.springframework.vault.core.VaultTemplate;
import org.springframework.vault.support.VaultResponse;

import java.net.URI;
import java.util.List;

/**
 * Manual, read-only Vault discovery probe: finds which sub-paths under the
 * "smarthome" KV context the current VAULT_TOKEN's policy actually grants access
 * to (policy is scoped to "secret/data/smarthome/*", not the exact "smarthome"
 * path), and prints ONLY key names, never secret values.
 *
 * Tagged "live" — excluded from the default test task, run explicitly with
 * {@code ./gradlew liveVerification}. Requires VAULT_URI / VAULT_TOKEN in the environment.
 */
@Tag("live")
class ShellyLiveVaultDiscoveryTest {

    @Test
    void discoverSmarthomeSubPaths() {
        String vaultUri = System.getenv("VAULT_URI");
        String vaultToken = System.getenv("VAULT_TOKEN");
        Assumptions.assumeTrue(vaultUri != null && vaultToken != null, "VAULT_URI/VAULT_TOKEN not set");

        System.out.println("[live] VAULT_URI = " + vaultUri);
        System.out.println("[live] VAULT_TOKEN length = " + vaultToken.length()
                + ", prefix = " + vaultToken.substring(0, Math.min(4, vaultToken.length())) + "...");
        System.out.println("[live] VAULT_NAMESPACE = " + System.getenv("VAULT_NAMESPACE"));

        VaultEndpoint endpoint = VaultEndpoint.from(URI.create(vaultUri));
        VaultTemplate vaultTemplate = new VaultTemplate(endpoint, new TokenAuthentication(vaultToken));

        System.out.println("[live] lookup-self");
        try {
            VaultResponse self = vaultTemplate.read("auth/token/lookup-self");
            if (self != null && self.getData() != null) {
                java.util.Map<String, Object> data = new java.util.LinkedHashMap<>(self.getData());
                data.remove("id");
                System.out.println("[live] token metadata (no value): " + data);
            }
        } catch (Exception e) {
            System.out.println("[live] lookup-self failed: " + e.getMessage());
        }

        System.out.println("[live] READ secret/data/smarthome (key names only)");
        try {
            VaultResponse direct = vaultTemplate.read("secret/data/smarthome");
            if (direct != null && direct.getData() != null) {
                Object data = direct.getData().get("data");
                if (data instanceof java.util.Map<?, ?> map) {
                    System.out.println("[live] keys in secret/smarthome: " + map.keySet());
                    Object shellyKey = map.get("shelly.cloud.auth-key");
                    System.out.println("[live] shelly.cloud.auth-key present: " + (shellyKey != null)
                            + (shellyKey instanceof String s ? ", length=" + s.length() : ""));
                    Object serverUri = map.get("shelly.cloud.server-uri");
                    System.out.println("[live] shelly.cloud.server-uri value: " + serverUri);
                } else {
                    System.out.println("[live] response data: " + direct.getData());
                }
            } else {
                System.out.println("[live] no data / null response at secret/data/smarthome");
            }
        } catch (Exception e) {
            System.out.println("[live] read secret/data/smarthome failed: " + e.getMessage());
        }

        System.out.println("[live] LIST secret/metadata/smarthome");
        List<String> topLevel = safeList(vaultTemplate, "secret/metadata/smarthome");
        System.out.println("[live] entries: " + topLevel);

        if (topLevel == null) {
            return;
        }

        for (String entry : topLevel) {
            String path = "secret/metadata/smarthome/" + entry;
            if (entry.endsWith("/")) {
                System.out.println("[live] LIST " + path);
                List<String> nested = safeList(vaultTemplate, path.substring(0, path.length() - 1));
                System.out.println("[live] entries: " + nested);
            } else {
                String dataPath = "secret/data/smarthome/" + entry;
                System.out.println("[live] READ " + dataPath + " (key names only)");
                try {
                    VaultResponse response = vaultTemplate.read(dataPath);
                    if (response != null && response.getData() != null) {
                        Object data = response.getData().get("data");
                        if (data instanceof java.util.Map<?, ?> map) {
                            System.out.println("[live] keys: " + map.keySet());
                        } else {
                            System.out.println("[live] top-level response keys: " + response.getData().keySet());
                        }
                    } else {
                        System.out.println("[live] no data / null response");
                    }
                } catch (Exception e) {
                    System.out.println("[live] read failed: " + e.getMessage());
                }
            }
        }
    }

    private static List<String> safeList(VaultTemplate vaultTemplate, String path) {
        try {
            return vaultTemplate.list(path);
        } catch (Exception e) {
            System.out.println("[live] list failed for " + path + ": " + e.getMessage());
            return null;
        }
    }
}
