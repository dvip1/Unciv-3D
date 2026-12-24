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
