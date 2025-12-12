FROM eclipse-temurin:17-jre

WORKDIR /app

RUN groupadd -r appgroup && useradd -r -g appgroup appuser
USER appuser

COPY cohort-event-simulator/target/cohort-event-simulator-1.0.0-SNAPSHOT.jar app.jar

EXPOSE 8090

ENTRYPOINT ["java", "-Xms128m", "-Xmx256m", "-jar", "app.jar"]
