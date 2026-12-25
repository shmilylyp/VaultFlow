# VaultFlow Server（第 15 周）：多阶段构建，运行环境仅含 JRE 21
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build
COPY pom.xml ./
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B -DskipTests package

FROM eclipse-temurin:21-jre-jammy
WORKDIR /app
RUN useradd -m -u 10001 vaultflow && mkdir -p /data/vaultflow && chown -R vaultflow:vaultflow /data /app
COPY --from=build /build/target/vaultflow-server-1.0.0.jar /app/app.jar
USER vaultflow
EXPOSE 8090
VOLUME ["/data/vaultflow"]
ENV JAVA_OPTS=""
ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar /app/app.jar"]
