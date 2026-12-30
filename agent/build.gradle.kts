import java.util.zip.ZipFile

// The code added to the browser. It has no resources and no manifest of its own (:repack writes
// those into the APK), so this is a plain JVM module turned into dex, not an Android project.
plugins { kotlin("jvm") }

kotlin { jvmToolchain(21) }
java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile> {
    compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
}

// android.jar from an installed SDK, or Robolectric's framework jar where there is no SDK.
val sdkJar = System.getenv("ANDROID_HOME")?.let { file("$it/platforms/android-36/android.jar") }?.takeIf { it.exists() }
val framework: FileCollection = if (sdkJar != null) files(sdkJar) else
    files(configurations.detachedConfiguration(dependencies.create("org.robolectric:android-all:16-robolectric-13921718")))

val aars by configurations.creating { isTransitive = false }
val r8 by configurations.creating

dependencies {
    aars("com.rousecontext:provider:1.0.0@aar")
    aars("androidx.lifecycle:lifecycle-service:2.10.0@aar")
    aars("androidx.lifecycle:lifecycle-runtime-android:2.10.0@aar")
    aars("androidx.lifecycle:lifecycle-runtime-ktx-android:2.10.0@aar")
    aars("androidx.arch.core:core-runtime:2.2.0@aar")
    implementation("androidx.lifecycle:lifecycle-common-jvm:2.10.0")
    implementation("androidx.arch.core:core-common:2.2.0")
    implementation("androidx.annotation:annotation-jvm:1.9.1")
    implementation("androidx.collection:collection-jvm:1.5.0")
    implementation(project(":core"))
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    compileOnly(framework)
    r8("com.android.tools:r8:8.13.17")
}

val aarJars by tasks.registering {
    val out = layout.buildDirectory.dir("aar-jars")
    inputs.files(aars); outputs.dir(out)
    doLast {
        aars.files.forEach { aar ->
            ZipFile(aar).use { z ->
                z.getInputStream(z.getEntry("classes.jar")).use { i ->
                    out.get().file(aar.name.removeSuffix(".aar") + ".jar").asFile.outputStream().use(i::copyTo)
                }
            }
        }
    }
}
val aarClasses = files(fileTree(layout.buildDirectory.dir("aar-jars"))).builtBy(aarJars)
dependencies { implementation(aarClasses) }

// boot/ is all that goes on the browser's own class path; everything else is loaded in isolation.
val bootJar by tasks.registering(Jar::class) {
    archiveClassifier = "boot"; from(sourceSets.main.get().output) { include("com/monkopedia/ralkalest/boot/**") }
}
val agentJar by tasks.registering(Jar::class) {
    archiveClassifier = "agent"; from(sourceSets.main.get().output) { exclude("com/monkopedia/ralkalest/boot/**") }
}

fun d8(name: String, jars: FileCollection) = tasks.register<JavaExec>(name) {
    val out = layout.buildDirectory.dir("dex/$name")
    inputs.files(jars); outputs.dir(out)
    classpath = r8; mainClass = "com.android.tools.r8.D8"
    doFirst { out.get().asFile.deleteRecursively(); out.get().asFile.mkdirs() }
    argumentProviders.add {
        listOf("--release", "--min-api", "29", "--output", out.get().asFile.path) +
            framework.files.flatMap { listOf("--lib", it.path) } + jars.files.map { it.path }
    }
}
val bootDex = d8("bootDex", files(bootJar))

// Our own half brings a lot of library code it never calls, so R8 leaves that out.
// It gets classes alone: with the rules inside the coroutines' jar, it drops the lookup of Android's
// main thread by name, for one through META-INF/services, and dex in assets/ has no such files.
val agentClasses by tasks.registering(Jar::class) {
    dependsOn(agentJar, aarJars, configurations.runtimeClasspath)
    archiveClassifier = "classes"; isZip64 = true; duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from({ (files(agentJar) + configurations.runtimeClasspath.get()).map { zipTree(it) } }) { include("**/*.class"); exclude("META-INF/**") }
}
val agentDex by tasks.registering(JavaExec::class) {
    val jars = files(agentJar) + configurations.runtimeClasspath.get()
    val out = layout.buildDirectory.dir("dex/agentDex"); val ours = file("shrink.pro")
    val theirs = layout.buildDirectory.file("libraries.pro")
    inputs.files(jars, ours, agentClasses); outputs.dir(out)
    classpath = r8; mainClass = "com.android.tools.r8.R8"
    doFirst {
        out.get().asFile.deleteRecursively(); out.get().asFile.mkdirs()
        theirs.get().asFile.writeText(jars.files.joinToString("\n") { jar ->
            ZipFile(jar).use { z ->
                z.entries().toList().filter { it.name.startsWith("META-INF/proguard/") && !it.isDirectory }
                    .joinToString("\n") { z.getInputStream(it).reader().readText() }
            }
        })
    }
    argumentProviders.add {
        listOf("--release", "--pg-compat", "--min-api", "29", "--output", out.get().asFile.path, "--pg-conf", ours.path, "--pg-conf", theirs.get().asFile.path) +
            framework.files.flatMap { listOf("--lib", it.path) } + agentClasses.get().archiveFile.get().asFile.path
    }
}
tasks.register("dex") { dependsOn(bootDex, agentDex) }
