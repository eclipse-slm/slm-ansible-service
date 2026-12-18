package org.eclipse.slm.ansible_service.service.app.workspace;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Allowlist of the repositories that system jobs may run playbooks from
 * ({@code ansible-service.security.system-job-playbook-sources}).
 *
 * <p>System jobs run with the credentials of their targets, which the service reads itself, so the caller must not be
 * able to choose an arbitrary repository. The list fails closed: empty means no system job is accepted.
 *
 * <p>An entry is either a repository ({@code https://github.com/eclipse-slm/slm-dc-docker}, matches only that
 * repository) or a namespace ending with "/" ({@code https://github.com/eclipse-slm/}, matches every repository below
 * it). Only {@code https} URLs without user info, query, fragment, percent-encoding, empty, "." or ".." segments are
 * accepted, both as entry and as repository. Scheme and host are compared case-insensitively, the path exactly; a
 * trailing "/" or ".git" of the repository is ignored.
 */
public final class PlaybookSources {

    private final List<String> repositories;
    private final List<String> namespaces;

    /**
     * @throws IllegalArgumentException if an entry is not a valid https URL (see class comment) or has no path
     */
    public PlaybookSources(Collection<String> entries) {
        var repos = new java.util.ArrayList<String>();
        var spaces = new java.util.ArrayList<String>();
        for (var entry : entries == null ? List.<String>of() : entries) {
            if (entry == null || entry.isBlank()) {
                throw new IllegalArgumentException("Playbook source must not be blank");
            }
            var trimmed = entry.strip();
            var namespace = trimmed.endsWith("/");
            var canonical = canonical(trimmed).orElseThrow(() -> new IllegalArgumentException(
                    "Playbook source '" + entry + "' must be an https URL without user info, query, fragment, '%', "
                            + "empty, '.' or '..' segments"));
            if (canonical.indexOf('/', "https://".length()) < 0) {
                throw new IllegalArgumentException("Playbook source '" + entry
                        + "' must contain a path (a whole host is not allowed, use a namespace such as https://host/org/)");
            }
            if (namespace) {
                spaces.add(canonical + "/");
            } else {
                repos.add(canonical);
            }
        }
        this.repositories = List.copyOf(repos);
        this.namespaces = List.copyOf(spaces);
    }

    /** Whether no source is allowed (no system job is accepted). */
    public boolean isEmpty() {
        return this.repositories.isEmpty() && this.namespaces.isEmpty();
    }

    /** Whether system jobs may run playbooks from {@code repoUrl}. */
    public boolean isAllowed(String repoUrl) {
        var canonical = canonical(repoUrl);
        if (canonical.isEmpty()) {
            return false;
        }
        var repo = canonical.get();
        if (this.repositories.contains(repo)) {
            return true;
        }
        for (var namespace : this.namespaces) {
            if (repo.startsWith(namespace)) {
                return true;
            }
        }
        return false;
    }

    /**
     * {@code https://<host lower case>[:port]<path>} without trailing "/" and ".git", or empty if the URL is not
     * acceptable.
     */
    static Optional<String> canonical(String url) {
        if (url == null) {
            return Optional.empty();
        }
        var value = url.strip();
        if (value.isEmpty() || value.indexOf('%') >= 0 || value.indexOf('\\') >= 0
                || value.chars().anyMatch(c -> c <= 0x20 || c == 0x7f)) {
            return Optional.empty();
        }
        URI uri;
        try {
            uri = new URI(value);
        } catch (URISyntaxException e) {
            return Optional.empty();
        }
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.isOpaque() || uri.getRawUserInfo() != null
                || uri.getHost() == null || uri.getHost().isBlank() || uri.getRawQuery() != null
                || uri.getRawFragment() != null) {
            return Optional.empty();
        }
        var path = uri.getRawPath() == null ? "" : uri.getRawPath();
        while (path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        if (path.endsWith(".git")) {
            path = path.substring(0, path.length() - ".git".length());
        }
        if (!path.isEmpty()) {
            if (!path.startsWith("/")) {
                return Optional.empty();
            }
            for (var segment : path.substring(1).split("/", -1)) {
                if (segment.isEmpty() || segment.equals(".") || segment.equals("..")) {
                    return Optional.empty();
                }
            }
        }
        var authority = uri.getHost().toLowerCase(Locale.ROOT) + (uri.getPort() == -1 ? "" : ":" + uri.getPort());
        return Optional.of("https://" + authority + path);
    }
}
