FROM eclipse-temurin:21.0.13.1_2-jdk-alpine-3.24@sha256:c07bb82e004a166b5d3d63b84ad70e2e822f228505e2e0c0b8dfdc2890d22f13 AS build
WORKDIR /build
COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN sh mvnw -q -B dependency:resolve dependency:resolve-plugins
COPY src src
RUN sh mvnw -q -B -DskipTests package \
 && java -Djarmode=tools -jar target/ledger-service.jar extract --destination /app

FROM eclipse-temurin:21.0.13.1_2-jre-alpine-3.24@sha256:5d7689f47d670aca766b9503a70bccc2d73b4eb9221ae8f714ae958313c4ce70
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
