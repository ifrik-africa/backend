# syntax=docker/dockerfile:1
# Image de l'API IFRIK : construction Maven, puis image JRE légère lancée avec un utilisateur non root (ADR 0001).

FROM maven:3-eclipse-temurin-25-noble AS build
WORKDIR /src
COPY pom.xml .
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -B -q package -DskipTests \
    && cp target/ifrik-backend-*.jar /tmp/app.jar

FROM eclipse-temurin:25-jre-noble
RUN groupadd --system ifrik \
    && useradd --system --gid ifrik --home-dir /app --no-create-home ifrik \
    && mkdir -p /app /data/files \
    && chown -R ifrik:ifrik /app /data
WORKDIR /app
COPY --from=build /tmp/app.jar /app/app.jar
USER ifrik
ENV IFRIK_STORAGE_DIR=/data/files
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
