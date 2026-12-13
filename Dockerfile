FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /build
COPY . .
RUN mvn -B -ntp -pl syncmusic-server -am -DskipTests package

FROM eclipse-temurin:17-jre-jammy
RUN groupadd --system syncmusic && useradd --system --gid syncmusic --home-dir /app syncmusic
WORKDIR /app
COPY --from=build /build/syncmusic-server/target/syncmusic-server-2.0.0.jar server.jar
COPY --from=build /build/syncmusic-server/target/lib ./lib
RUN mkdir /app/logs && chown -R syncmusic:syncmusic /app
USER syncmusic
EXPOSE 5555 5556
HEALTHCHECK --interval=20s --timeout=5s --start-period=30s CMD ["java","-cp","server.jar:lib/*","syncmusic.bootstrap.HealthProbe"]
ENTRYPOINT ["java","-cp","server.jar:lib/*"]
CMD ["syncmusic.ServerMain","5555","0.0.0.0"]
