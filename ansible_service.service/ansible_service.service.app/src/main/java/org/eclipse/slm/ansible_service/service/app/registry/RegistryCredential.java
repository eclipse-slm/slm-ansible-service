package org.eclipse.slm.ansible_service.service.app.registry;

/**
 * Credentials for pulling the images below {@code prefix} (a namespace ending with "/" or a repository, see
 * {@link ImagePrefixes}) from their registry. Registering a prefix also allows its images to run as jobs.
 *
 * <p>The prefix needs at least a host and one path segment: a bare host would allow every image of the registry.
 */
public record RegistryCredential(String prefix, String username, String password) {

    public RegistryCredential {
        validatePrefix(prefix);
        if (username == null || username.isBlank()) {
            throw new IllegalArgumentException("username must not be blank");
        }
        if (password == null || password.isEmpty()) {
            throw new IllegalArgumentException("password must not be empty");
        }
    }

    /** @throws IllegalArgumentException if {@code prefix} is no valid registry prefix */
    public static void validatePrefix(String prefix) {
        if (!ImagePrefixes.isValidReference(prefix)) {
            throw new IllegalArgumentException("prefix must not be blank or contain whitespace");
        }
        if (prefix.contains("://")) {
            throw new IllegalArgumentException("prefix must not contain a scheme");
        }
        var slash = prefix.indexOf('/');
        if (slash <= 0 || slash == prefix.length() - 1) {
            throw new IllegalArgumentException(
                    "prefix needs a host and a namespace or repository, e.g. ghcr.io/my-org/");
        }
        var path = prefix.substring(slash + 1);
        if (path.startsWith("/") || path.contains("//")) {
            throw new IllegalArgumentException("prefix must not contain empty path segments");
        }
        var last = prefix.substring(prefix.lastIndexOf('/') + 1);
        if (last.contains(":") || last.contains("@")) {
            throw new IllegalArgumentException("prefix must not contain a tag or digest");
        }
    }

    @Override
    public String toString() {
        return "RegistryCredential[prefix=" + this.prefix + ", username=" + this.username + ", password=***]";
    }
}
