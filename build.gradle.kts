buildscript {
    dependencies {
        // AGP's built-in Kotlin uses this version without a separate Android Kotlin plugin.
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.21")
        classpath(platform("org.bouncycastle:bc-jdk18on-bom:1.87"))
        constraints {
            add("classpath", "com.google.guava:guava:33.8.0-jre")
            add("classpath", "org.apache.commons:commons-lang3:3.22.0")
            add("classpath", "org.apache.httpcomponents:httpclient:4.5.14")
            add("classpath", "org.bitbucket.b_c:jose4j:0.9.7")
            add("classpath", "org.jdom:jdom2:2.0.6.1")
        }
    }
}

plugins {
    id("com.android.application") version "9.5.1" apply false
}

apply(from = "gradle/security-inventory.gradle.kts")

// AGP's isolated lint/compiler configurations do not inherit buildscript constraints.
// These targeted replacements fix reviewed GitHub advisories; see docs/SECURITY.md.
subprojects {
    val patchedTooling =
        mapOf(
            "com.google.guava:guava" to "33.8.0-jre",
            "org.apache.commons:commons-lang3" to "3.22.0",
            "org.apache.httpcomponents:httpclient" to "4.5.14",
            "org.bitbucket.b_c:jose4j" to "0.9.7",
            "org.jdom:jdom2" to "2.0.6.1",
            "org.bouncycastle:bcprov-jdk18on" to "1.87",
            "org.bouncycastle:bcpkix-jdk18on" to "1.87",
            "org.bouncycastle:bcutil-jdk18on" to "1.87",
        )
    configurations.configureEach {
        resolutionStrategy.eachDependency {
            patchedTooling["${requested.group}:${requested.name}"]?.let {
                useVersion(it)
                because(
                    "Patched tooling dependency; reviewed GitHub advisories in docs/SECURITY.md"
                )
            }
        }
    }
}
