package org.eclipse.slm.ansible_service.api.model;

/**
 * Credentials for the images below {@code prefix}. A registered prefix also allows its images to run as jobs.
 *
 * @param prefix   namespace ending with "/" (e.g. {@code ghcr.io/my-org/}) or repository, with host and at least one path
 *                 segment, without scheme, tag or digest
 * @param username user name of the registry login
 * @param password password or token; write-only
 */
public record AnsibleRegistryRequest(String prefix, String username, String password) {

    @Override
    public String toString() {
        return "AnsibleRegistryRequest[prefix=" + this.prefix + ", username=" + this.username + ", password=***]";
    }
}
