FROM eclipse-temurin:17-jre

WORKDIR /app

RUN groupadd -r appgroup && useradd -r -g appgroup appuser
USER appuser

COPY cohort-job-orchestrator/target/cohort-job-orchestrator-1.0.0-SNAPSHOT.jar app.jar

EXPOSE 8084

ENTRYPOINT ["java", "-Xms256m", "-Xmx512m", "-jar", "app.jar"]
