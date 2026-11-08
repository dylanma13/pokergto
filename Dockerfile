FROM maven:3.9-eclipse-temurin-21 AS builder
WORKDIR /project
COPY pom.xml .
COPY src ./src
RUN --mount=type=cache,target=/root/.m2/repository,id=nolimit-maven mvn -B -ntp package
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --chown=10001:10001 --from=builder /project/target/nolimit-7.0.0.jar /app/server.jar
RUN mkdir /app/data && chown 10001:10001 /app/data
USER 10001
ENV BIND_ADDRESS=0.0.0.0
EXPOSE 8090
ENTRYPOINT ["java","-jar","/app/server.jar"]
