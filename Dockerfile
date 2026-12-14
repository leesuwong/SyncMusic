FROM node:24-bookworm-slim AS ui
WORKDIR /build/web
COPY web/package*.json ./
RUN npm ci --no-audit --no-fund
COPY web/ ./
RUN npm run build

FROM maven:3.9-eclipse-temurin-17 AS api
WORKDIR /build/server
COPY server/ ./
COPY --from=ui /build/web/dist /build/web/dist
RUN mvn -B -ntp package

FROM eclipse-temurin:17-jre-jammy
WORKDIR /app
COPY --from=api /build/server/target/syncmusic-web-2.0.0.jar /app/app.jar
USER 10001:10001
ENV SPRING_PROFILES_ACTIVE=render
EXPOSE 10000
ENTRYPOINT ["java","-Xms48m","-Xmx240m","-XX:ActiveProcessorCount=2","-jar","/app/app.jar"]
