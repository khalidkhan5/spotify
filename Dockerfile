# ---------- Stage 1: BUILD ----------
# A throwaway image that has Maven + JDK 21. It compiles our code into a jar.
# The server running `docker build` needs nothing except Docker itself.
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app

# Copy pom.xml alone first and download dependencies. Docker caches this LAYER,
# so later builds skip the download unless pom.xml changed.
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
RUN mvn -B -q package -DskipTests

# ---------- Stage 2: RUN ----------
# A small image with only the Java RUNTIME (JRE): no Maven, no source code, no JDK.
FROM eclipse-temurin:21-jre
WORKDIR /app

# Run as a normal user, not root (if the app is ever hacked, the attacker isn't root inside the container).
RUN groupadd --system app && useradd --system --gid app app

COPY --from=build /app/target/spotify-clone.jar app.jar
USER app

EXPOSE 8080
# MaxRAMPercentage: let Java use up to 75% of the memory the container is allowed.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
