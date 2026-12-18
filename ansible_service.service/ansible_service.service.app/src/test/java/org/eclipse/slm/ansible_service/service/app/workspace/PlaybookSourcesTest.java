package org.eclipse.slm.ansible_service.service.app.workspace;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PlaybookSourcesTest {

    PlaybookSources sources = new PlaybookSources(List.of(
            "https://github.com/eclipse-slm/", "https://git.example.com/ops/playbooks.git"));

    @ParameterizedTest
    @ValueSource(strings = {
            "https://github.com/eclipse-slm/slm-dc-docker",
            "https://github.com/eclipse-slm/slm-dc-docker.git",
            "https://github.com/eclipse-slm/slm-dc-docker/",
            " https://GitHub.com/eclipse-slm/slm-dc-docker.git ",
            "HTTPS://github.com/eclipse-slm/group/sub",
            "https://git.example.com/ops/playbooks",
            "https://git.example.com/ops/playbooks.git"})
    void allowedSources(String repo) {
        assertThat(sources.isAllowed(repo)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://github.com/eclipse-slm-evil/x",
            "https://github.com/eclipse-slm",
            "https://github.com/Eclipse-SLM/slm-dc-docker",
            "https://github.com/attacker/x",
            "https://github.com/eclipse-slm/../attacker/x",
            "https://github.com/eclipse-slm/./x",
            "https://github.com/eclipse-slm//x",
            "https://github.com/eclipse-slm/%2e%2e/attacker/x",
            "https://github.com/eclipse-slm/x%2Fy",
            "https://github.com/eclipse-slm\\..\\attacker\\x",
            "https://user@github.com/eclipse-slm/x",
            "https://github.com/eclipse-slm/x?y=1",
            "https://github.com/eclipse-slm/x#frag",
            "https://github.com:8443/eclipse-slm/x",
            "https://github.com.evil/eclipse-slm/x",
            "http://github.com/eclipse-slm/x",
            "ssh://github.com/eclipse-slm/x",
            "git@github.com:eclipse-slm/x.git",
            "file:///github.com/eclipse-slm/x",
            "https://git.example.com/ops/playbooks-other",
            "https://git.example.com/ops/playbooks/sub",
            "https://git.example.com/ops",
            ""})
    void foreignOrUnsafeSources(String repo) {
        assertThat(sources.isAllowed(repo)).isFalse();
    }

    @Test
    void nullIsNotAllowed() {
        assertThat(sources.isAllowed(null)).isFalse();
    }

    @Test
    void emptyListAllowsNothing() {
        var empty = new PlaybookSources(List.of());
        assertThat(empty.isEmpty()).isTrue();
        assertThat(empty.isAllowed("https://github.com/eclipse-slm/slm-dc-docker")).isFalse();
        assertThat(new PlaybookSources(null).isEmpty()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {" ", "http://github.com/eclipse-slm/", "https://github.com/", "https://github.com",
            "https://u@github.com/org/", "https://github.com/a/../b/", "github.com/eclipse-slm/",
            "https://github.com/org%2f/"})
    void invalidEntriesAreRejected(String entry) {
        assertThatThrownBy(() -> new PlaybookSources(List.of(entry))).isInstanceOf(IllegalArgumentException.class);
    }
}
