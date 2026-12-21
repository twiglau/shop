# 构建上下文为项目根目录：
#   docker build -f eureka-server/Dockerfile -t eureka-server .
FROM maven:3.9-eclipse-temurin-8 AS build
WORKDIR /workspace
COPY . .
RUN mvn -q -pl eureka-server -am package -DskipTests

FROM eclipse-temurin:8-jre
WORKDIR /app
COPY --from=build /workspace/eureka-server/target/*.jar app.jar
EXPOSE 8000
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar /app.jar"]
