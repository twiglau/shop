# 构建上下文为项目根目录：
#   docker build -f shop-user-provider/Dockerfile -t shop-user-provider .
FROM maven:3.9-eclipse-temurin-8 AS build
WORKDIR /workspace
COPY . .
RUN mvn -q -pl shop-user-provider -am package -DskipTests

FROM eclipse-temurin:8-jre
WORKDIR /app
COPY --from=build /workspace/shop-user-provider/target/*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar /app.jar"]
