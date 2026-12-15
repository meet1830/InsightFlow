FROM eclipse-temurin:25-jdk AS build
WORKDIR /app
COPY .mvn .mvn
COPY mvnw pom.xml ./
COPY src/main src/main
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -ntp -Dmaven.test.skip=true package

FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
ENV LOGGING_STRUCTURED_FORMAT_CONSOLE=logstash
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java","-jar","app.jar"]
