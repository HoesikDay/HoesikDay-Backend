# 1단계: 빌드. jar는 CPU 종류와 상관없으므로 빌드하는 PC의 CPU로 실행 (ARM 흉내로 느려지는 것 방지)
FROM --platform=$BUILDPLATFORM eclipse-temurin:25-jdk AS build
WORKDIR /workspace

# 소스만 바뀌면 라이브러리를 다시 받지 않도록 먼저 복사
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
RUN ./gradlew dependencies --configuration runtimeClasspath --no-daemon

COPY src/main src/main
RUN ./gradlew bootJar --no-daemon
# 라이브러리와 우리 코드를 다른 레이어로 나눠, 다시 배포할 때 바뀐 부분만 전송
RUN java -Djarmode=tools -jar build/libs/backend-*.jar extract --layers --application-filename app.jar --destination extracted

# 2단계: 실행. 소스와 빌드 도구 없이 JRE와 앱만 포함
FROM eclipse-temurin:25-jre
WORKDIR /app
ENV TZ=Asia/Seoul

# 자주 바뀌는 것일수록 아래에 배치
COPY --from=build /workspace/extracted/dependencies/ ./
COPY --from=build /workspace/extracted/spring-boot-loader/ ./
COPY --from=build /workspace/extracted/snapshot-dependencies/ ./
COPY --from=build /workspace/extracted/application/ ./

# 앱이 공격당해도 컨테이너의 관리자 권한은 얻지 못하도록 일반 사용자로 실행
USER 10001:10001

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
