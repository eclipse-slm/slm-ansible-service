#!/usr/bin/env bash
# Builds (and optionally pushes) the base Execution Environment of the SLM ansible_service, `ee-base`, which is
# also the default image of jobs. The images of capabilities and profilers are built by their own repositories from
# an `execution-environment/` directory (see README.md). CI-agnostic: only needs docker.
#
#   ./build.sh                 # default line (ansible-core 2.22, base/VERSION)
#   EE_BASE_LINE=2.16 ./build.sh   # legacy line (ansible-core 2.16, base/VERSION-2.16)
#
# Two lines exist: the default line and the legacy line `2.16` for targets with Python 2.7 or 3.6 (ansible-core 2.16 is
# the last release that supports them, 2.17 needs Python 3.7 on the target). The Dockerfile is the same, the line sets
# the Python image of the control side (2.16 needs Python 3.10-3.12), the requirements file and the version file. Moving
# tags of the legacy line carry the suffix -2.16 (e.g. develop-2.16), so `latest` and `develop` stay on the default line.
#
# The base image has its own version, independent of the SLM version: base/VERSION, <ansible-core major.minor>-<n>,
# e.g. 2.22-1 = ansible-core 2.22, first image of that line; n counts every other change of base/ (an ansible-core patch
# release, Python, ansible-runner, tools). The build fails if the ansible-core of the image does not match the version.
# A published base version is immutable: if <registry>/ee-base:<base version> already exists, it is not pushed again
# (a change of base/ requires bumping base/VERSION). Moving tags (EXTRA_TAGS, BASE_EXTRA_TAGS) are always pushed.
#
#   ANSIBLE_EE_BASE_VERSION  tag of the base image (default: content of base/VERSION)
#   ANSIBLE_EE_REGISTRY repository namespace (default: ghcr.io/eclipse-slm/slm-ansible-service)
#   PUSH=true           push after the build (docker login to the registry first); otherwise a dry run that only
#                       logs what would be pushed
#   EXTRA_TAGS          space separated additional tags, e.g. "develop" or "latest"
#   BASE_EXTRA_TAGS     space separated additional tags as well, e.g. a branch tag (kept for compatibility)
#   PUSH_BASE_VERSION=false  never push the base image with its version tag (e.g. branch deploys)
set -euo pipefail
cd "$(dirname "$0")"

REGISTRY="${ANSIBLE_EE_REGISTRY:-ghcr.io/eclipse-slm/slm-ansible-service}"
LINE="${EE_BASE_LINE:-default}"
case "$LINE" in
  default) VERSION_FILE=base/VERSION; PYTHON_IMAGE=python:3.13-slim; REQUIREMENTS=requirements.txt; TAG_SUFFIX="" ;;
  2.16)    VERSION_FILE=base/VERSION-2.16; PYTHON_IMAGE=python:3.12-slim; REQUIREMENTS=requirements-2.16.txt; TAG_SUFFIX="-2.16" ;;
  *) echo "Unknown EE_BASE_LINE '$LINE' (default or 2.16)" >&2; exit 1 ;;
esac
BASE_VERSION="${ANSIBLE_EE_BASE_VERSION:-$(tr -d '[:space:]' < "$VERSION_FILE")}"
BASE="${REGISTRY}/ee-base"
PUSH="${PUSH:-false}"
[ -n "$BASE_VERSION" ] || { echo "No base version (${VERSION_FILE} is empty)" >&2; exit 1; }

[ "$#" -eq 0 ] || { echo "Usage: $0 (no arguments; profiler and capability images are built by their repositories)" >&2; exit 1; }

push() { # <image:tag>; ghcr.io sporadically answers "unknown blob" for layers that were just pushed, so retry
  if [ "$PUSH" != "true" ]; then echo "[dry run] would push $1"; return 0; fi
  local attempt
  for attempt in 1 2 3; do
    docker push "$1" && return 0
    [ "$attempt" -lt 3 ] || { echo "Push of $1 failed" >&2; return 1; }
    echo "Push of $1 failed (attempt $attempt), retrying"; sleep $((attempt * 10))
  done
}

remote_exists() { # <image:tag>; 0 = exists, 1 = does not exist, 2 = unknown (registry not reachable, no access, ...)
  local out
  if out=$(docker manifest inspect "$1" 2>&1); then return 0; fi
  if grep -qiE 'no such manifest|manifest unknown' <<<"$out"; then return 1; fi
  echo "Cannot check whether $1 exists: $out" >&2
  return 2
}

build() { # <image> <tag> <space separated extra tags> <extra docker build args...>
  local image="$1" tag="$2" extra="$3"; shift 3
  local tags=(-t "${image}:${tag}")
  for t in $extra; do tags+=(-t "${image}:${t}"); done
  docker build "${tags[@]}" "$@"
  echo "Built ${image}:${tag} ${extra}"
}

push_base() {
  local rc=0
  if [ "${PUSH_BASE_VERSION:-true}" != "true" ]; then
    echo "Not pushing ${BASE}:${BASE_VERSION} (PUSH_BASE_VERSION=${PUSH_BASE_VERSION})"
  else
    remote_exists "${BASE}:${BASE_VERSION}" || rc=$?
    case "$rc" in
      0) echo "${BASE}:${BASE_VERSION} already exists and is immutable: not pushing it again." \
              "If base/ changed, bump ee/base/VERSION." ;;
      1) push "${BASE}:${BASE_VERSION}" ;;
      *) if [ "$PUSH" = "true" ]; then
           echo "Refusing to push ${BASE}:${BASE_VERSION} without knowing whether it already exists" >&2; return 1
         fi
         push "${BASE}:${BASE_VERSION}" ;;
    esac
  fi
  for t in ${EXTRA_TAGS:-} ${BASE_EXTRA_TAGS:-}; do push "${BASE}:${t}${TAG_SUFFIX}"; done
}

EXTRA_BUILD_TAGS=""
for t in ${EXTRA_TAGS:-} ${BASE_EXTRA_TAGS:-}; do EXTRA_BUILD_TAGS="$EXTRA_BUILD_TAGS ${t}${TAG_SUFFIX}"; done
build "$BASE" "$BASE_VERSION" "$EXTRA_BUILD_TAGS" -f base/Dockerfile \
  --build-arg "PYTHON_IMAGE=${PYTHON_IMAGE}" --build-arg "REQUIREMENTS=${REQUIREMENTS}" base

# The version names the ansible-core line of the image (<major.minor>-<n>); a mismatch is a forgotten bump of base/VERSION
ansible_core=$(docker run --rm "${BASE}:${BASE_VERSION}" python -c 'import ansible.release; print(ansible.release.__version__)')
case "$BASE_VERSION" in
  "${ansible_core%.*}-"[0-9]*) echo "${BASE}:${BASE_VERSION} contains ansible-core ${ansible_core}" ;;
  *) echo "${VERSION_FILE} ${BASE_VERSION} does not match the ansible-core of the image (${ansible_core}):" \
          "expected ${ansible_core%.*}-<n>" >&2; exit 1 ;;
esac
push_base
