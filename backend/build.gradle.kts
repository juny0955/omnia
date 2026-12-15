plugins {
    java
    id("org.springframework.boot") version "4.2.0"
    id("io.spring.dependency-management") version "1.1.7"
}
val springModulithVersion by extra("2.2.0")
val springAiVersion by extra("2.1.0")

group = "dev.junyoung"
version = "0.0.1-SNAPSHOT"
description = "omnia"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(27)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    implementation("org.springframework.ai:spring-ai-starter-mcp-server-webmvc")
    implementation("org.springframework.ai:spring-ai-openai")
    implementation("org.springframework.ai:spring-ai-client-chat")
    implementation("org.springframework.boot:spring-boot-starter")
    implementation("org.springframework.modulith:spring-modulith-starter-core")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    implementation("org.springframework.boot:spring-boot-starter-jooq")
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-security")
    compileOnly("org.projectlombok:lombok")
    annotationProcessor("org.projectlombok:lombok")
    runtimeOnly("org.flywaydb:flyway-database-postgresql")
    runtimeOnly("org.postgresql:postgresql")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.modulith:spring-modulith-starter-test")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("org.springframework.boot:spring-boot-starter-security-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.testcontainers:testcontainers-junit-jupiter")
    testImplementation("org.testcontainers:testcontainers-postgresql")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
dependencyManagement {
    imports {
        mavenBom("org.springframework.modulith:spring-modulith-bom:$springModulithVersion")
        mavenBom("org.springframework.ai:spring-ai-bom:$springAiVersion")
    }
}

val dbUrl by extra(providers.environmentVariable("DB_URL").getOrElse("jdbc:postgresql://127.0.0.1:5433/omnia"))
val dbUser by extra(providers.environmentVariable("DB_USER").getOrElse("omnia"))
val dbPassword by extra(providers.environmentVariable("DB_PASSWORD").getOrElse("omnia"))

apply(from = "gradle/flyway.gradle.kts")
apply(from = "gradle/jooq.gradle.kts")

tasks.withType<Test> {
    useJUnitPlatform()
}

// 대시보드는 npm run build를 먼저 해야 jar에 담긴다.
tasks.processResources {
    from("../frontend/dist") {
        into("static")
    }
}
