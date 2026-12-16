import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm")
    kotlin("plugin.serialization")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    api("org.jsoup:jsoup:1.18.3")
    api("com.squareup.okhttp3:okhttp:4.12.0")
    testImplementation(kotlin("test"))
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test { useJUnitPlatform() }

tasks.register<JavaExec>("probe") {
    description = "Checks every event source against the live sites"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("sg.eventradar.core.ProbeKt")
}

tasks.register<JavaExec>("feed") {
    description = "Builds the public event feed for the web app and browser extension"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("sg.eventradar.core.FeedKt")
}
