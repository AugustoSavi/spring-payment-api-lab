# syntax=docker/dockerfile:1.7

# The build stage runs on the host platform ($BUILDPLATFORM) and produces a
# platform-independent JAR. The runtime stage runs on the target platform.
FROM --platform=$BUILDPLATFORM maven:3.10.0-eclipse-temurin-27 AS builder
WORKDIR /src
COPY pom.xml maven-settings.xml ./
COPY src ./src
# Cache mount do repositório Maven local (mais rápido em rebuilds locais) e
# settings com o mirror do Maven Central (AGENTS.md §7.6: HTTP 429 em CI).
# The second command fetches the OpenTelemetry javaagent from the same
# mirror (avoids a direct github.com download at image build time).
RUN --mount=type=cache,id=maven-repository,target=/root/.m2/repository,sharing=locked \
  mvn -B -ntp -q -s ./maven-settings.xml package -DskipTests \
  && mvn -B -ntp -q -s ./maven-settings.xml dependency:copy \
       -Dartifact=io.opentelemetry.javaagent:opentelemetry-javaagent:2.26.1 \
       -DoutputDirectory=/otel

FROM eclipse-temurin:21-jre-alpine
# Pick up patched Alpine packages (busybox/openssl/sqlite) available in the
# repositories. Without this, the base tag may ship HIGH CVEs.
#
# UID 65532 (the distroless "nonroot" UID) is intentional: k3s on Android
# denies socket() to UIDs in the 10000-19999 app range, which makes Tomcat
# fail with "SocketException: Operation not permitted". Keep the runtime user
# outside that range.
RUN apk upgrade --no-cache \
  && addgroup -S -g 65532 spring \
  && adduser -S -D -H -u 65532 -G spring spring
WORKDIR /app
COPY --from=builder --chown=65532:65532 /src/target/*.jar /app/app.jar
# OpenTelemetry javaagent (item 4 — tracing): auto-instruments Tomcat,
# JDBC (MariaDB) and Lettuce (Redis) with zero app-code changes. Fetched
# from Maven Central in the builder stage. It is only attached when
# OTEL_ENABLED=true (see ENTRYPOINT), so on the memory-tight A50 the
# instrumentation costs nothing at rest; enable it together with the
# Tempo backend and a raised memory limit (values).
COPY --from=builder --chown=65532:65532 /otel/opentelemetry-javaagent-2.26.1.jar /app/opentelemetry-javaagent.jar
USER 65532:65532
ENV JAVA_OPTS="-XX:MaxRAMPercentage=45 -XX:MaxMetaspaceSize=96m -XX:+UseSerialGC -Xss512k -XX:+ExitOnOutOfMemoryError" \
    OTEL_ENABLED="false" \
    OTEL_TRACES_EXPORTER="otlp" \
    OTEL_LOGS_EXPORTER="none" \
    OTEL_EXPORTER_OTLP_ENDPOINT="http://tempo:4318" \
    OTEL_SERVICE_NAME="spring-payment-api"
EXPOSE 8080
ENTRYPOINT ["sh", "-c", "AGENT=\"\"; [ \"${OTEL_ENABLED:-false}\" = \"true\" ] && AGENT=\"-javaagent:/app/opentelemetry-javaagent.jar\"; exec java $JAVA_OPTS $AGENT -jar /app/app.jar"]
