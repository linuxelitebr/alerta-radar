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
    val base = listOf("alertas.csv", "maparadar.csv.xls", "maparadar.csv")
        .map { rootProject.file("dados-locais/$it") }.firstOrNull { it.isFile }
    systemProperty("baseComunidade", rootProject.file("dados/comunidade.csv").path)
    inputs.file(rootProject.file("dados/comunidade.csv"))
    systemProperty("baseAberta", rootProject.file("dados/openstreetmap.csv").path)
    inputs.file(rootProject.file("dados/openstreetmap.csv"))
    systemProperty("baseOficial", rootProject.file("dados/oficiais.csv").path)
    inputs.file(rootProject.file("dados/oficiais.csv"))
    // Só na automação mensal: a pasta com as bases de antes da atualização, para comparar os trechos.
    val previous = providers.gradleProperty("basesAnteriores")
    systemProperty("basesAnteriores", previous.getOrElse(""))
    previous.orNull?.let { inputs.dir(it).withPropertyName("basesAnteriores") }
    systemProperty("relatorioTrechos", layout.buildDirectory.file("trechos.txt").get().asFile.path)
    systemProperty("baseLocal", base?.path.orEmpty())
    inputs.dir(rootProject.file("dados-locais")).optional().withPropertyName("dadosLocais")
    testLogging { showStandardStreams = true }
}
