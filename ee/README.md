# SLM Ansible Execution Environments

Container images the `ansible_service` runs its jobs in (`ansible-runner run /runner -p <playbook>`).
**Jobs install nothing at start**: the service does not run `ansible-galaxy`, so everything a playbook uses must be in
its image.

```
ghcr.io/eclipse-slm/slm-ansible-service/ee-base:<base version>     python 3.13, ansible-core 2.22, ansible-runner 2.4, ssh/git, user 1000:0
ghcr.io/eclipse-slm/ansible-ee-<name>:<tag>            FROM base + the collections, roles, Python packages of one capability or profiler
```

This directory holds only the base image (`<base version>` from [`base/VERSION`](base/VERSION), e.g. `2.22-1`; it is
also the default image of jobs). The images of capabilities and profilers are defined and built **in their
repositories** (see [Capability images](#capability-images); e.g. `ansible-ee-pr-ansible-facts` in
`eclipse-slm/slm-pr-ansible-facts`). CI (`build-core.yml`, job `execution-environments`) builds and pushes the base
image with `build.sh`:

| Event | Base image |
|---|---|
| push to `develop` | `:<base version>` (only if new), `:develop` |
| release | `:<base version>` (only if new), `:latest` |
| branch deploy | `:<branch tag>` (never the version tag) |

## Base image version

The base image has its **own version**, independent of the SLM version: [`base/VERSION`](base/VERSION):
`<ansible-core major.minor>-<n>`, e.g. `2.22-1` = ansible-core 2.22, first image of that line. `<n>` counts every other
change of `base/` (an ansible-core patch release, Python, ansible-runner, tools); a new ansible-core minor starts again
at 1 (`2.23-1`). `build.sh` fails if the ansible-core of the built image does not match the version. Capability images
and the default image of jobs pin such a version, so a capability tag always runs on the same base.

| Base version | Contents |
|---|---|
| `1.0.0` | Python 3.12, ansible-core 2.17 (end of life since Nov 2025), ansible-runner 2.4 (old semantic version scheme) |
| `2.22-1` | Python 3.13, ansible-core 2.22, ansible-runner 2.4 |
| `2.16-1` | Python 3.12, ansible-core 2.16, ansible-runner 2.4 (legacy line, see below) |

### Legacy line `2.16` (targets with Python 2.7 or 3.6)

ansible-core 2.22 needs Python >= 3.9 on the target, 2.17 Python >= 3.7. **2.16 is the last release that supports targets
with Python 2.7 and 3.6** (Python 3.4 is not supported by any of them; point `ansible_python_interpreter` at an
installed `python2.7` on such a host). The legacy line is a second base image of the same repository:

| | default line | legacy line |
|---|---|---|
| Version file | `base/VERSION` | `base/VERSION-2.16` |
| Control side | Python 3.13, `base/requirements.txt` | Python 3.12 (2.16 needs 3.10-3.12), `base/requirements-2.16.txt` |
| Build | `./build.sh` | `EE_BASE_LINE=2.16 ./build.sh` |
| Moving tags | `develop`, `latest`, branch tag | the same with the suffix `-2.16` (`develop-2.16`, ...) |

Both lines are built from `base/Dockerfile` (build arguments `PYTHON_IMAGE`, `REQUIREMENTS`) and published by CI.
Capabilities and profilers for old targets build `FROM ee-base:2.16-1` and use only modules that run on the target's
Python (ansible.builtin without Python-3-only features); the default image of jobs stays on the default line. Do not move
the legacy line to ansible-core 2.17 or newer: it exists because of the targets.

* **A published base version is immutable.** Before pushing `ee-base:<base version>`, `build.sh` checks
  whether the tag already exists in the registry (`docker manifest inspect`). If it does, the version tag is not pushed
  again (log message: bump `base/VERSION`); the moving tags (`develop`, `latest`, branch tag) are pushed anyway. If the
  registry cannot be queried, a push aborts instead of risking an overwrite.
* CI warns (`::warning::`) if files below `base/` changed in the pushed commits without a change of `base/VERSION`
  while that version is already published.
* **Releasing a new base version:** change `base/` and bump `base/VERSION` in the same pull request (`<n>` + 1, or
  `<new major.minor>-1` for a new ansible-core line; check the playbooks against its porting guide). After the merge to `develop`
  the CI publishes `ee-base:<new version>`. Then move consumers deliberately: the default image
  `ansible-service.jobs.default-image` (`application.yml`, `ghcr.io/eclipse-slm/slm-ansible-service/ee-base:<version>`) and the
  `ARG BASE_IMAGE` of the capability Dockerfiles (new capability tag).

## Files

| File | Purpose |
|---|---|
| `base/Dockerfile`, `base/requirements.txt`, `base/requirements-2.16.txt`, `base/VERSION`, `base/VERSION-2.16` | Base image of both lines, no capability specific content |
| `molecule/Dockerfile`, `molecule/requirements.*` | Test variant `<image>:<tag>-molecule` of a capability image with the molecule drivers of the container tests and the Jenkins VM tests (see [Molecule tests](#molecule-tests)) |
| `molecule/scenario/` | Template of a molecule container scenario (`molecule.yml`, systemd `Dockerfile.j2`) |
| `build.sh` | Builds the base image, optional push (retried) |

`ANSIBLE_COLLECTIONS_PATH` and `ANSIBLE_ROLES_PATH` point to the baked-in locations; the job's own `roles/` directory
(from the playbook repository) still takes precedence.

Unreachable hosts fail fast: the base image sets `ANSIBLE_TIMEOUT=10` (SSH connect timeout in seconds) and
`ANSIBLE_SSH_RETRIES=1`. They only affect connecting, not the duration of tasks. Environment variables win over an
`ansible.cfg`; change them in `base/Dockerfile` (or `ENV` of a capability image) if a slow network needs more.

## Build and publish

```bash
./build.sh                                        # base :<base version> (dry run: logs the pushes)
echo "$TOKEN" | docker login ghcr.io -u <user> --password-stdin
EXTRA_TAGS=latest PUSH=true ./build.sh
```

Variables:

| Variable | Meaning |
|---|---|
| `ANSIBLE_EE_BASE_VERSION` | Tag of the base image (default: content of `base/VERSION`) |
| `ANSIBLE_EE_REGISTRY` | Repository namespace (default `ghcr.io/eclipse-slm`) |
| `PUSH=true` | Push after the build; otherwise a dry run that only logs what would be pushed |
| `EXTRA_TAGS` | Additional (moving) tags, e.g. `develop` or a branch tag |
| `BASE_EXTRA_TAGS` | Additional tags as well (kept for compatibility) |
| `PUSH_BASE_VERSION=false` | Never push the version tag of the base image (branch deploys) |

The build needs network access (PyPI). CI publishes the image (see above and `RELEASE.md`).

## How the service picks the image

* Each `AnsibleAction` of a capability may set `image`. In `capability.json` of a capability repository it is
  `"image": "ghcr.io/eclipse-slm/ansible-ee-docker:${capability.version}"`: the git import of Resource Management
  replaces the placeholder with the imported tag, so the image tag is the tag of the capability's playbooks. The
  same holds for `profiler.json` of a profiler repository with the placeholder `${profiler.version}`. The
  initializer still replaces `${slm.version}` in inline entries of its init files (with `ansible-ee.version` /
  `ANSIBLE_EE_VERSION`, else its own version).
* The image must match `ansible-service.jobs.allowed-image-prefixes` (default `ghcr.io/eclipse-slm/`) or a registry registered with
  `PUT /admin/registries`; that is also how an image of a private registry gets its pull credentials (see the
  [README](../README.md#private-registries)).
* Actions without `image` run in `ansible-service.jobs.default-image`
  (`ghcr.io/eclipse-slm/slm-ansible-service/ee-base:2.22-1`, overridable), the bare base image without collections or
  roles. A capability whose playbooks only need `ansible.builtin` (e.g. CODESYS) needs no own image.
* `ANSIBLE_EE_VERSION` in `stack/build/.env` equals `SLM_VERSION`; it only resolves `${slm.version}` in inline init
  entries and does not determine the base image version.

## Capability images

A capability that needs collections, roles or Python packages has a directory `execution-environment/` in its
repository:

```
execution-environment/
  Dockerfile          FROM a pinned base version, installs the files below
  requirements.yml    collections (ansible-galaxy format)
  roles.yml           roles
  requirements.txt    Python packages
```

The `Dockerfile` pins the base version (not `develop` or `latest`):

```dockerfile
ARG BASE_IMAGE=ghcr.io/eclipse-slm/slm-ansible-service/ee-base:2.22-1
FROM ${BASE_IMAGE}
```

It calls the reusable workflow of this repository
([`.github/workflows/build-execution-environment.yml`](../../.github/workflows/build-execution-environment.yml)):

```yaml
jobs:
  execution-environment:
    uses: eclipse-slm/slm-ansible-service/.github/workflows/build-execution-environment.yml@main
    with:
      image: ghcr.io/eclipse-slm/ansible-ee-<name>
    permissions:
      contents: read
      packages: write
```

A tag `X.Y.Z` of the capability pushes `ghcr.io/eclipse-slm/ansible-ee-<name>:X.Y.Z`, a branch push `:<branch>`, a
pull request only builds. The capability definition references it with `"image": "ghcr.io/eclipse-slm/ansible-ee-<name>:<tag>"`
next to `"ref": "<tag>"`.

`image` is always the full name; its host is the registry. An image in another registry (e.g. a private GitLab
registry) needs credentials with write access, passed as secrets:

```yaml
    with:
      image: registry.example.org/group/project/ansible-ee
    secrets:
      registry-username: ${{ secrets.REGISTRY_USER }}
      registry-password: ${{ secrets.REGISTRY_TOKEN }}
```

The Ansible Service then pulls it with the credentials of a registered registry (see "Private registries" in the
README). A capability may use its own workflow instead, as long as the image follows the same
conventions (user `1000:0`, working directory `/runner`, `ansible-runner` on the path) and matches the allowed prefixes.

## Molecule tests

Playbooks of a capability are tested with molecule **in the execution environment of the capability**, so the test
environment equals the runtime environment: same ansible-core, collections, roles and Python packages, nothing is
installed at test time (eclipse-slm/slm#97). Two kinds of tests use it:

* **Container tests in GitHub Actions** (fast, on every pull request): molecule docker driver, one privileged systemd
  container per platform, for the capabilities that only install packages and services on one host.
* **VM tests on Jenkins** (OpenStack or vSphere VMs, the `Jenkinsfile` of a capability repository): older
  distributions, kernel and network features, clusters. Jenkins results are not reported to GitHub.

### Test image `<image>:<tag>-molecule`

[`molecule/Dockerfile`](molecule/Dockerfile) builds `FROM` a capability image and adds, with the versions pinned in
this repository:

| Package | Version | File |
|---|---|---|
| molecule, ansible-compat | 26.6.0 | `molecule/requirements.txt` |
| molecule-plugins[docker] (docker driver) | 26.7.15 | `molecule/requirements.txt` |
| community.docker, ansible.posix (collections of the docker driver) | 5.4.1, 2.2.2 | `molecule/requirements.yml` |
| docker CLI (connection plugin `community.docker.docker`) | 29.10.1 | `ARG DOCKER_CLI_IMAGE` |
| openstacksdk, python-openstackclient (`openstack` CLI) | 4.26.0, 10.7.0 | `molecule/requirements.txt` |
| openstack.cloud, community.crypto (OpenStack VM scenarios on Jenkins) | 2.7.0, 3.6.0 | `molecule/requirements.yml` |
| pyvmomi, vmware-vcenter (vSphere Automation SDK) | 9.1.2.0, 9.1.2.0 | `molecule/requirements.txt` |
| community.vmware, vmware.vmware (vSphere VM scenarios on Jenkins) | 5.10.0, 2.13.0 | `molecule/requirements.yml` |

* Every Python package of the capability image is a constraint of the `pip install`: the test tools must not up- or
  downgrade a runtime package, otherwise the build fails. molecule and ansible-compat from 26.8 on exclude
  ansible-core 2.17: an image on `ee-base:1.0.0` gets the older pins of `molecule/requirements-core-2.17.txt`
  (the Dockerfile picks the file by the ansible-core of the image); remove that file once no capability is on 1.x.
* The collections go to `/usr/share/ansible/molecule-collections`, which comes **after** the collections of the image
  in `ANSIBLE_COLLECTIONS_PATH`, so a version baked into the capability image wins. A playbook could still use
  `community.docker` / `ansible.posix` in a test although the runtime image lacks them; list every collection the
  playbooks use in `execution-environment/requirements.yml`.
* User `1000:0` and the environment of the capability image are kept.
* The OpenStack and vSphere packages are what the create/destroy playbooks of the Jenkins VM scenarios use (roles
  `ipa-big.molecule_openstack` / `molecule_openstack`: `openstack.cloud.*`, `community.crypto.openssh_keypair`, the
  `openstack` CLI; role `molecule_vsphere`: `community.vmware.vmware_guest*`, `vmware_content_deploy_ovf_template`).
  community.vmware 5.x is the last major for ansible-core 2.17. The roles themselves are test-only and stay in the
  repository's root `requirements.yml` (installed by the Jenkinsfile).

The reusable workflow [`build-execution-environment.yml`](../../.github/workflows/build-execution-environment.yml)
builds it right after the capability image (input `molecule`, default `true`) with the same tag rules plus the suffix
`-molecule`:

| Event in the capability repository | Capability image | Test image |
|---|---|---|
| tag `X.Y.Z` | `ghcr.io/eclipse-slm/ansible-ee-<name>:X.Y.Z` | `ghcr.io/eclipse-slm/ansible-ee-<name>:X.Y.Z-molecule` |
| push to `main` | `:main` | `:main-molecule` |
| pull request | build only | build only |

### VM tests on Jenkins

The `Jenkinsfile` of a capability runs molecule in the test image of the capability (pilots: `slm-dc-k3s-single` on
OpenStack; `slm-dc-k8s`, `slm-dc-k3s`, `slm-dc-docker-swarm` on vSphere):

* Image: `ghcr.io/eclipse-slm/ansible-ee-<name>:<tag>-molecule` for a tag build, `:main-molecule` for every other build
  (`<name>` from the `image` of `capability.json`), pulled at the start of the job (`inside()` would reuse a stale
  local `:main-molecule`). The job parameter / environment variable `MOLECULE_TEST_IMAGE` overrides it. The former
  `MOLECULE_DOCKER_IMAGE` (generic molecule image, set in the Jenkins configuration) is no longer used.
* `:main-molecule` is the execution environment of `main`: a change of `execution-environment/` on a branch is tested
  on Jenkins only after its merge; the EE build of the pull request in GitHub Actions covers the image itself.
* The container runs as root (`-u root`, Jenkins workspace permissions); the environment of the image
  (`ANSIBLE_COLLECTIONS_PATH`, `ANSIBLE_ROLES_PATH`) is kept, molecule adds the roles of the repository.
* Only test-only dependencies are installed at test time: the create/destroy role of the root `requirements.yml`
  (`molecule_vsphere`, `ipa-big.molecule_openstack`) with `ansible-galaxy role install -r requirements.yml` into the
  roles path of the (throwaway) container. Nothing of the execution environment is installed again, and scenarios have
  no own `requirements.yml` (molecule's galaxy dependency would put older collections in front of the image's).
  `molecule_vsphere` gets `control_node_pip_packages: []`, its pyVmomi / vSphere Automation SDK come from the image.
* Scenarios use the driver `default` (molecule 6 renamed the former `delegated` driver).
* Credentials as environment variables: `OS_AUTH_URL`, `OS_USERNAME`, `OS_PASSWORD` (OpenStack);
  `VSPHERE_HOSTNAME`, `VSPHERE_USER`, `VSPHERE_PASSWORD` (vSphere).

### Container tests in GitHub Actions

The reusable workflow [`molecule-container-test.yml`](../../.github/workflows/molecule-container-test.yml) runs
`molecule test -s <scenario>` for a list of platforms, each platform as a parallel job:

1. Job `image` builds the capability image of the tested commit and its test variant (as above) and passes it to the
   test jobs as artifact. Pull requests therefore test their own execution environment although it is never pushed.
2. Each test job starts the test image with the Docker socket of the runner (`--group-add` of the socket's group, user
   `1000:0`) and the checked out repository; molecule's docker driver builds the platform image from the scenario's
   `Dockerfile.j2` and starts it as privileged container with systemd as PID 1 next to the test container.

Inputs: `image` (full name as in the build workflow, e.g. `ghcr.io/eclipse-slm/ansible-ee-cc-base`; only built locally), `context` (default `execution-environment`), `ee-image` (see below),
`scenario` (default `container`), `working-directory` (default `.`), `platforms` (JSON list of `{"name", "image"}`,
passed as `MOLECULE_PLATFORM_NAME` / `MOLECULE_IMAGE`).

A capability without own execution environment (it runs in the default image of the ansible_service, e.g.
`slm-dc-codesys`) sets `ee-image` instead of `image`, e.g. `ee-image: ghcr.io/eclipse-slm/slm-ansible-service/ee-base:2.22-1`
(the value of `ansible-service.jobs.default-image`): job `image` then pulls that image and builds only the test variant
FROM it.

Default platforms (runner `ubuntu-24.04`, cgroup v2):

| Platform | Image | systemd |
|---|---|---|
| Ubuntu 22.04, 24.04, 26.04 | `ubuntu:22.04`, `ubuntu:24.04`, `ubuntu:26.04` | 249, 255, 259 |
| Debian 12, 13 | `debian:12`, `debian:13` | 252, 257 |
| EL 9, 10 (AlmaLinux) | `almalinux:9`, `almalinux:10` | 252, 257 |

Only current releases are tested in containers. Ubuntu 18.04 / 20.04, Debian 11 and CentOS 7 / 8 are end of life or
have a systemd that does not run reliably as PID 1 in a container on cgroup v2 hosts; they stay with the Jenkins VM
matrix. The images are the official distribution images (Docker Official Images; AlmaLinux as RHEL-compatible
distribution with official images for 9 and 10), extended by the scenario's `Dockerfile.j2` with systemd, python3 and
sudo only, so a role cannot rely on packages that a minimal server lacks, and new releases (e.g. `ubuntu:26.04`) are
available on the day of the release without depending on third-party test images.

#### Adding container tests to a capability repository

1. Copy [`molecule/scenario/`](molecule/scenario) to `molecule/container/` of the repository. Adjust `groups` (the
   inventory groups of the playbooks) and `converge` (the install playbook).
2. Add `prepare.yml` if the role expects something a typical server has but a minimal container lacks (e.g. iptables,
   firewalld), `verify.yml` (state after install) and `side_effect.yml` (import the uninstall playbook and verify the
   removal). The `test_sequence` runs create, prepare, converge (install), verify, side_effect (uninstall + checks),
   destroy.
3. Add `.github/workflows/molecule.yml`:

   ```yaml
   on:
     pull_request:
     push:
       branches: [main]
     workflow_dispatch:
     schedule:
       - cron: '17 4 * * 1'  # weekly: detects breakage from updated distribution images
   jobs:
     molecule:
       uses: eclipse-slm/slm-ansible-service/.github/workflows/molecule-container-test.yml@main
       with:
         image: ghcr.io/eclipse-slm/ansible-ee-<name>
       permissions:
         contents: read
   ```

4. Document the tested platforms in the compatibility matrix of the repository's README (container tests in GitHub
   Actions, VM tests on Jenkins). Pilot: [eclipse-slm/slm-cc-base](https://github.com/eclipse-slm/slm-cc-base).

Locally (Docker on a cgroup v2 host; molecule creates and removes the container `<MOLECULE_PLATFORM_NAME>` and the
image `molecule_local/<image>`):

```bash
docker run --rm -v /var/run/docker.sock:/var/run/docker.sock --group-add "$(stat -c %g /var/run/docker.sock)" \
  -v "$PWD:$PWD" -w "$PWD" -e MOLECULE_IMAGE=debian:13 -e MOLECULE_PLATFORM_NAME=debian13 \
  ghcr.io/eclipse-slm/ansible-ee-cc-base:main-molecule molecule test -s container
```

The repository must be writable for uid 1000 (molecule writes below it).

#### Limits of container tests

* **Shared kernel**: all containers use the kernel of the runner. Kernel modules, sysctl, kernel versions,
  AppArmor/SELinux and the real behaviour of firewalls (iptables/nftables/firewalld run in the container's network
  namespace only) cannot be tested.
* **No Windows** targets.
* **Docker-in-Docker** is limited: a role that installs Docker (e.g. `slm-dc-docker`) can install the packages and
  start the daemon in a privileged container, but storage driver, networking and long-running containers differ
  from a VM.
* **Clusters** (`slm-dc-k8s`, `slm-dc-k3s`, `slm-dc-docker-swarm`) need several hosts with their own kernels and
  stay on VMs (Jenkins).
* Each test job is a single host; the inventory groups come from `groups` of the platform.

Suitable for container tests (#97): `slm-cc-base` (pilot), `ansible-role-resource-self-description-service`,
`slm-dc-codesys`, `slm-dc-docker-portainer` (probably), `slm-dc-docker` (with the Docker-in-Docker limits).
