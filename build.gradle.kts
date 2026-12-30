plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

// Formatação: ktlintCheck confere (no CI) e ktlintFormat corrige. As regras ficam no .editorconfig.
val ktlint = configurations.create("ktlint") {
    attributes { attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.SHADOWED)) }
}

dependencies { add("ktlint", libs.ktlint.cli) }

fun JavaExec.useKtlint(vararg options: String) {
    group = "verification"
    classpath = ktlint
    mainClass = "com.pinterest.ktlint.Main"
    jvmArgs("--add-opens=java.base/java.lang=ALL-UNNAMED")
    args(*options, "**/src/**/*.kt", "**/*.kts", "!**/build/**")
}

tasks.register<JavaExec>("ktlintCheck") {
    description = "Confere a formatação do Kotlin."
    useKtlint()
}

tasks.register<JavaExec>("ktlintFormat") {
    description = "Corrige a formatação do Kotlin."
    useKtlint("--format")
}
