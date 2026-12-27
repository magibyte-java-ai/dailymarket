# syntax=docker/dockerfile:1.7
# One image recipe for every service. Build context = repository root (the build copies database/ migrations).
#   docker build -f dm-app-services/Dockerfile --build-arg MODULE=services/dm-order-app-service -t dm/dm-order-app-service .
ARG MODULE=services/dm-order-app-service

# ---- build ----
FROM maven:3.9.16-eclipse-temurin-21 AS build
ARG MODULE
WORKDIR /src
COPY database ./database
COPY dm-app-services ./dm-app-services
WORKDIR /src/dm-app-services
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -q -DskipTests -pl ${MODULE} -am package \
 && cp ${MODULE}/target/*-SNAPSHOT.jar /app.jar \
 && mkdir /layers && cd /layers && java -Djarmode=tools -jar /app.jar extract --layers --launcher --destination /layers

# ---- run ----
FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S dm && adduser -S dm -G dm
WORKDIR /app
COPY --from=build /layers/dependencies/ ./
COPY --from=build /layers/spring-boot-loader/ ./
COPY --from=build /layers/snapshot-dependencies/ ./
COPY --from=build /layers/application/ ./
USER dm
# Container-aware heap; virtual threads are enabled in Spring config.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError -Djava.security.egd=file:/dev/./urandom"
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
