FROM python:3.13-slim
RUN apt-get update && apt-get install -y --no-install-recommends openssh-client sshpass git \
    && rm -rf /var/lib/apt/lists/* \
    && pip install --no-cache-dir "ansible-core==2.22.*" "ansible-runner==2.4.*" \
    && useradd -u 1000 -g 0 -m runner \
    && mkdir -p /runner && chown 1000:0 /runner
# like ee-base: hide the DSA deprecation warning ansible-core 2.22 triggers on every start
ENV PYTHONWARNINGS="ignore:DSA is deprecated"
USER 1000
WORKDIR /runner
