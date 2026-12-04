package org.eclipse.slm.ansible_service.service.app.registry;

import org.eclipse.slm.vault.client.VaultClient;
import org.eclipse.slm.vault.client.VaultClientFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Supplier;

/**
 * Stores the registry credentials in a Vault KV engine, read and written with the admin client of the service. Every
 * entry lies under {@code registry-credentials/<key>} with {@code prefix}, {@code username} and {@code password}; the key
 * is the URL-safe Base64 of the prefix, because a prefix contains "/" and ":" that would create sub folders.
 *
 * <p>The engine has to exist and the Vault policy of the service needs read, write, delete and list on it.
 */
@Component
public class VaultRegistryCredentialStore implements RegistryCredentialStore {

    private static final Logger LOG = LoggerFactory.getLogger(VaultRegistryCredentialStore.class);

    static final String FOLDER = "registry-credentials";

    private final Supplier<VaultClient> admin;
    private final String engine;

    @Autowired
    public VaultRegistryCredentialStore(VaultClientFactory vaultClientFactory,
                                        @Value("${ansible-service.registries.engine:registries}") String engine) {
        this(vaultClientFactory::createAdminClient, engine);
    }

    VaultRegistryCredentialStore(Supplier<VaultClient> admin, String engine) {
        this.admin = admin;
        this.engine = engine;
    }

    @Override
    public List<RegistryCredential> list() {
        var kv = this.admin.get().kv(this.engine);
        var result = new ArrayList<RegistryCredential>();
        for (var key : kv.listSecretKeysOfPath(FOLDER)) {
            if (key.endsWith("/")) {
                continue;
            }
            kv.getSecretsOfPath(FOLDER + "/" + key).map(s -> s.getData()).ifPresent(data -> {
                try {
                    result.add(new RegistryCredential(data.get("prefix"), data.get("username"), data.get("password")));
                } catch (IllegalArgumentException e) {
                    // one broken entry must not stop the pull of every other image; the reason names no secret
                    LOG.warn("Ignoring invalid registry credential entry '{}': {}", key, e.getMessage());
                }
            });
        }
        return result;
    }

    @Override
    public void put(RegistryCredential credential) {
        var data = new LinkedHashMap<String, String>();
        data.put("prefix", credential.prefix());
        data.put("username", credential.username());
        data.put("password", credential.password());
        this.admin.get().kv(this.engine).addSecretsToKvEngine(path(credential.prefix()), data);
    }

    @Override
    public boolean delete(String prefix) {
        var kv = this.admin.get().kv(this.engine);
        var path = path(prefix);
        if (kv.getSecretsOfPath(path).isEmpty()) {
            return false;
        }
        kv.deleteSecretFromKvEngine(path);
        return true;
    }

    private static String path(String prefix) {
        return FOLDER + "/" + Base64.getUrlEncoder().withoutPadding().encodeToString(prefix.getBytes(StandardCharsets.UTF_8));
    }
}
