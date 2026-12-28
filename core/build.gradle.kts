import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    testImplementation(libs.junit)
}

tasks.test {
    // Teste opcional com a base completa, que não faz parte do repositório.
    systemProperty("baseLocal", rootProject.file("dados-locais/alertas.csv").path)
    inputs.dir(rootProject.file("dados-locais")).optional().withPropertyName("dadosLocais")
    testLogging { showStandardStreams = true }
}
