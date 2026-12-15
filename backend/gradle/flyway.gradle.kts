import org.flywaydb.gradle.FlywayExtension
import org.flywaydb.gradle.FlywayPlugin

// 플러그인 클래스패스. 버전은 Boot 관리 값과 맞춘다.
buildscript {
    repositories {
        mavenCentral()
    }
    dependencies {
        classpath("org.flywaydb:flyway-gradle-plugin:12.11.0")
        classpath("org.flywaydb:flyway-database-postgresql:12.11.0")
        classpath("org.postgresql:postgresql:42.7.14")
    }
}

apply<FlywayPlugin>()

val dbUrl: String by rootProject.extra
val dbUser: String by rootProject.extra
val dbPassword: String by rootProject.extra

configure<FlywayExtension> {
    url = dbUrl
    user = dbUser
    password = dbPassword
    defaultSchema = "public"
    locations = arrayOf("filesystem:$projectDir/src/main/resources/db/migration")
}
