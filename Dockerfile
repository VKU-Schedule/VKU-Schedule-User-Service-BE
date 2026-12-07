FROM eclipse-temurin:21-jdk-alpine AS builder

RUN apk add --no-cache maven

WORKDIR /build

COPY pom.xml .
COPY src/ src/
RUN mvn package -DskipTests -B

FROM eclipse-temurin:21-jre-alpine

WORKDIR /app

COPY --from=builder /build/target/user-service-*.jar app.jar

# Giới hạn heap (mặc định JVM lấy 25% RAM máy). 384m chừa chỗ cho import Excel (Apache POI).
# Ghi đè được qua biến JAVA_TOOL_OPTIONS trong compose.
ENV JAVA_TOOL_OPTIONS="-Xms32m -Xmx384m -Xss512k -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -XX:ReservedCodeCacheSize=48m"

EXPOSE 8081

ENTRYPOINT ["java", "-jar", "app.jar"]
