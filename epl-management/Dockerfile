# =====================================================================
#  EPL Management - container image (multi-stage)
#    docker build -t epl-management .
#  Stage 1 builds the jar with Maven (tests are run before, with "./mvnw clean verify": they need Docker themselves).
#  Stage 2 is a small Java 17 JRE image that runs the jar as a NON-ROOT user.
# =====================================================================

# ---------- 1. build
FROM eclipse-temurin:17-jdk-jammy AS build
WORKDIR /src
# dependencies first: this layer is cached as long as pom.xml does not change
COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN chmod +x mvnw && ./mvnw -B -q dependency:go-offline
COPY src src
RUN ./mvnw -B -q -DskipTests package && cp target/epl-management.jar /app.jar

# ---------- 2. run
FROM eclipse-temurin:17-jre-jammy
ENV TZ=Africa/Addis_Ababa \
    SPRING_PROFILES_ACTIVE=prod \
    EPL_UPLOAD_DIR=/var/lib/epl/uploads \
    LOG_DIR=/var/log/epl \
    JAVA_OPTS="-XX:MaxRAMPercentage=75 -Duser.timezone=Africa/Addis_Ababa -Djava.security.egd=file:/dev/urandom"
RUN apt-get update \
 && apt-get install -y --no-install-recommends curl tzdata \
 && ln -snf /usr/share/zoneinfo/$TZ /etc/localtime && echo $TZ > /etc/timezone \
 && rm -rf /var/lib/apt/lists/* \
 && groupadd --system --gid 10001 epl \
 && useradd --system --uid 10001 --gid epl --home-dir /opt/epl --shell /usr/sbin/nologin epl \
 && mkdir -p /opt/epl /var/lib/epl/uploads /var/log/epl \
 && chown -R epl:epl /opt/epl /var/lib/epl /var/log/epl
WORKDIR /opt/epl
COPY --from=build --chown=epl:epl /app.jar /opt/epl/epl-management.jar
USER epl
EXPOSE 8080
VOLUME ["/var/lib/epl/uploads", "/var/log/epl"]
HEALTHCHECK --interval=30s --timeout=5s --start-period=90s --retries=3 \
  CMD curl -fsS http://localhost:8080/actuator/health || exit 1
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /opt/epl/epl-management.jar"]
