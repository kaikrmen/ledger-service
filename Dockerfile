FROM eclipse-temurin:24-jdk-alpine-3.22@sha256:8fdbcb6bc6b846640cea7058e6eeb56c311fae4efaa506a213789134065c6b90 AS build
WORKDIR /build
COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN sh mvnw -q -B dependency:resolve dependency:resolve-plugins
COPY src src
RUN sh mvnw -q -B -DskipTests package \
 && java -Djarmode=tools -jar target/ledger-service.jar extract --destination /app

FROM eclipse-temurin:24-jre-alpine-3.22@sha256:4044b6c87cb088885bcd0220f7dc7a8a4aab76577605fa471945d2e98270741f
# The archive below builds on the one for the JDK classes, which some images leave out.
RUN test -f "$JAVA_HOME/lib/server/classes.jsa" || java -Xshare:dump
RUN adduser -D -H -u 10001 ledger && install -d -o ledger /app
USER ledger
WORKDIR /app
COPY --from=build --chown=ledger /app ./

# Starts once without serving, to record the loaded classes. Later starts map that file
# instead of parsing the jars again. The garbage collector has to match the one below.
RUN SPRING_PROFILES_ACTIVE=demo java -XX:+UseSerialGC -XX:ArchiveClassesAtExit=app.jsa \
      -Dspring.context.exit=onRefresh -jar ledger-service.jar > /dev/null

ENV SPRING_PROFILES_ACTIVE=postgres PORT=8080
EXPOSE 8080
# Sized for a container with 512 MB: at most half for the heap, and limits on the rest.
ENTRYPOINT ["java", "-XX:+UseSerialGC", "-XX:MaxRAMPercentage=50", "-XX:MaxMetaspaceSize=160m", \
  "-XX:ReservedCodeCacheSize=48m", "-Xss512k", "-XX:TieredStopAtLevel=1", "-XX:+ExitOnOutOfMemoryError", \
  "-XX:SharedArchiveFile=app.jsa", "-jar", "ledger-service.jar"]
