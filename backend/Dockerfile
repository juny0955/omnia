FROM eclipse-temurin:27-jre
ARG OMNIA_VERSION=dev
ENV OMNIA_VERSION=$OMNIA_VERSION TZ=UTC
WORKDIR /app
# -plain.jar는 빼고 실행 jar만 담는다.
COPY build/libs/*-SNAPSHOT.jar app.jar
USER 10001
ENTRYPOINT ["java", "-jar", "app.jar"]
