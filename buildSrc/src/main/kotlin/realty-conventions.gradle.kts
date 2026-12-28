plugins {
    java
    checkstyle
}

group = "io.github.md5sha256"

// The release workflow passes -PreleaseVersion=<tag without its leading v>, so the
// git tag is the single source of truth for a published build and no bump commit is
// needed to cut one. The literal below is the default every local and CI build uses.
//
// Deliberately not named "version": Gradle already defines a project property by that
// name, so -Pversion behaves differently depending on whether a build script assigns
// it -- a trap that would surface as a wrongly-named release asset rather than an
// error. A distinct name has no such ambiguity.
version = (findProperty("releaseVersion") ?: "2.7.1-SNAPSHOT").toString()

val targetJavaVersion = 25

java.toolchain.languageVersion.set(JavaLanguageVersion.of(targetJavaVersion))

repositories {
    mavenLocal()
    mavenCentral()
    maven {
        name = "democracycraft-snapshots"
        url = uri("https://maven.democracycraft.net/snapshots")
    }
    maven {
        name = "democracycraft-releases"
        url = uri("https://maven.democracycraft.net/releases")
    }
    maven {
        name = "papermc-repo"
        url = uri("https://repo.papermc.io/repository/maven-public/")
    }
    maven {
        name = "mccities-releases"
        url = uri("https://maven.minecraftcitiesnetwork.com/releases")
    }
    maven {
        name = "mccities-snapshots"
        url = uri("https://maven.minecraftcitiesnetwork.com/snapshots")
    }
    maven {
        name = "jitpack"
        url = uri("https://jitpack.io")
    }
    maven {
        name = "enginehub"
        url = uri("https://maven.enginehub.org/repo/")
    }
    maven {
        name = "essentialsx"
        url = uri("https://repo.essentialsx.net/releases/")
    }
    maven {
        name = "paradaux-releases"
        url = uri("https://repo.paradaux.io/releases")
    }
    maven {
        name = "paradaux-snapshots"
        url = uri("https://repo.paradaux.io/snapshots")
    }
}

// Import hygiene: unused, redundant and star imports, and import order. The rules and the
// expected layout are in config/checkstyle/checkstyle.xml. `check`, and so `build`, runs
// checkstyleMain and checkstyleTest and fails on any violation.
checkstyle {
    toolVersion = "14.5.0"
    configFile = rootProject.file("config/checkstyle/checkstyle.xml")
    maxWarnings = 0
}

dependencies {
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks {
    test {
        useJUnitPlatform()
        // CI keeps no test report, so its log must say why a test failed.
        testLogging.exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }

    withType(JavaCompile::class) {
        options.release.set(targetJavaVersion)
        options.encoding = "UTF-8"
        options.isFork = true
        options.isDeprecation = true
    }
}
