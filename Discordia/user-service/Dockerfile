FROM eclipse-temurin:21-jdk-alpine AS builder
WORKDIR /app

COPY .mvn/ .mvn/
COPY mvnw mvnw
COPY pom.xml pom.xml
RUN chmod +x ./mvnw

RUN ./mvnw dependency:go-offline -B
COPY src/ src/
RUN ./mvnw package -DskipTests -Djacoco.skip=true -B

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
RUN addgroup -S discordia && adduser -S discordia -G discordia
RUN mkdir -p /app/avatar-data && chown -R discordia:discordia /app/avatar-data
COPY --from=builder /app/target/*.jar app.jar
USER discordia

EXPOSE 80
ENTRYPOINT ["java", "-jar", "app.jar"]
