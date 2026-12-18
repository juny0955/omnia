import org.jooq.codegen.gradle.CodegenPlugin
import org.jooq.codegen.gradle.CodegenPluginExtension

// Boot가 관리하는 jOOQ 버전과 같아야 한다.
buildscript {
    repositories {
        mavenCentral()
    }
    dependencies {
        classpath("org.jooq:jooq-codegen-gradle:3.21.9")
    }
}

apply<CodegenPlugin>()

// 코드 생성은 앱 클래스패스를 쓰지 않는다.
dependencies.add("jooqCodegen", "org.postgresql:postgresql")

val dbUrl: String by rootProject.extra
val dbUser: String by rootProject.extra
val dbPassword: String by rootProject.extra

// 스키마 이름이 곧 모듈 이름이다.
val jooqSchemas = listOf("ingestion", "agent", "knowledge", "registry", "llm", "runtime", "decision", "project", "curation", "telemetry")

configure<CodegenPluginExtension> {
    executions {
        jooqSchemas.forEach { schema ->
            create(schema) {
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
                            inputSchema = schema
                        }
                        target {
                            packageName = "dev.junyoung.omnia.$schema.internal.persistence.jooq"
                            directory = "src/main/generated"
                        }
                    }
                }
            }
        }
    }
}

// 생성 코드는 자동으로 소스 루트가 되지 않는다.
the<SourceSetContainer>().named("main") {
    java.srcDir("src/main/generated")
}

tasks.named("jooqCodegen") {
    dependsOn("flywayMigrate")
}
