# 阶段 1：Maven 构建可运行 Jar
FROM maven:3.9.9-eclipse-temurin-17 AS builder
WORKDIR /build

# 使用阿里云 Maven 镜像加速依赖下载；pom.xml 未变化时依赖层会被 Docker 缓存复用
COPY settings.xml /root/.m2/settings.xml
COPY pom.xml .
RUN mvn dependency:go-offline -B

COPY src ./src
RUN mvn clean package -DskipTests -B

# 阶段 2：轻量 JRE 运行镜像（针对 2C4G 云主机限制堆内存上限）
FROM eclipse-temurin:17-jre-alpine
WORKDIR /app

ENV TZ=Asia/Shanghai
ENV JAVA_OPTS="-Xms256m -Xmx768m -XX:+UseG1GC -XX:MaxGCPauseMillis=200 -Djava.security.egd=file:/dev/./urandom"

COPY --from=builder /build/target/deepsight-backend-0.1.0-SNAPSHOT.jar /app/app.jar

EXPOSE 8080

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar /app/app.jar"]
