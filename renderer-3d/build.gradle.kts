import com.unciv.build.BuildConfig
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("kotlin")
}

sourceSets {
    main {
        java.srcDir("src/")
        resources.srcDir("resources/")
    }
    test {
        java.srcDir("test/")
    }
}

dependencies {
    testImplementation(libs.junit)
    // For driving the actual game, see GameHarness
    testImplementation(project(":desktop"))
    testImplementation(libs.coroutines.core)
}

tasks.test {
    // For loading rulesets
    workingDir = file("../android/assets")
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_1_8
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_1_8
    targetCompatibility = JavaVersion.VERSION_1_8
}

// ./gradlew :renderer-3d:sandbox -Psandbox.args="--capture=/some/dir --width=2560 --height=1440"
tasks.register<JavaExec>("sandbox") {
    description = "Run the standalone 3D look-dev sandbox"
    mainClass.set("com.unciv.renderer3d.sandbox.SandboxLauncher")
    classpath = sourceSets.main.get().runtimeClasspath
    workingDir = file("../android/assets")
    // Lets the sandbox hot-reload shaders from source
    systemProperty("renderer3d.shaderDir", file("resources/shaders3d").absolutePath)
    args = ((project.findProperty("sandbox.args") as String?) ?: "").split(" ").filter { it.isNotEmpty() }
}

// For launching the sandbox as a plain java process
tasks.register("sandboxClasspath") {
    val cp = sourceSets.main.get().runtimeClasspath
    doLast { println(cp.asPath) }
}

// Plays a scripted game in a window and takes screenshots:
// ./gradlew :renderer-3d:gameHarness -Pharness.args="--data-dir=/some/empty/dir --out=/some/dir"
tasks.register<JavaExec>("gameHarness") {
    description = "Exercise the 3D world map in the real game"
    mainClass.set("com.unciv.renderer3d.dev.GameHarness")
    classpath = sourceSets.test.get().runtimeClasspath
    workingDir = file("../android/assets")
    args = ((project.findProperty("harness.args") as String?) ?: "").split(" ").filter { it.isNotEmpty() }
}

// Plays the built jar like somebody who has never started it, in a home folder made up for this:
// ./gradlew :renderer-3d:newPlayerCheck -Pharness.args="--out=/some/dir"
tasks.register<JavaExec>("newPlayerCheck") {
    description = "Check the first start of the built game"
    dependsOn(":desktop:dist", "testClasses")
    mainClass.set("com.unciv.renderer3d.dev.GameHarness")
    classpath = files("$rootDir/desktop/build/libs/${BuildConfig.appName}.jar") + sourceSets.test.get().output
    val home = temporaryDir.resolve("home")
    workingDir = temporaryDir.resolve("started-here")
    // The game must not find the folders of whoever runs this
    environment("XDG_DATA_HOME", home.resolve(".local/share").path)
    environment("APPDATA", home.resolve("AppData/Roaming").path)
    environment("ALSOFT_DRIVERS", "null") // No sound
    args = listOf("--new-player", "--data-dir=$home") + ((project.findProperty("harness.args") as String?) ?: "").split(" ").filter { it.isNotEmpty() }
    doFirst {
        temporaryDir.deleteRecursively()
        workingDir.mkdirs()
    }
}
