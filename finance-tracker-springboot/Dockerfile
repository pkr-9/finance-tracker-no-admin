FROM eclipse-temurin:21.0.13_9-jdk@sha256:ebfbb18d11ff163ee83b21258acf12248af48d22a0fdfdc68fa1a1516c05976a AS build
WORKDIR /app
# Keep the wrapper on its checksum-pinned ZIP distribution on Linux as well.
RUN apt-get update && apt-get install -y --no-install-recommends unzip && rm -rf /var/lib/apt/lists/*
COPY .mvn .mvn
COPY mvnw pom.xml ./
COPY src ./src
# Unit and architecture tests run here. CI runs verify, including PostgreSQL ITs,
# before any release; a Docker build alone is not release qualification.
RUN sh ./mvnw -B -ntp package

FROM eclipse-temurin:21.0.13_9-jre@sha256:0b99b3376fbb50dbf9c0af8535fdd5b8eb0d3fdfc8b1e4967f383b6919f6901a
RUN apt-get update && DEBIAN_FRONTEND=noninteractive apt-get install -y --no-install-recommends --only-upgrade apt=3.2.1ubuntu0.1 libapt-pkg7.0=3.2.1ubuntu0.1 libc-bin=2.43-2ubuntu2.8 libc-gconv-modules-extra=2.43-2ubuntu2.8 libc6=2.43-2ubuntu2.8 locales=2.43-2ubuntu2.8 && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY --from=build /app/target/finance-tracker-springboot-0.0.1-SNAPSHOT.jar app.jar
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
