package org.eclipse.slm.ansible_service.service.client;

/** Outcome of {@link AnsibleJobSubmitter#cancel}. */
public enum AnsibleJobCancelResult {
    /** The job is being canceled; it ends with status CANCELED, unless it finished in the meantime. */
    CANCEL_REQUESTED,
    /**
     * The job cannot be canceled (HTTP 409): it has already finished, or it runs on another instance of the
     * ansible_service. {@link AnsibleJobSubmitter#getJob} tells which.
     */
    NOT_CANCELABLE,
    /** No such job, or the caller may not access it (only the user who created it and admins may). */
    NOT_FOUND
}
