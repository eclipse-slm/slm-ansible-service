package org.eclipse.slm.ansible_service.service.app.registry;

import org.eclipse.slm.ansible_service.service.app.config.AnsibleServiceProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Which images a job may run: the default image and {@code allowed-image-prefixes} of the configuration, plus the
 * images below a registry that an admin registered at runtime (see {@link RegistryCredentials}).
 *
 * <p>The configuration is checked first and without asking the registries; an unavailable registry store is an error,
 * not a denial.
 */
@Component
public class ImagePolicy {

    private final AnsibleServiceProperties properties;
    /** {@code null}: only the configuration applies. */
    private final RegistryCredentials registries;

    @Autowired
    public ImagePolicy(AnsibleServiceProperties properties, RegistryCredentials registries) {
        this.properties = properties;
        this.registries = registries;
    }

    /** A policy that knows only the configuration, without registered registries. */
    public static ImagePolicy staticOnly(AnsibleServiceProperties properties) {
        return new ImagePolicy(properties, null);
    }

    public boolean isAllowed(String image) {
        if (!ImagePrefixes.isValidReference(image)) {
            return false;
        }
        if (this.properties.requireJobs().isImageAllowed(image)) {
            return true;
        }
        return this.registries != null && this.registries.allows(image);
    }
}
