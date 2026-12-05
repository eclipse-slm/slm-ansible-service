package org.eclipse.slm.ansible_service.service.app.registry;

import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.Optional;

/**
 * The registries an admin registered at runtime: which credentials pull an image and which images are allowed because
 * their registry was registered.
 *
 * <p>Errors of the store (e.g. Vault unreachable) are not swallowed: they must not look like "not allowed" or
 * "no credentials".
 */
@Component
public class RegistryCredentials {

    private final RegistryCredentialStore store;

    public RegistryCredentials(RegistryCredentialStore store) {
        this.store = store;
    }

    /** @return the credential of the longest registered prefix that {@code image} lies under */
    public Optional<RegistryCredential> forImage(String image) {
        if (!ImagePrefixes.isValidReference(image)) {
            return Optional.empty();
        }
        return this.store.list().stream()
                .filter(c -> ImagePrefixes.matches(c.prefix(), image))
                .max(Comparator.comparingInt(c -> c.prefix().length()));
    }

    /** @return whether {@code image} lies under a registered prefix */
    public boolean allows(String image) {
        return forImage(image).isPresent();
    }
}
