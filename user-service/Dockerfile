FROM maven:3.9.13-eclipse-temurin-21 AS build

WORKDIR /app

COPY pom.xml .
COPY src ./src

RUN for delay in 0 60 120; do \
      sleep "$delay"; \
      if mvn -B -U clean package -DskipTests; then \
        exit 0; \
      fi; \
    done; \
    exit 1

FROM eclipse-temurin:21-jre
RUN apt-get update && apt-get upgrade -y && rm -rf /var/lib/apt/lists/*

WORKDIR /app

COPY --from=build /app/target/*.jar app.jar

USER 10001:10001

EXPOSE 8084

ENTRYPOINT ["java", "-jar", "app.jar"]

