package org.eclipse.slm.ansible_service.service.app.registry;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RegistryCredentialsTest {

    /** In-memory store, keeps the insertion order. */
    static class MemoryStore implements RegistryCredentialStore {
        final List<RegistryCredential> entries = new ArrayList<>();

        @Override
        public List<RegistryCredential> list() {
            return List.copyOf(entries);
        }

        @Override
        public void put(RegistryCredential credential) {
            entries.removeIf(e -> e.prefix().equals(credential.prefix()));
            entries.add(credential);
        }

        @Override
        public boolean delete(String prefix) {
            return entries.removeIf(e -> e.prefix().equals(prefix));
        }
    }

    final MemoryStore store = new MemoryStore();
    final RegistryCredentials registries = new RegistryCredentials(store);

    private static RegistryCredential credential(String prefix, String user) {
        return new RegistryCredential(prefix, user, "secret-of-" + user);
    }

    @Test
    void imageBelowANamespacePrefixUsesItsCredential() {
        store.put(credential("ghcr.io/slm-e/", "slm-e-user"));

        var found = registries.forImage("ghcr.io/slm-e/slm-cc-base/ansible-ee:main");

        assertThat(found).get().extracting(RegistryCredential::username).isEqualTo("slm-e-user");
    }

    @Test
    void longestMatchingPrefixWins() {
        store.put(credential("ghcr.io/slm-e/", "org"));
        store.put(credential("ghcr.io/slm-e/slm-cc-base/", "repo"));

        assertThat(registries.forImage("ghcr.io/slm-e/slm-cc-base/ansible-ee:1")).get()
                .extracting(RegistryCredential::username).isEqualTo("repo");
        assertThat(registries.forImage("ghcr.io/slm-e/other/ee:1")).get()
                .extracting(RegistryCredential::username).isEqualTo("org");
    }

    @Test
    void imageOfAnotherRegistryOrNamespaceHasNoCredential() {
        store.put(credential("ghcr.io/slm-e/", "u"));

        assertThat(registries.forImage("ghcr.io/eclipse-slm/ee:1")).isEmpty();
        assertThat(registries.forImage("docker.io/slm-e/ee:1")).isEmpty();
        // "slm-e-evil" is no image below the namespace "ghcr.io/slm-e/"
        assertThat(registries.forImage("ghcr.io/slm-e-evil/ee:1")).isEmpty();
    }

    @Test
    void repositoryPrefixMatchesTagsAndDigestsOfExactlyThatRepository() {
        store.put(credential("ghcr.io/slm-e/slm-cc-base/ansible-ee", "u"));

        assertThat(registries.forImage("ghcr.io/slm-e/slm-cc-base/ansible-ee")).isPresent();
        assertThat(registries.forImage("ghcr.io/slm-e/slm-cc-base/ansible-ee:main")).isPresent();
        assertThat(registries.forImage("ghcr.io/slm-e/slm-cc-base/ansible-ee@sha256:abc")).isPresent();
        assertThat(registries.forImage("ghcr.io/slm-e/slm-cc-base/ansible-ee-other:main")).isEmpty();
    }

    @Test
    void aRegisteredPrefixAllowsItsImages() {
        store.put(credential("ghcr.io/slm-e/", "u"));

        assertThat(registries.allows("ghcr.io/slm-e/slm-cc-base/ansible-ee:main")).isTrue();
        assertThat(registries.allows("ghcr.io/other/ee:1")).isFalse();
    }

    @Test
    void invalidImageReferencesAreNeverAllowedAndHaveNoCredential() {
        store.put(credential("ghcr.io/slm-e/", "u"));

        for (var image : new String[]{null, "", " ", "ghcr.io/slm-e/ee:1 --privileged", "ghcr.io/slm-e/ee\n"}) {
            assertThat(registries.allows(image)).as("allows %s", image).isFalse();
            assertThat(registries.forImage(image)).as("forImage %s", image).isEmpty();
        }
    }

    @Test
    void thePrefixMustNotBeJustTheHost() {
        // registering a host would allow every image of it
        for (var prefix : new String[]{"ghcr.io", "ghcr.io/", "/", "", "  ", "ghcr.io//"}) {
            assertThatThrownBy(() -> new RegistryCredential(prefix, "u", "p")).as("prefix '%s'", prefix)
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void prefixWithWhitespaceSchemeOrTagIsRejected() {
        for (var prefix : new String[]{"ghcr.io/slm e/", "https://ghcr.io/slm-e/", "ghcr.io/slm-e/ee:1",
                "ghcr.io/slm-e/ee@sha256:abc", "ghcr.io/slm-e/\n"}) {
            assertThatThrownBy(() -> new RegistryCredential(prefix, "u", "p")).as("prefix '%s'", prefix)
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void usernameAndPasswordAreRequired() {
        assertThatThrownBy(() -> new RegistryCredential("ghcr.io/slm-e/", " ", "p"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RegistryCredential("ghcr.io/slm-e/", "u", ""))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RegistryCredential("ghcr.io/slm-e/", null, "p"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void thePasswordNeverAppearsInToString() {
        var text = credential("ghcr.io/slm-e/", "u").toString();

        assertThat(text).contains("ghcr.io/slm-e/").contains("u").doesNotContain("secret-of-u");
    }

    @Test
    void aFailingStoreIsNotSwallowed() {
        var failing = new RegistryCredentials(new RegistryCredentialStore() {
            @Override
            public List<RegistryCredential> list() {
                throw new IllegalStateException("vault down");
            }

            @Override
            public void put(RegistryCredential credential) {
            }

            @Override
            public boolean delete(String prefix) {
                return false;
            }
        });

        // an unreachable Vault must not turn into "image not allowed" or "no credential" silently
        assertThatThrownBy(() -> failing.allows("ghcr.io/slm-e/ee:1")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> failing.forImage("ghcr.io/slm-e/ee:1")).isInstanceOf(IllegalStateException.class);
    }
}
