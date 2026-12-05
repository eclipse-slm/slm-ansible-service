package org.eclipse.slm.ansible_service.service.app.registry;

import java.util.List;

/** Persistent storage of the registered registry credentials. */
public interface RegistryCredentialStore {

    List<RegistryCredential> list();

    /** Creates the entry of the prefix or replaces it. */
    void put(RegistryCredential credential);

    /** @return whether an entry of the prefix existed */
    boolean delete(String prefix);
}
