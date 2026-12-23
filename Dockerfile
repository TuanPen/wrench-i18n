# 用法：
#   docker build --build-arg APP_MODULE=wrench-i18n-control-app -t wrench-i18n-control:1.0.0 .
#   docker build --build-arg APP_MODULE=wrench-i18n-sidecar-app -t wrench-i18n-sidecar:1.0.0 .
# 说明：单 Dockerfile 通过 APP_MODULE 复用；构建阶段全量编译，运行阶段只带 JRE 与对应可执行 jar。
FROM maven:3.9-eclipse-temurin-17 AS builder
WORKDIR /build
COPY . .
ARG APP_MODULE=wrench-i18n-sidecar-app
RUN mvn -B -ntp -DskipTests -pl ${APP_MODULE} -am package

FROM eclipse-temurin:17-jre
WORKDIR /app
ARG APP_MODULE=wrench-i18n-sidecar-app
ENV TZ=Asia/Shanghai
ENV JAVA_OPTS="-Xms256m -Xmx512m"
COPY --from=builder /build/${APP_MODULE}/target/${APP_MODULE}-1.0.0-SNAPSHOT.jar /app/app.jar
# 控制面 18081；数据面 18080
EXPOSE 18080 18081
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
