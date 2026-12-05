package org.eclipse.slm.ansible_service.service.app.registry;

/**
 * Matching of images against prefixes, shared by the static allowlist ({@code allowed-image-prefixes}) and the
 * registered registries.
 *
 * <p>A prefix ending with "/" is a namespace: every image below it matches. Any other prefix is a repository: the
 * image equals it or continues with {@code :tag} or {@code @digest}.
 */
public final class ImagePrefixes {

    private ImagePrefixes() {
    }

    /** @return whether {@code image} is a plausible image reference (not blank, no whitespace or control characters) */
    public static boolean isValidReference(String image) {
        return image != null && !image.isBlank() && image.chars().noneMatch(c -> c <= ' ' || c == 0x7f);
    }

    /** @return whether the (valid) {@code image} lies under {@code prefix} */
    public static boolean matches(String prefix, String image) {
        if (prefix.endsWith("/")) {
            return image.length() > prefix.length() && image.startsWith(prefix);
        }
        return image.equals(prefix) || image.startsWith(prefix + ":") || image.startsWith(prefix + "@");
    }
}
