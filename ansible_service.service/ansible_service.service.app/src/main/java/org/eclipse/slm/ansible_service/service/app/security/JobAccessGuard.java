package org.eclipse.slm.ansible_service.service.app.security;

import org.eclipse.slm.ansible_service.service.app.persistence.AnsibleJobEntity;
import org.springframework.security.core.Authentication;

/**
 * Decides who may see a job. Jobs are scoped to the issuer (tenant/realm) of their owner: the owner (same issuer and
 * subject), the user the job runs on behalf of and admins of the same issuer have access; nobody has access across issuers.
 */
public class JobAccessGuard {

    /** Authority set by the API key filter of {@code common.parent.service}. */
    static final String API_KEY_AUTHORITY = "API_KEY";

    private final String adminAuthority;

    public JobAccessGuard(String adminRole) {
        if (adminRole == null || adminRole.isBlank()) {
            throw new IllegalArgumentException("adminRole must not be blank");
        }
        this.adminAuthority = "ROLE_" + adminRole;
    }

    /** True if the authentication carries the authority {@code "ROLE_" + adminRole}. */
    public boolean isAdmin(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> this.adminAuthority.equals(a.getAuthority()));
    }

    /**
     * True if the request carries a valid API key: the filter of {@code common.parent.service} sets the authority
     * {@code API_KEY} only if the {@code X-API-KEY} header matches {@code security.api-key-auth.value}. An API key is no
     * admin of an issuer ({@link #isAdmin} stays false); it is accepted only where the endpoint says so.
     */
    public boolean isApiKey(Authentication authentication) {
        return authentication != null && authentication.isAuthenticated() && authentication.getAuthorities().stream()
                .anyMatch(a -> API_KEY_AUTHORITY.equals(a.getAuthority()));
    }

    /** Cancelling is left to the owner and the admins: the user a job runs on behalf of may only look at it. */
    public boolean canCancel(AnsibleJobEntity job, String subject, String issuer, Authentication authentication) {
        if (job == null || !Issuers.same(job.getOwnerIssuer(), issuer)) {
            return false;
        }
        return subject != null && !subject.isBlank() && subject.equals(job.getOwner()) || isAdmin(authentication);
    }

    public boolean canAccess(AnsibleJobEntity job, String subject, String issuer, Authentication authentication) {
        if (job == null || !Issuers.same(job.getOwnerIssuer(), issuer)) {
            return false;
        }
        var owner = subject != null && !subject.isBlank() && subject.equals(job.getOwner());
        var onBehalfOf = subject != null && !subject.isBlank() && subject.equals(job.getOnBehalfOf());
        return owner || onBehalfOf || isAdmin(authentication);
    }
}
