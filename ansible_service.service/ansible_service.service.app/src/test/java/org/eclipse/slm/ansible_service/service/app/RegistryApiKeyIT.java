package org.eclipse.slm.ansible_service.service.app;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The API key of the service (security.api-key-auth, as of the other SLM services) manages the registries with the real
 * security filter chain, and opens nothing else.
 *
 * <p>Vault is mocked here, so the requests use a body that is rejected by the validation before anything is stored:
 * {@code 400} proves that authentication and authorization passed, {@code 401}/{@code 403} that they did not.
 */
@TestPropertySource(properties = {
        "security.api-key-auth.enabled=true",
        "security.api-key-auth.value=it-api-key"
})
class RegistryApiKeyIT extends AbstractApplicationIT {

    private static final String INVALID_REGISTRY = "{\"prefix\":\"ghcr.io\",\"username\":\"u\",\"password\":\"p\"}";

    @Autowired MockMvc mockMvc;

    @Test
    void theApiKeyReachesTheRegistryEndpoint() throws Exception {
        mockMvc.perform(put("/admin/registries").header("X-API-KEY", "it-api-key")
                        .contentType(MediaType.APPLICATION_JSON).content(INVALID_REGISTRY))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aWrongOrMissingApiKeyIsRejected() throws Exception {
        mockMvc.perform(put("/admin/registries").header("X-API-KEY", "wrong")
                        .contentType(MediaType.APPLICATION_JSON).content(INVALID_REGISTRY))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(put("/admin/registries").contentType(MediaType.APPLICATION_JSON).content(INVALID_REGISTRY))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void theApiKeyOpensNoOtherAdminEndpoint() throws Exception {
        mockMvc.perform(get("/admin/status").header("X-API-KEY", "it-api-key")).andExpect(status().isForbidden());
        mockMvc.perform(get("/admin/images").header("X-API-KEY", "it-api-key")).andExpect(status().isForbidden());
    }

    @Test
    void theApiKeyIsNoAccessToTheJobs() throws Exception {
        mockMvc.perform(get("/jobs").header("X-API-KEY", "it-api-key")).andExpect(status().isForbidden());
    }
}
