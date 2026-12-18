# Build from the extracted LASLOG release root with deploy/Dockerfile.dockerignore.
FROM eclipse-temurin:21-jre-noble@sha256:d8c4be3c3bfbb003cf84ce7ad32dd73533cee8f21bd8a0a1f9a38eaddcdfd443
RUN apt-get -o APT::Update::Error-Mode=any update \
    && DEBIAN_FRONTEND=noninteractive apt-get -y --no-install-recommends upgrade \
    && dpkg --compare-versions "$(dpkg-query -W -f='${Version}' libc6)" ge 2.39-0ubuntu8.13 \
    && rm -rf /var/lib/apt/lists/*
WORKDIR /opt/laslog
COPY backend/laslog-server-@LASLOG_VERSION@.jar application.jar
ARG JAR_SHA256
RUN test "${#JAR_SHA256}" = 64 && echo "$JAR_SHA256  application.jar" | sha256sum --strict --check -
LABEL org.opencontainers.image.title="LASLOG" org.opencontainers.image.version="@LASLOG_VERSION@" \
      org.laslog.jar.sha256="$JAR_SHA256"
USER 10001:10001
HEALTHCHECK --start-period=90s --interval=20s --timeout=6s --retries=3 CMD curl --fail --silent --max-time 5 http://127.0.0.1:8090/actuator/health/readiness || exit 1
ENTRYPOINT ["java", "-jar", "/opt/laslog/application.jar", "--spring.config.additional-location=file:/etc/laslog/application.yml"]
