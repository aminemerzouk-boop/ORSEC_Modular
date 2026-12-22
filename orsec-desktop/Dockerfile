# Build every module with the same Linux Maven script used by the native launchers.
FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY . .
RUN ./BUILD-MAVEN-LINUX.sh \
    && mkdir -p /workspace/lib/shared

# Common runtime payload. JDK (not a stripped JRE) is retained because the
# shared service creates its first TLS identity with keytool.
FROM eclipse-temurin:21-jdk-jammy AS runtime-base
ENV HOME=/var/lib/orsec
RUN apt-get update \
    && apt-get install -y --no-install-recommends ca-certificates curl tar \
    && groupadd --gid 10001 orsec \
    && useradd --uid 10001 --gid orsec --home-dir /var/lib/orsec \
       --create-home --shell /usr/sbin/nologin orsec \
    && chmod 0700 /var/lib/orsec \
    && rm -rf /var/lib/apt/lists/*
WORKDIR /opt/orsec
COPY --from=build --chown=root:root /workspace/build/classes/ ./build/classes/
COPY --from=build --chown=root:root /workspace/core/src/main/resources/ ./core/src/main/resources/
COPY --from=build --chown=root:root /workspace/lib/linux/ ./lib/linux/
COPY --from=build --chown=root:root /workspace/lib/shared/ ./lib/shared/
COPY --from=build --chown=root:root /workspace/scenario-examples/ ./scenario-examples/
COPY --from=build --chown=root:root /workspace/START-ORSEC-SERVICE-LINUX.sh /workspace/RUN-LINUX.sh ./
RUN chmod 0555 /opt/orsec/START-ORSEC-SERVICE-LINUX.sh /opt/orsec/RUN-LINUX.sh

# Headless shared service. Docker publishes only the port mapping declared by
# compose.yaml; the in-container server itself listens on TCP 4178.
FROM runtime-base AS service
USER 10001:10001
HEALTHCHECK --interval=30s --timeout=5s --start-period=30s --retries=3 \
    CMD curl --silent --show-error --fail --insecure --max-time 4 \
    https://127.0.0.1:4178/api/health >/dev/null || exit 1
ENTRYPOINT ["java", "-Duser.home=/var/lib/orsec", "-cp", "build/classes:core/src/main/resources:lib/linux/*:lib/shared/*", "dz.orsec.core.OrsecServerMain"]

# Optional JavaFX client image for Linux hosts using an authorised X11/XWayland
# display. Windows/macOS clients should continue to use their native launchers.
FROM runtime-base AS desktop
RUN apt-get update \
    && apt-get install -y --no-install-recommends \
       fontconfig libasound2 libfontconfig1 libfreetype6 libgl1 libgtk-3-0 \
       libx11-6 libxext6 libxi6 libxrender1 libxtst6 \
    && mkdir -p /run/orsec \
    && chmod 0755 /run/orsec \
    && rm -rf /var/lib/apt/lists/*
USER 10001:10001
ENTRYPOINT ["./RUN-LINUX.sh"]
