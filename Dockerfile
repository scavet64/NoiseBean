FROM maven:3.9-eclipse-temurin-25 AS build

WORKDIR /usr/src/app

COPY pom.xml .
COPY ./src/ ./src/

# Cache the local maven repo across builds so only new/changed dependencies are downloaded
RUN --mount=type=cache,target=/root/.m2 mvn -B package -DskipTests

## Build the final image using artifacts from the build step
FROM eclipse-temurin:25-jre

WORKDIR /app

COPY --from=build /usr/src/app/target/NoiseBean*.jar /app/NoiseBean.jar

RUN mkdir data

CMD ["java", "--enable-native-access=ALL-UNNAMED", "-jar", "NoiseBean.jar"]
