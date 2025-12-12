FROM eclipse-temurin:17-jdk-alpine AS builder

WORKDIR /app

# Copy Maven wrapper and pom files
COPY mvnw .
COPY .mvn .mvn
COPY pom.xml .
COPY cohort-common/pom.xml cohort-common/
COPY cohort-flink-job/pom.xml cohort-flink-job/

# Download dependencies
RUN ./mvnw dependency:go-offline -pl cohort-common,cohort-flink-job -am -B

# Copy source code
COPY cohort-common/src cohort-common/src
COPY cohort-flink-job/src cohort-flink-job/src

# Build shaded JAR
RUN ./mvnw package -pl cohort-common,cohort-flink-job -am -DskipTests -B

FROM flink:1.18-java17

# Copy the shaded JAR to Flink's usrlib directory
COPY --from=builder /app/cohort-flink-job/target/cohort-flink-job-*.jar /opt/flink/usrlib/cohort-flink-job.jar

# Default entrypoint runs as Flink job
ENTRYPOINT ["/docker-entrypoint.sh"]
CMD ["standalone-job", "--job-classname", "com.cred.cohort.flink.CohortFlinkJob"]

