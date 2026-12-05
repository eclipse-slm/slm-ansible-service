package org.eclipse.slm.ansible_service.api.model;

/**
 * A registry whose credentials are stored in the service. The password is never returned.
 *
 * @param prefix   namespace (ending with "/") or repository whose images are pulled with the credentials
 * @param username user name of the registry login
 */
public record AnsibleRegistryDTO(String prefix, String username) {
}
