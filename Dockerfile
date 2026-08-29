FROM gradle:7.6.4-jdk8 AS build
WORKDIR /app

# Optional: trust a corporate TLS-inspection root CA for this build only. Drop a
# real PEM cert into corporate-ca.pem before building if your network intercepts
# HTTPS (e.g. a Zscaler/Prisma proxy); the import is skipped when the file is empty.
COPY corporate-ca.pem /tmp/corporate-ca.pem
RUN if [ -s /tmp/corporate-ca.pem ]; then \
      keytool -importcert -noprompt -trustcacerts \
        -alias corporate-ca -file /tmp/corporate-ca.pem \
        -keystore "$JAVA_HOME/jre/lib/security/cacerts" -storepass changeit; \
    fi

COPY settings.gradle build.gradle ./
COPY src ./src
RUN gradle bootJar --no-daemon

FROM eclipse-temurin:8-jre
WORKDIR /app
COPY --from=build /app/build/libs/rate-limiter-*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
