import groovy.json.JsonSlurper
import java.net.URI
import java.security.MessageDigest
import me.drownek.plugwright.local.LocalMode

plugins {
    `java-library`
    `realty-conventions`
    id("io.github.drownek.plugwright") version "3.0.0"
}

/*
 * Live-server tests: a real Paper 26.3 server with Realty installed, driven by bots and RCON.
 * The layout follows pocketshulker's: this project's own jar is a test-only companion plugin
 * (the `rte` command, which sets regions and signs up and reports what the server sees), and
 * src/test/e2e holds the plugwright specs.
 *
 *     ./gradlew :realty-paper-e2e:plugwrightTestLocal                         every spec
 *     ./gradlew :realty-paper-e2e:plugwrightTestLocal -PtestFiles=signs       one file
 *     ./gradlew :realty-paper-e2e:plugwrightRunServerLocal                    the server alone
 *     ./gradlew :realty-paper-e2e:plugwrightCleanLocal                        wipe its data
 *
 * Needs Docker (a throwaway MariaDB, see compose.e2e.yml) and Node.js. Never wired into test,
 * check or build: it downloads a server and its plugins and takes minutes.
 *
 * The bots speak 26.1, the newest protocol the bot library knows; ViaVersion and ViaBackwards on
 * the server translate. That arrangement, and the two fixes at the bottom, come from pocketshulker.
 */

val minecraft = "26.3"
// The test server runs this Paper build, whose jar must have this sha256. Plugwright on its own
// downloads the oldest build of a version, which for 26.3 is an alpha. To move to a newer build,
// change both: https://fill.papermc.io/v3/projects/paper/versions/26.3/builds lists them.
val paperBuild = "273"
val paperSha256 = "2279e4e07120679c8847eee24565b37494b8189b7fd9f33767a3757f2f041364"
val viaVersion = "5.12.3"
val viaBackwards = "5.12.3"

dependencies {
    compileOnly("io.papermc.paper:paper-api:26.3.build.222-stable")
    // Provided at runtime by the Realty jar, which the companion joins the classpath of.
    compileOnly(project(":realty-paper-api"))
    // BusinessFirmStaff is in the plugin, not its API; the spec checks it as Realty's loader sees it.
    compileOnly(project(":realty-paper"))
    // For the specs that need a firm. Present only on a server started with -PeconomyDir.
    compileOnly("io.paradaux:business-api:4.0.0-2026.12.129.1-g3a27728cd6a9")
    compileOnly("com.sk89q.worldguard:worldguard-bukkit:7.0.20") {
        exclude(group = "org.bukkit", module = "bukkit")
    }
    compileOnly("org.jetbrains:annotations:26.0.2-1")
}

// realty-paper is configured after this project, alphabetically; its shadowJar must exist first.
evaluationDependsOn(":realty-paper")
val builtRealtyJar = project(":realty-paper").tasks.named("shadowJar", AbstractArchiveTask::class).flatMap { it.archiveFile }
// -PrealtyJar=<path> runs the specs against another Realty build, such as one from main, to see
// which of them fail on it.
val realtyJarOverride = providers.gradleProperty("realtyJar").map { file(it) }
// -PeconomyDir=<dir> also installs Treasury, Business, ChestShop and TreasuryAPI from <dir> (such
// as hibernia-economy's release folder), with configs for the e2e database,
// for the specs that need a Treasury economy. Without it the server runs on Vault, as before.
val economyDir = providers.gradleProperty("economyDir").map { file(it) }

tasks.jar {
    archiveFileName.set("RealtyE2E.jar")
}

// --- The test database (see compose.e2e.yml) ---------------------------------------------------

val e2eComposeFile = layout.projectDirectory.file("compose.e2e.yml").asFile

val startE2eDb = tasks.register<Exec>("startE2eDb") {
    group = "verification"
    description = "Starts the throwaway MariaDB the live-server tests use."
    // --wait blocks until the healthcheck passes, so the server never races a database that
    // cannot yet serve queries.
    commandLine("docker", "compose", "-f", e2eComposeFile.absolutePath, "up", "-d", "--wait")
}

val stopE2eDb = tasks.register<Exec>("stopE2eDb") {
    group = "verification"
    description = "Stops the live-server tests' MariaDB and deletes its data."
    commandLine("docker", "compose", "-f", e2eComposeFile.absolutePath, "down", "-v")
}

plugwright {
    testsDir.set(file("src/test/e2e"))

    environments {
        create("local", LocalMode) {
            minecraftVersion.set(minecraft)
            // Records agreement to the Minecraft EULA (https://aka.ms/MinecraftEULA).
            acceptEula.set(true)

            // Not pocketshulker's 25865/25875: another project's test server may be running on
            // this machine, and two servers on one port fail like test failures do.
            port.set(25965)
            rconPort.set(25975)

            // Realty and the companion are staged below, as built.
            useExternalPluginsOnly.set(true)

            downloadPlugins {
                url("https://hangarcdn.papermc.io/plugins/ViaVersion/ViaVersion/versions/$viaVersion/PAPER/ViaVersion-$viaVersion.jar")
                url("https://hangarcdn.papermc.io/plugins/ViaVersion/ViaBackwards/versions/$viaBackwards/PAPER/ViaBackwards-$viaBackwards.jar")
                // The same builds runServer uses: WorldEdit 7.4.6 and WorldGuard 7.0.20 for 26.3,
                // and EssentialsX for a Vault economy, without which Realty disables itself.
                url("https://cdn.modrinth.com/data/1u6JkXh5/versions/YFnqiUlL/worldedit-bukkit-7.4.6.jar")
                url("https://cdn.modrinth.com/data/DKY9btbd/versions/9YdeGXiK/worldguard-bukkit-7.0.20.jar")
                url("https://cdn.modrinth.com/data/hXiIvTyT/versions/nY6VN1XH/EssentialsX-2.22.0.jar")
                url("https://mediafilez.forgecdn.net/files/3007/470/Vault.jar")
                if (economyDir.isPresent) {
                    // Treasury needs LuckPerms to start.
                    url("https://download.luckperms.net/1683/bukkit/loader/LuckPerms-Bukkit-5.5.96.jar")
                }
            }

            writeFiles {
                file("plugins/Realty.jar", realtyJarOverride.orNull ?: builtRealtyJar.get().asFile)
                file("plugins/RealtyE2E.jar", layout.buildDirectory.file("libs/RealtyE2E.jar").get().asFile)
                file("plugins/Realty/database.yml", file("src/server/database.yml"))
                file("plugins/Realty/profiles.yml", file("src/server/profiles.yml"))
                economyDir.orNull?.let { dir ->
                    fun jar(prefix: String) = dir.listFiles { f -> f.name.startsWith(prefix) && f.name.endsWith(".jar") }
                            ?.singleOrNull() ?: error("$dir has no single $prefix*.jar")
                    // Treasury refuses to start unless all four plugins of its release are installed.
                    file("plugins/Treasury.jar", jar("treasury-3"))
                    file("plugins/Business.jar", jar("business-"))
                    file("plugins/ChestShop.jar", jar("chestshop-"))
                    file("plugins/TreasuryAPI.jar", jar("treasury-api-plugin-"))
                    for (plugin in listOf("Treasury", "Business", "TreasuryAPI")) {
                        file("plugins/$plugin/config.yml", file("src/server/economy/$plugin/config.yml"))
                    }
                }
            }

            plugins {
                local("bots-26-1")
            }
        }
    }
}

// Plugwright 3.0.0's tasks hold the Project, which the configuration cache this build turns on
// cannot store. Gradle runs them without it rather than failing.
tasks.matching { it.name.startsWith("plugwright") }.configureEach {
    notCompatibleWithConfigurationCache("plugwright 3.0.0 keeps a reference to the Project")
}

// Plugwright registers its tasks late, so match by name instead of tasks.named(...).
tasks.matching { it.name == "plugwrightProvisionLocal" }.configureEach {
    dependsOn(tasks.jar, ":realty-paper:shadowJar")
}

tasks.matching { it.name == "plugwrightTestLocal" || it.name == "plugwrightRunServerLocal" }.configureEach {
    dependsOn(startE2eDb)
}

tasks.matching { it.name == "plugwrightTestLocal" }.configureEach {
    // A fresh database for every run: the specs assume no sign rows but their own.
    finalizedBy(stopE2eDb)
}

// Two things plugwright 3.0.0 gets wrong for this server, put right before every start.
tasks.matching { it.name == "plugwrightTestLocal" || it.name == "plugwrightRunServerLocal" }.configureEach {
    val runDir = layout.projectDirectory.dir("src/test/e2e/generated/local/run")
    val version = minecraft
    val build = paperBuild
    val sha256Expected = paperSha256

    doFirst {
        // 1. It downloads the oldest build of a version, an alpha for 26.3. The build pinned
        //    above replaces it, checked against its sha256. The build number is kept beside the
        //    jar so the download happens once per build.
        val marker = runDir.file(".paper-build").asFile
        if (!marker.exists() || marker.readText() != build) {
            val info = JsonSlurper().parse(
                URI("https://fill.papermc.io/v3/projects/paper/versions/$version/builds/$build").toURL()
            ) as Map<*, *>
            val download = ((info["downloads"] as Map<*, *>)["server:default"] as Map<*, *>)["url"] as String
            logger.lifecycle("Replacing the test server with Paper $version build $build")

            val fetched = temporaryDir.resolve("paper-$version-$build.jar")
            URI(download).toURL().openStream().use { input ->
                fetched.outputStream().use { output -> input.copyTo(output) }
            }
            val sha256 = MessageDigest.getInstance("SHA-256").digest(fetched.readBytes())
                .joinToString("") { "%02x".format(it) }
            check(sha256 == sha256Expected) {
                "Paper $version build $build has sha256 $sha256, not the pinned $sha256Expected."
            }
            runDir.asFile.mkdirs()
            fetched.copyTo(runDir.file("server.jar").asFile, overwrite = true)
            marker.writeText(build)
        }

        // 2. Paper 26.3 turns the whitelist on in the server.properties it writes, and the bots
        //    are strangers with new names every run. Plugwright has no setting for it.
        val properties = runDir.file("server.properties").asFile
        if (properties.exists()) {
            val overrides = mapOf("white-list" to "false", "enforce-whitelist" to "false")
            val kept = properties.readLines().filterNot { line -> overrides.keys.any { line.startsWith("$it=") } }
            properties.writeText((kept + overrides.map { (key, value) -> "$key=$value" }).joinToString("\n", postfix = "\n"))
        }
    }
}
