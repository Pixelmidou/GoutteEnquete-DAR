# syntax=docker/dockerfile:1
FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /workspace
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
# Les tests s'exécutent hors build Docker pour ne pas doubler les brokers pendant la construction.
RUN mvn -B -q -DskipTests package

FROM eclipse-temurin:17-jre-jammy
RUN groupadd --system goutte && useradd --system --gid goutte --create-home goutte \
    && mkdir -p /app/data && chown -R goutte:goutte /app
WORKDIR /app
COPY --from=build --chown=goutte:goutte /workspace/target/goutte-enquete-1.0.0.jar /app/app.jar
USER goutte
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=65.0 -Dfile.encoding=UTF-8"
EXPOSE 8080
ENTRYPOINT ["java","-jar","/app/app.jar"]
