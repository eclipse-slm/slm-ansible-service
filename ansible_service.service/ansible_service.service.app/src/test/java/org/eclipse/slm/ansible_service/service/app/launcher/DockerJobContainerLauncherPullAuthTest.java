package org.eclipse.slm.ansible_service.service.app.launcher;

import com.github.dockerjava.api.DockerClient;
import com.github.dockerjava.api.async.ResultCallback;
import com.github.dockerjava.api.command.InspectImageCmd;
import com.github.dockerjava.api.command.PullImageCmd;
import com.github.dockerjava.api.exception.NotFoundException;
import com.github.dockerjava.api.model.AuthConfig;
import org.eclipse.slm.ansible_service.service.app.registry.RegistryCredential;
import org.eclipse.slm.ansible_service.service.app.registry.RegistryCredentials;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The pull sends the credentials of the registered registry of the image. */
class DockerJobContainerLauncherPullAuthTest {

    static final String IMAGE = "ghcr.io/slm-e/slm-cc-base/ansible-ee:main";

    final DockerClient docker = mock(DockerClient.class);
    final PullImageCmd pull = mock(PullImageCmd.class);
    final RegistryCredentials registries = mock(RegistryCredentials.class);
    final DockerJobContainerLauncher launcher = new DockerJobContainerLauncher(docker, new RunnerEventParser(), registries);

    @BeforeEach
    void pullCompletesImmediately() {
        when(docker.pullImageCmd(anyString())).thenReturn(pull);
        when(pull.withAuthConfig(any())).thenReturn(pull);
        when(pull.withTag(anyString())).thenReturn(pull);
        when(pull.exec(any())).thenAnswer(invocation -> {
            var callback = (ResultCallback<?>) invocation.getArgument(0);
            callback.onComplete();
            return callback;
        });
    }

    @Test
    void pullSendsTheCredentialOfTheRegisteredPrefix() {
        when(registries.forImage(IMAGE)).thenReturn(Optional.of(new RegistryCredential("ghcr.io/slm-e/", "user", "token")));

        launcher.pullImage(IMAGE);

        var auth = ArgumentCaptor.forClass(AuthConfig.class);
        verify(pull).withAuthConfig(auth.capture());
        assertThat(auth.getValue().getUsername()).isEqualTo("user");
        assertThat(auth.getValue().getPassword()).isEqualTo("token");
        assertThat(auth.getValue().getRegistryAddress()).isEqualTo("ghcr.io");
    }

    @Test
    void theRegistryAddressKeepsThePortOfTheHost() {
        var image = "registry.local:5000/team/ee:1";
        when(registries.forImage(image)).thenReturn(Optional.of(new RegistryCredential("registry.local:5000/team/", "u", "p")));

        launcher.pullImage(image);

        var auth = ArgumentCaptor.forClass(AuthConfig.class);
        verify(pull).withAuthConfig(auth.capture());
        assertThat(auth.getValue().getRegistryAddress()).isEqualTo("registry.local:5000");
    }

    @Test
    void pullWithoutARegisteredCredentialSendsNoAuthConfig() {
        when(registries.forImage(IMAGE)).thenReturn(Optional.empty());

        launcher.pullImage(IMAGE);

        verify(pull, never()).withAuthConfig(any());
    }

    @Test
    void ensureImagePullsAMissingImageWithTheCredential() {
        var inspect = mock(InspectImageCmd.class);
        when(docker.inspectImageCmd(anyString())).thenReturn(inspect);
        when(inspect.exec()).thenThrow(new NotFoundException("no such image"));
        when(registries.forImage(IMAGE)).thenReturn(Optional.of(new RegistryCredential("ghcr.io/slm-e/", "user", "token")));

        launcher.ensureImage(IMAGE);

        verify(pull).withAuthConfig(any());
    }

    @Test
    void aFailingCredentialLookupFailsThePullInsteadOfPullingAnonymously() {
        when(registries.forImage(IMAGE)).thenThrow(new IllegalStateException("vault down"));

        assertThatThrownBy(() -> launcher.pullImage(IMAGE)).isInstanceOf(IllegalStateException.class);

        verify(docker, never()).pullImageCmd(anyString());
    }
}
