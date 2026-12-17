# Base image of the SLM ansible_service Execution Environments: python, ansible-core, ansible-runner, ssh/git tooling and
# the runner user. No capability specific content: the capability and profiler images (execution-environment/ of their
# repositories) are built FROM this one.
# Build with ../build.sh (see ../README.md).
# PYTHON_IMAGE / REQUIREMENTS select the line (build.sh): default = Python 3.13 + ansible-core 2.22, 2.16 = Python 3.12
# (the control side of ansible-core 2.16 needs 3.10-3.12) + ansible-core 2.16 for targets with Python 2.7 / 3.6.
ARG PYTHON_IMAGE=python:3.13-slim
ARG REQUIREMENTS=requirements.txt
FROM ${PYTHON_IMAGE}
ARG REQUIREMENTS

# Fail fast on unreachable hosts: SSH connect timeout 10 s and one retry (Ansible defaults: 10 s and 3 retries with
# backoff, minutes in total). Both only affect connecting, not the duration of tasks.
# PYTHONWARNINGS: ansible-core 2.22 imports the DSA key type of cryptography on every start, which then prints a
# CryptographyDeprecationWarning into the output of every job; only that message is hidden.
ENV ANSIBLE_COLLECTIONS_PATH=/usr/share/ansible/collections \
    ANSIBLE_ROLES_PATH=/usr/share/ansible/roles \
    ANSIBLE_HOST_KEY_CHECKING=False \
    ANSIBLE_TIMEOUT=10 \
    ANSIBLE_SSH_RETRIES=1 \
    PIP_NO_CACHE_DIR=1 \
    PYTHONUNBUFFERED=1 \
    PYTHONWARNINGS="ignore:DSA is deprecated"

RUN apt-get update && apt-get install -y --no-install-recommends \
        openssh-client sshpass git ca-certificates rsync \
    && rm -rf /var/lib/apt/lists/*

COPY ${REQUIREMENTS} /tmp/requirements.txt
RUN pip install -r /tmp/requirements.txt \
    && mkdir -p "$ANSIBLE_COLLECTIONS_PATH" "$ANSIBLE_ROLES_PATH" \
    && chmod -R a+rX /usr/share/ansible \
    && rm -f /tmp/requirements.txt

# Same conventions as the launcher expects (and the test EE): uid 1000 / gid 0, /runner as private data dir and
# working directory; the service starts `ansible-runner run /runner ...` itself (no entrypoint) with HOME=/runner/home.
RUN useradd -u 1000 -g 0 -m runner \
    && mkdir -p /runner \
    && chown 1000:0 /runner \
    && chmod -R g=u /runner
USER 1000:0
WORKDIR /runner
