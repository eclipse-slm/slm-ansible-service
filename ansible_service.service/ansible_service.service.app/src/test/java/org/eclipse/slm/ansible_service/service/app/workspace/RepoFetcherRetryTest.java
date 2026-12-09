package org.eclipse.slm.ansible_service.service.app.workspace;

import com.sun.net.httpserver.HttpServer;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.errors.InvalidRemoteException;
import org.eclipse.jgit.errors.NoRemoteRepositoryException;
import org.eclipse.jgit.errors.TransportException;
import org.eclipse.jgit.transport.URIish;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.EOFException;
import java.io.IOException;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RepoFetcherRetryTest {

    static {
        RepoFetcher.isolateJGitFromGitConfig();
    }

    private static final RepoFetcher.Options LOCAL =
            new RepoFetcher.Options(Set.of("https", "file"), true, 200L * 1024 * 1024, 20_000);
    private static final RepoFetcher.Options HTTP =
            new RepoFetcher.Options(Set.of("http"), false, 200L * 1024 * 1024, 20_000);
    private static final RepoFetcher.Retry RETRY = RepoFetcher.Retry.defaults();

    @TempDir Path origin;
    @TempDir Path cache;

    private final List<Duration> sleeps = new ArrayList<>();
    private final AtomicInteger calls = new AtomicInteger();
    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    /** Fetcher whose transport fails {@code failures} times with {@code error}, then does the real JGit fetch. */
    private RepoFetcher fetcher(int failures, Exception error) {
        return new RepoFetcher(cache, LOCAL, RETRY, (repo, url, credentials) -> {
            if (calls.incrementAndGet() <= failures) {
                throw error;
            }
            RepoFetcher.jgitFetch(repo, url, credentials);
        }, sleeps::add);
    }

    /** Fetcher with the real JGit transport that counts the attempts. */
    private RepoFetcher countingFetcher(RepoFetcher.Options options) {
        return new RepoFetcher(cache, options, RETRY, (repo, url, credentials) -> {
            calls.incrementAndGet();
            RepoFetcher.jgitFetch(repo, url, credentials);
        }, sleeps::add);
    }

    private String initOrigin() throws Exception {
        try (var git = Git.init().setDirectory(origin.toFile()).setInitialBranch("main").call()) {
            Files.writeString(origin.resolve("install.yml"), "- hosts: all\n");
            git.add().addFilepattern(".").call();
            return git.commit().setMessage("init").setAuthor("t", "t@t").call().getName();
        }
    }

    /** The shape of the live failure: "cannot open git-upload-pack" caused by a DNS error. */
    private static Exception dnsFailure() throws Exception {
        return new org.eclipse.jgit.api.errors.TransportException("https://github.com/x/y.git: cannot open git-upload-pack",
                new TransportException(new URIish("https://github.com/x/y.git"), "cannot open git-upload-pack",
                        new UnknownHostException("github.com")));
    }

    @Test
    void transientErrorIsRetriedWithBackoffUntilTheFetchSucceeds() throws Exception {
        var commit = initOrigin();

        var result = fetcher(2, dnsFailure()).fetch(origin.toUri().toString(), "main", null, null);

        assertThat(result.commitId()).isEqualTo(commit);
        assertThat(calls).hasValue(3);
        assertThat(sleeps).containsExactly(Duration.ofSeconds(10), Duration.ofSeconds(20));
    }

    @Test
    void exhaustedRetriesFailWithRepoFetchExceptionAndLeaveNoCacheDir() throws Exception {
        initOrigin();

        assertThatThrownBy(() -> fetcher(Integer.MAX_VALUE, dnsFailure()).fetch(origin.toUri().toString(), "main", null, null))
                .isInstanceOf(RepoFetcher.RepoFetchException.class)
                .hasMessageContaining("cannot open git-upload-pack");
        assertThat(calls).hasValue(3);
        assertThat(sleeps).containsExactly(Duration.ofSeconds(10), Duration.ofSeconds(20));
        try (var dirs = Files.list(cache)) {
            assertThat(dirs).isEmpty();
        }
    }

    @Test
    void unknownRefIsNotRetried() throws Exception {
        initOrigin();

        assertThatThrownBy(() -> countingFetcher(LOCAL).fetch(origin.toUri().toString(), "nope", null, null))
                .isInstanceOf(RepoFetcher.RepoFetchException.class)
                .hasMessage("Ref 'nope' not found");
        assertThat(calls).hasValue(1);
        assertThat(sleeps).isEmpty();
    }

    @Test
    void missingLocalRepositoryIsNotRetried() {
        var missing = origin.resolve("missing").toUri().toString();

        assertThatThrownBy(() -> countingFetcher(LOCAL).fetch(missing, "main", null, null))
                .isInstanceOf(RepoFetcher.RepoFetchException.class);
        assertThat(calls).hasValue(1);
        assertThat(sleeps).isEmpty();
    }

    @Test
    void authenticationFailureIsNotRetried() throws Exception {
        var error = new org.eclipse.jgit.api.errors.TransportException("not authorized",
                new TransportException(new URIish("https://git/r.git"), "not authorized"));

        assertThatThrownBy(() -> fetcher(Integer.MAX_VALUE, error).fetch(origin.toUri().toString(), "main", null, null))
                .isInstanceOf(RepoFetcher.RepoFetchException.class)
                .hasMessageContaining("not authorized");
        assertThat(calls).hasValue(1);
        assertThat(sleeps).isEmpty();
    }

    @Test
    void retryNoneMakesASingleAttempt() throws Exception {
        initOrigin();
        var fetcher = new RepoFetcher(cache, LOCAL, RepoFetcher.Retry.none(), (repo, url, credentials) -> {
            calls.incrementAndGet();
            throw dnsFailure();
        }, sleeps::add);

        assertThatThrownBy(() -> fetcher.fetch(origin.toUri().toString(), "main", null, null))
                .isInstanceOf(RepoFetcher.RepoFetchException.class);
        assertThat(calls).hasValue(1);
        assertThat(sleeps).isEmpty();
    }

    @Test
    void interruptWhileWaitingEndsTheRetry() throws Exception {
        initOrigin();
        var fetcher = new RepoFetcher(cache, LOCAL, RETRY, (repo, url, credentials) -> {
            calls.incrementAndGet();
            throw dnsFailure();
        }, duration -> {
            throw new InterruptedException();
        });

        try {
            assertThatThrownBy(() -> fetcher.fetch(origin.toUri().toString(), "main", null, null))
                    .isInstanceOf(RepoFetcher.RepoFetchException.class)
                    .hasMessageContaining("cannot open git-upload-pack");
            assertThat(calls).hasValue(1);
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }

    // --- real JGit transport errors (local HTTP server, no DNS) ---

    private String serve(int status) throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            if (status == 401) {
                exchange.getResponseHeaders().add("WWW-Authenticate", "Basic realm=\"git\"");
            }
            exchange.sendResponseHeaders(status, -1);
            exchange.close();
        });
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/org/repo.git";
    }

    @Test
    void httpServerErrorIsRetried() throws Exception {
        var url = serve(503);

        assertThatThrownBy(() -> countingFetcher(HTTP).fetch(url, "main", null, null))
                .isInstanceOf(RepoFetcher.RepoFetchException.class)
                .hasMessageContaining("503");
        assertThat(calls).hasValue(3);
        assertThat(sleeps).hasSize(2);
    }

    @Test
    void httpUnauthorizedIsNotRetried() throws Exception {
        var url = serve(401);

        assertThatThrownBy(() -> countingFetcher(HTTP).fetch(url, "main", "user", "wrong"))
                .isInstanceOf(RepoFetcher.RepoFetchException.class);
        assertThat(calls).hasValue(1);
        assertThat(sleeps).isEmpty();
    }

    @Test
    void httpForbiddenIsNotRetried() throws Exception {
        var url = serve(403);

        assertThatThrownBy(() -> countingFetcher(HTTP).fetch(url, "main", null, null))
                .isInstanceOf(RepoFetcher.RepoFetchException.class);
        assertThat(calls).hasValue(1);
        assertThat(sleeps).isEmpty();
    }

    @Test
    void httpNotFoundIsNotRetried() throws Exception {
        var url = serve(404);

        assertThatThrownBy(() -> countingFetcher(HTTP).fetch(url, "main", null, null))
                .isInstanceOf(RepoFetcher.RepoFetchException.class);
        assertThat(calls).hasValue(1);
        assertThat(sleeps).isEmpty();
    }

    @Test
    void refusedConnectionIsRetried() throws Exception {
        int port;
        try (var socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            port = socket.getLocalPort();
        }
        var url = "http://127.0.0.1:" + port + "/org/repo.git";

        assertThatThrownBy(() -> countingFetcher(HTTP).fetch(url, "main", null, null))
                .isInstanceOf(RepoFetcher.RepoFetchException.class);
        assertThat(calls).hasValue(3);
        assertThat(sleeps).hasSize(2);
    }

    // --- classification and backoff ---

    @Test
    void classifiesTransportErrors() throws Exception {
        var uri = new URIish("https://github.com/x/y.git");
        assertThat(RepoFetcher.isTransient(dnsFailure())).isTrue();
        assertThat(RepoFetcher.isTransient(new TransportException(uri, "cannot open git-upload-pack",
                new ConnectException("Connection refused")))).isTrue();
        assertThat(RepoFetcher.isTransient(new TransportException(uri, "x", new SocketException("Connection reset")))).isTrue();
        assertThat(RepoFetcher.isTransient(new TransportException(uri, "x", new SocketTimeoutException("Read timed out")))).isTrue();
        assertThat(RepoFetcher.isTransient(new TransportException(uri, "x", new EOFException()))).isTrue();
        assertThat(RepoFetcher.isTransient(new TransportException(uri, "502 Bad Gateway"))).isTrue();
        assertThat(RepoFetcher.isTransient(new TransportException(uri, "500"))).isTrue();
        assertThat(RepoFetcher.isTransient(new TransportException(uri, "429 Too Many Requests"))).isTrue();

        assertThat(RepoFetcher.isTransient(new TransportException(uri, "not authorized"))).isFalse();
        assertThat(RepoFetcher.isTransient(new TransportException(uri, "git-upload-pack not permitted on 'x'"))).isFalse();
        assertThat(RepoFetcher.isTransient(new TransportException(uri, "404 Not Found"))).isFalse();
        assertThat(RepoFetcher.isTransient(new NoRemoteRepositoryException(uri, "not found"))).isFalse();
        assertThat(RepoFetcher.isTransient(new InvalidRemoteException("Invalid remote: origin"))).isFalse();
        assertThat(RepoFetcher.isTransient(new RepoFetcher.RepoFetchException("Ref 'x' not found", null))).isFalse();
        assertThat(RepoFetcher.isTransient(new IOException("disk full"))).isFalse();
    }

    @Test
    void backoffDoublesUpToTheMaximum() {
        var retry = new RepoFetcher.Retry(5, Duration.ofSeconds(10), Duration.ofSeconds(30));

        assertThat(retry.backoff(1)).isEqualTo(Duration.ofSeconds(10));
        assertThat(retry.backoff(2)).isEqualTo(Duration.ofSeconds(20));
        assertThat(retry.backoff(3)).isEqualTo(Duration.ofSeconds(30));
        assertThat(retry.backoff(4)).isEqualTo(Duration.ofSeconds(30));
    }

    @Test
    void retryValidatesItsSettings() {
        assertThatThrownBy(() -> new RepoFetcher.Retry(0, Duration.ZERO, Duration.ZERO))
                .hasMessageContaining("max-attempts");
        assertThatThrownBy(() -> new RepoFetcher.Retry(3, Duration.ofSeconds(-1), Duration.ZERO))
                .hasMessageContaining("initial-backoff");
        assertThatThrownBy(() -> new RepoFetcher.Retry(3, Duration.ofSeconds(10), Duration.ofSeconds(5)))
                .hasMessageContaining("max-backoff");
    }
}
