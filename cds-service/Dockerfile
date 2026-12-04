# Build from the repository root: docker build -f cds-service/Dockerfile .
FROM eclipse-temurin:17-jdk-noble AS build
WORKDIR /src
COPY cds-service/ .
# the tests run in CI; they read ../shared, which is outside this image
RUN ./mvnw -B -q package -DskipTests

FROM eclipse-temurin:17-jre-noble
RUN useradd --system ckd
USER ckd
COPY --from=build /src/target/ckd-cds-service-0.1.0.jar /app/app.jar
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
