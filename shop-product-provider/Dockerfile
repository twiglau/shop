# 构建上下文为项目根目录：
#   docker build -f shop-product-provider/Dockerfile -t shop-product-provider .
FROM maven:3.9-eclipse-temurin-8 AS build
WORKDIR /workspace
COPY . .
RUN mvn -q -pl shop-product-provider -am package -DskipTests

FROM eclipse-temurin:8-jre
WORKDIR /app
COPY --from=build /workspace/shop-product-provider/target/*.jar app.jar
EXPOSE 8082
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar /app.jar"]
