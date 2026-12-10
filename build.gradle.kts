// Flyway 플러그인 전용 클래스패스. 버전은 Boot 관리 값과 맞춘다.
buildscript {
    dependencies {
        classpath("org.flywaydb:flyway-database-postgresql:12.11.0")
        classpath("org.postgresql:postgresql:42.7.14")
    }
}

plugins {
    java
    id("org.springframework.boot") version "4.2.0"
    id("io.spring.dependency-management") version "1.1.7"
    // Boot가 관리하는 jOOQ 버전과 같아야 한다.
    id("org.jooq.jooq-codegen-gradle") version "3.21.9"
    id("org.flywaydb.flyway") version "12.11.0"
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
    // 코드 생성은 앱 클래스패스를 쓰지 않는다.
    jooqCodegen("org.postgresql:postgresql")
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

val dbUrl = providers.environmentVariable("DB_URL").getOrElse("jdbc:postgresql://127.0.0.1:5433/omnia")
val dbUser = providers.environmentVariable("DB_USER").getOrElse("omnia")
val dbPassword = providers.environmentVariable("DB_PASSWORD").getOrElse("omnia")

flyway {
    url = dbUrl
    user = dbUser
    password = dbPassword
    defaultSchema = "public"
    locations = arrayOf("filesystem:$projectDir/src/main/resources/db/migration")
}

jooq {
    executions {
        create("ingestion") {
            configuration {
                jdbc {
                    driver = "org.postgresql.Driver"
                    url = dbUrl
                    user = dbUser
                    password = dbPassword
                }
                generator {
                    database {
                        name = "org.jooq.meta.postgres.PostgresDatabase"
                        inputSchema = "ingestion"
                    }
                    target {
                        packageName = "dev.junyoung.omnia.ingestion.internal.persistence.jooq"
                        directory = "src/main/generated"
                    }
                }
            }
        }
        create("agent") {
            configuration {
                jdbc {
                    driver = "org.postgresql.Driver"
                    url = dbUrl
                    user = dbUser
                    password = dbPassword
                }
                generator {
                    database {
                        name = "org.jooq.meta.postgres.PostgresDatabase"
                        inputSchema = "agent"
                    }
                    target {
                        packageName = "dev.junyoung.omnia.agent.internal.persistence.jooq"
                        directory = "src/main/generated"
                    }
                }
            }
        }
    }
}

// 생성 코드는 자동으로 소스 루트가 되지 않는다.
sourceSets {
    main {
        java.srcDir("src/main/generated")
    }
}

tasks.named("jooqCodegen") {
    dependsOn("flywayMigrate")
}

tasks.withType<Test> {
    useJUnitPlatform()
}
