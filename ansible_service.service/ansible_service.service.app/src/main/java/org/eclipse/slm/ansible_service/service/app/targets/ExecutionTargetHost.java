package org.eclipse.slm.ansible_service.service.app.targets;

import java.util.List;
import java.util.UUID;

/** JSON-compatible with ExecutionTargetHostDTO of resource management. Contains only a credential reference: its id and
 * the path of its secret in the Vault engine {@code credentials}, which only the owner group of the credential can read. */
public record ExecutionTargetHost(String name, UUID resourceId, List<String> groups, String connectionType,
                                  Integer port, String username, UUID credentialId, String credentialPath, boolean local) {
}
