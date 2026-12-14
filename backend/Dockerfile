FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build

# 使用镜像自带 Maven，避免容器内再下载 Maven Wrapper
COPY pom.xml .
COPY src src
RUN mvn -q -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app

# 使用非 root 用户运行应用
RUN useradd --system --create-home --uid 1001 appuser \
    && mkdir -p /app/uploads \
    && chown -R appuser:appuser /app

COPY --from=build /build/target/*.jar app.jar

USER appuser
EXPOSE 8080

ENTRYPOINT ["java", "-Xms256m", "-Xmx512m", "-XX:MaxMetaspaceSize=192m", "-jar", "/app/app.jar"]
