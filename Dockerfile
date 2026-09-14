# StudentFinanceTracker backend image.
#
# Build stage: the Maven dependencies are resolved in their own layer, which stays cached until
# pom.xml or the wrapper changes. The application is then packaged without compiling or running
# the tests (the full suite runs locally before every release), and Spring Boot's jarmode=tools
# splits the jar into layers.
#
# Run stage: a JRE only, with the layers copied from the most to the least stable, so a code change
# replaces only the small application layer. It runs as a non-root user, in UTC, with JVM memory
# settings sized for a 512 MB container. All configuration comes from environment variables at run
# time; the image holds none.

FROM eclipse-temurin:21-jdk-noble AS build
WORKDIR /build

COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN sh mvnw --batch-mode --no-transfer-progress dependency:go-offline

COPY src src
RUN sh mvnw --batch-mode --no-transfer-progress -Dmaven.test.skip=true package \
    && cp target/*.jar application.jar \
    && java -Djarmode=tools -jar application.jar extract --layers --destination extracted \
    && mkdir -p extracted/dependencies extracted/spring-boot-loader \
                extracted/snapshot-dependencies extracted/application

FROM eclipse-temurin:21-jre-noble

RUN groupadd --system app \
    && useradd --system --gid app --no-create-home --shell /usr/sbin/nologin app

WORKDIR /app
COPY --from=build /build/extracted/dependencies/ ./
COPY --from=build /build/extracted/spring-boot-loader/ ./
COPY --from=build /build/extracted/snapshot-dependencies/ ./
COPY --from=build /build/extracted/application/ ./

ENV TZ=UTC
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=50 -XX:+UseSerialGC -XX:+ExitOnOutOfMemoryError -Duser.timezone=UTC"

USER app
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "application.jar"]