FROM eclipse-temurin:24.0.2_12-jdk@sha256:7493205ffe6caa8074fa8a06a276bb1c5ac41d3dd0fd43a0db66d7f776e80b3e AS build
WORKDIR /app
# Keep the wrapper on its checksum-pinned ZIP distribution on Linux as well.
RUN apt-get update && apt-get install -y --no-install-recommends unzip && rm -rf /var/lib/apt/lists/*
COPY .mvn .mvn
COPY mvnw pom.xml ./
COPY src ./src
# Unit and architecture tests run here. CI runs verify, including PostgreSQL ITs,
# before any release; a Docker build alone is not release qualification.
RUN sh ./mvnw -B -ntp package

FROM eclipse-temurin:24.0.2_12-jre@sha256:8cb2387a28af84cf0db0948d9c67d4480192f4e567027a3963f145d218e8b4f2
RUN apt-get update && DEBIAN_FRONTEND=noninteractive apt-get install -y --no-install-recommends --only-upgrade apt=3.2.1ubuntu0.1 libapt-pkg7.0=3.2.1ubuntu0.1 libc-bin=2.43-2ubuntu2.8 libc-gconv-modules-extra=2.43-2ubuntu2.8 libc6=2.43-2ubuntu2.8 locales=2.43-2ubuntu2.8 && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY --from=build /app/target/finance-tracker-springboot-0.0.1-SNAPSHOT.jar app.jar
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
