# Stage 1: Compile the shaded JAR with Maven + JDK 25
FROM maven:3.9-eclipse-temurin-25 AS build

WORKDIR /build
COPY . .

RUN --mount=type=cache,target=/root/.m2 \
    mvn -B package \
    -pl otp-shaded -am \
    -DskipTests \
    -Dplugin.spotless.skip=true \
    -Dplugin.checkstyle.skip=true \
    -Dplugin.frontend.skip=true \
    -Dmaven.gitcommitid.skip=true \
    -Dmaven.source.skip=true

RUN find otp-shaded/target -maxdepth 1 -type f \
    -name 'otp-shaded-*.jar' \
    ! -name '*-sources.jar' \
    ! -name '*-javadoc.jar' \
    -exec cp {} /build/otp.jar \; \
    && test -s /build/otp.jar

# Stage 2: Minimal Java 25 runtime image (matches container/pom.xml)
FROM eclipse-temurin:25-jre

WORKDIR /app
RUN mkdir -p /var/opentripplanner

COPY --from=build /build/otp.jar /app/otp.jar

EXPOSE 8080 8081

ENTRYPOINT ["java", "-jar", "/app/otp.jar", "/var/opentripplanner"]
CMD ["--load", "--serve"]