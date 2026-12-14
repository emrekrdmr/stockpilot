FROM eclipse-temurin:23-jre

WORKDIR /app

COPY target/stockpilot-*.jar app.jar

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "app.jar"]
