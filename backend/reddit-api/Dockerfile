FROM docker.io/library/eclipse-temurin:25-jdk AS build
WORKDIR /src

ARG BUILD_VERSION=1.0.0
ARG COMMIT_HASH=unknown

COPY . .

RUN mkdir -p build/resources/main && \
    echo "git.commit.id.abbrev=$COMMIT_HASH" > build/resources/main/git.properties && \
    echo "git.build.version=$BUILD_VERSION" >> build/resources/main/git.properties


RUN --mount=type=cache,target=/root/.gradle ./gradlew --no-daemon bootJar -x test

FROM docker.io/library/eclipse-temurin:25-jre
WORKDIR /app
RUN useradd --system --no-create-home app
COPY --from=build /src/build/libs/*-SNAPSHOT.jar app.jar
USER app
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "app.jar"]
