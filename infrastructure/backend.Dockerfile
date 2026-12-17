# ⚠️ Non testé (Docker absent du poste). Build multi-étapes du backend.
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B -DskipTests package

FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 merchantpay
WORKDIR /app
COPY --from=build /src/target/merchantpay-backend-*.jar app.jar
USER merchantpay
EXPOSE 8080
# Le simulateur est monté en /merchantpay-simulator par docker-compose.
ENTRYPOINT ["java", "-jar", "app.jar", "--spring.web.resources.static-locations=file:/merchantpay-simulator/"]
