FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src src
RUN mvn -q -B package -DskipTests

FROM eclipse-temurin:17-jre
RUN useradd --system leavora && mkdir -p /data/uploads && chown leavora /data/uploads
ENV UPLOAD_DIR=/data/uploads
USER leavora
COPY --from=build /app/target/leavora-api-*.jar /app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app.jar"]
