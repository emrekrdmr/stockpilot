# Stage 1: Build with Maven & JDK 23
FROM maven:3.9.9-eclipse-temurin-23 AS builder

WORKDIR /app

COPY pom.xml .
COPY src ./src

RUN mvn -B -Dmaven.wagon.http.retryHandler.count=5 clean package -DskipTests

# Stage 2: Runtime with JRE 23
FROM eclipse-temurin:23-jre

ARG GIT_COMMIT_SHA=local-dev
ARG RENDER_GIT_COMMIT=local-dev
ENV GIT_COMMIT_SHA=${GIT_COMMIT_SHA}
ENV RENDER_GIT_COMMIT=${RENDER_GIT_COMMIT}

WORKDIR /app

COPY --from=builder /app/target/stockpilot-*.jar app.jar

EXPOSE 8080

ENTRYPOINT ["sh", "-c", "java -XX:+UseSerialGC -Xms128m -Xmx384m -Djava.security.egd=file:/dev/./urandom -Dserver.port=${PORT:-8080} -jar app.jar"]
