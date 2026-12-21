# 构建上下文为项目根目录：
#   docker build -f shop-sync-consumer/Dockerfile -t shop-sync-consumer .
FROM maven:3.9-eclipse-temurin-8 AS build
WORKDIR /workspace
COPY . .
RUN mvn -q -pl shop-sync-consumer -am package -DskipTests

FROM eclipse-temurin:8-jre
WORKDIR /app
COPY --from=build /workspace/shop-sync-consumer/target/*.jar app.jar
EXPOSE 8084
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar /app.jar"]
