package org.eclipse.slm.ansible_service.service.app.registry;

import org.eclipse.slm.ansible_service.service.app.config.AnsibleServiceProperties;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ImagePolicyTest {

    final AnsibleServiceProperties properties = new AnsibleServiceProperties(
            new AnsibleServiceProperties.Jobs(2, 20, "ghcr.io/eclipse-slm/ee:1", List.of("ghcr.io/eclipse-slm/"), 1.0, 1024,
                    1000, 0, "/tmp/repos", 240, 4.0, 8192, 100),
            null, null);
    final RegistryCredentials registries = mock(RegistryCredentials.class);
    final ImagePolicy policy = new ImagePolicy(properties, registries);

    @Test
    void imagesOfTheStaticAllowlistAreAllowedWithoutAskingTheRegistries() {
        assertThat(policy.isAllowed("ghcr.io/eclipse-slm/anything:1")).isTrue();
        assertThat(policy.isAllowed("ghcr.io/eclipse-slm/ee:1")).isTrue();

        verify(registries, never()).allows(anyString());
    }

    @Test
    void imagesOfARegisteredRegistryAreAllowed() {
        when(registries.allows("ghcr.io/slm-e/slm-cc-base/ansible-ee:main")).thenReturn(true);

        assertThat(policy.isAllowed("ghcr.io/slm-e/slm-cc-base/ansible-ee:main")).isTrue();
    }

    @Test
    void otherImagesAreNotAllowed() {
        when(registries.allows(anyString())).thenReturn(false);

        assertThat(policy.isAllowed("evil.io/ee:1")).isFalse();
    }

    @Test
    void invalidReferencesAreNotAllowedWithoutAskingTheRegistries() {
        for (var image : new String[]{null, "", " ", "ghcr.io/slm-e/ee:1 --privileged"}) {
            assertThat(policy.isAllowed(image)).as("image %s", image).isFalse();
        }

        verify(registries, never()).allows(anyString());
    }

    @Test
    void withoutRegistriesOnlyTheStaticAllowlistApplies() {
        var staticOnly = ImagePolicy.staticOnly(properties);

        assertThat(staticOnly.isAllowed("ghcr.io/eclipse-slm/ee:2")).isTrue();
        assertThat(staticOnly.isAllowed("ghcr.io/slm-e/ee:1")).isFalse();
    }

    @Test
    void anUnavailableRegistryStoreIsAnErrorNotADenial() {
        when(registries.allows(anyString())).thenThrow(new IllegalStateException("vault down"));

        assertThatThrownBy(() -> policy.isAllowed("ghcr.io/slm-e/ee:1")).isInstanceOf(IllegalStateException.class);
    }
}
