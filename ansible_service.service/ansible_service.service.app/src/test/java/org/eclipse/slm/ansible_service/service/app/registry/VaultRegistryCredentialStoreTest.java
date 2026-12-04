package org.eclipse.slm.ansible_service.service.app.registry;

import org.eclipse.slm.vault.client.VaultClient;
import org.eclipse.slm.vault.client.VaultClientKv;
import org.eclipse.slm.vault.model.kv.KvSecrets;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VaultRegistryCredentialStoreTest {

    static final String ENGINE = "registries";
    static final String FOLDER = "registry-credentials";

    VaultClient client = mock(VaultClient.class);
    VaultClientKv kv = mock(VaultClientKv.class);
    VaultRegistryCredentialStore store = new VaultRegistryCredentialStore(() -> client, ENGINE);

    VaultRegistryCredentialStoreTest() {
        when(client.kv(anyString())).thenReturn(kv);
    }

    private static KvSecrets secrets(Map<String, String> data) {
        var s = mock(KvSecrets.class);
        when(s.getData()).thenReturn(data);
        return s;
    }

    private static String key(String prefix) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(prefix.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void putStoresPrefixUserAndPasswordInTheConfiguredEngineUnderOneKeyOfTheFolder() {
        store.put(new RegistryCredential("ghcr.io/slm-e/", "user", "token"));

        verify(client).kv(ENGINE);
        var path = ArgumentCaptor.forClass(String.class);
        var data = ArgumentCaptor.<Map<String, String>>captor();
        verify(kv).addSecretsToKvEngine(path.capture(), data.capture());
        assertThat(path.getValue()).startsWith(FOLDER + "/");
        // one flat key: the prefix contains "/" and ":" that must not create sub folders
        assertThat(path.getValue().substring(FOLDER.length() + 1)).doesNotContain("/");
        assertThat(data.getValue()).containsOnly(Map.entry("prefix", "ghcr.io/slm-e/"), Map.entry("username", "user"),
                Map.entry("password", "token"));
    }

    @Test
    void thePathOfAPrefixIsStableSoThatPutReplaces() {
        store.put(new RegistryCredential("ghcr.io/slm-e/", "user", "old"));
        store.put(new RegistryCredential("ghcr.io/slm-e/", "user", "new"));
        store.put(new RegistryCredential("ghcr.io/other/", "user", "x"));

        var paths = ArgumentCaptor.forClass(String.class);
        verify(kv, org.mockito.Mockito.times(3)).addSecretsToKvEngine(paths.capture(), org.mockito.ArgumentMatchers.anyMap());
        assertThat(paths.getAllValues().get(0)).isEqualTo(paths.getAllValues().get(1))
                .isNotEqualTo(paths.getAllValues().get(2));
    }

    @Test
    void listReadsEveryEntryOfTheFolder() {
        var a = key("ghcr.io/slm-e/");
        var b = key("registry.local:5000/team/");
        when(kv.listSecretKeysOfPath(FOLDER)).thenReturn(List.of(a, b));
        var first = secrets(Map.of("prefix", "ghcr.io/slm-e/", "username", "u1", "password", "p1"));
        var second = secrets(Map.of("prefix", "registry.local:5000/team/", "username", "u2", "password", "p2"));
        when(kv.getSecretsOfPath(FOLDER + "/" + a)).thenReturn(Optional.of(first));
        when(kv.getSecretsOfPath(FOLDER + "/" + b)).thenReturn(Optional.of(second));

        assertThat(store.list()).containsExactlyInAnyOrder(
                new RegistryCredential("ghcr.io/slm-e/", "u1", "p1"),
                new RegistryCredential("registry.local:5000/team/", "u2", "p2"));
    }

    @Test
    void listIsEmptyWithoutRegisteredRegistries() {
        when(kv.listSecretKeysOfPath(FOLDER)).thenReturn(List.of());

        assertThat(store.list()).isEmpty();
    }

    @Test
    void listSkipsEntriesThatAreNoValidCredentialInsteadOfFailingEveryPull() {
        when(kv.listSecretKeysOfPath(FOLDER)).thenReturn(List.of("sub-folder/", "broken", "gone", "ok"));
        var broken = secrets(Map.of("prefix", "ghcr.io/slm-e/", "username", "u"));
        var ok = secrets(Map.of("prefix", "ghcr.io/ok/", "username", "u", "password", "p"));
        when(kv.getSecretsOfPath(FOLDER + "/broken")).thenReturn(Optional.of(broken));
        when(kv.getSecretsOfPath(FOLDER + "/gone")).thenReturn(Optional.empty());
        when(kv.getSecretsOfPath(FOLDER + "/ok")).thenReturn(Optional.of(ok));

        assertThat(store.list()).containsExactly(new RegistryCredential("ghcr.io/ok/", "u", "p"));
        verify(kv, never()).getSecretsOfPath(FOLDER + "/sub-folder/");
    }

    @Test
    void deleteRemovesTheEntryOfThePrefixAndReportsIt() {
        var path = FOLDER + "/" + key("ghcr.io/slm-e/");
        var existing = secrets(Map.of("prefix", "ghcr.io/slm-e/"));
        when(kv.getSecretsOfPath(path)).thenReturn(Optional.of(existing));

        assertThat(store.delete("ghcr.io/slm-e/")).isTrue();

        verify(kv).deleteSecretFromKvEngine(path);
    }

    @Test
    void deleteOfAnUnknownPrefixReportsFalseAndDeletesNothing() {
        when(kv.getSecretsOfPath(anyString())).thenReturn(Optional.empty());

        assertThat(store.delete("ghcr.io/unknown/")).isFalse();

        verify(kv, never()).deleteSecretFromKvEngine(anyString());
    }
}
