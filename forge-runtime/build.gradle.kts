import org.gradle.api.publish.maven.MavenPublication


plugins {
    `java-library`
    id("org.springframework.boot") version "4.0.5"
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(21))
    withSourcesJar()
    withJavadocJar()
}

// A library: the plain jar is the artifact, without the classifier the Spring Boot plugin gives it
tasks.bootJar {
    enabled = false
}

tasks.jar {
    archiveClassifier.set("")
}

tasks.withType<Javadoc>().configureEach {
    (options as StandardJavadocDocletOptions).addStringOption("Xdoclint:none", "-quiet")
}


publishing {
    repositories {
        val ossrhUser = providers.gradleProperty("ossrhUsername").orNull
        val ossrhPass = providers.gradleProperty("ossrhPassword").orNull

        if (!ossrhUser.isNullOrBlank() && !ossrhPass.isNullOrBlank()) {
            maven {
                name = "ossrh-staging-api"
                url = uri("https://ossrh-staging-api.central.sonatype.com/service/local/staging/deploy/maven2/")
                credentials {
                    username = ossrhUser
                    password = ossrhPass
                }
            }
        }
    }
    publications {
        register<MavenPublication>("mavenJava") {
            from(components["java"])

            pom {
                name.set("forge-runtime")
                description.set("Spring Forge base classes for generated code")
                url.set("https://github.com/kivojenko/spring-forge")

                licenses {
                    license {
                        name.set("Apache License 2.0")
                        url.set("https://www.apache.org/licenses/LICENSE-2.0")
                    }
                }

                developers {
                    developer {
                        id.set("kivojenko")
                        name.set("Ksenija Kivojenko")
                        url.set("https://github.com/kivojenko")
                        email.set("kivojenko@gmail.com")
                    }
                }

                scm {
                    connection.set("scm:git:git://github.com/kivojenko/spring-forge.git")
                    developerConnection.set("scm:git:ssh://github.com:kivojenko/spring-forge.git")
                    url.set("https://github.com/kivojenko/spring-forge")
                }
            }
        }
    }
}

// Its only dependency gets its version from the Spring Boot of the application
tasks.withType<GenerateModuleMetadata>().configureEach {
    suppressedValidationErrors.add("dependencies-without-versions")
}

signing {
    useGpgCmd()
    sign(publishing.publications["mavenJava"])
}


// Only what generated code extends and calls: anything the code generator needs belongs to forge-processor
dependencies {
    implementation("org.springframework.boot:spring-boot-starter-aspectj")

    compileOnly("org.springframework:spring-web")
    compileOnly("org.springframework:spring-webmvc")
    compileOnly("com.fasterxml.jackson.core:jackson-databind")
    compileOnly("tools.jackson.core:jackson-databind")
    compileOnly("org.springframework.data:spring-data-jpa")
    compileOnly("org.hibernate.orm:hibernate-core")

    compileOnly("jakarta.validation:jakarta.validation-api")
    compileOnly("jakarta.persistence:jakarta.persistence-api")

    // For HasToPredicate, used only by applications with filters: they bring the QueryDSL they generate with
    compileOnly("io.github.openfeign.querydsl:querydsl-core:7.1")

    // Only for applications that use ShedLock themselves: they bring its lock provider
    compileOnly("net.javacrumbs.shedlock:shedlock-core")

    // For Javadoc links
    compileOnly(project(":forge-annotations"))
}
