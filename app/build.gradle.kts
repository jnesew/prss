import com.android.build.api.artifact.SingleArtifact
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import java.util.zip.ZipFile
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
}

android {
    namespace = "io.github.jnesew.prss"
    compileSdk {
        version =
            release(37) {
                minorApiLevel = 2
            }
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "io.github.jnesew.prss"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0-dev"
        testInstrumentationRunner = "io.github.jnesew.prss.MigrationInstrumentation"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.all {
            it.useJUnitPlatform()
            it.enableAssertions = true
            it.failOnNoDiscoveredTests = true
        }
    }
}

kotlin {
    jvmToolchain(17)
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation("net.sf.kxml:kxml2:2.3.0")
}

androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        val runtime = variant.runtimeConfiguration.incoming.resolutionResult.rootComponent.map { root ->
            val coordinates = sortedSetOf<String>()
            val visited = mutableSetOf<org.gradle.api.artifacts.component.ComponentIdentifier>()
            fun visit(component: org.gradle.api.artifacts.result.ResolvedComponentResult) {
                if (!visited.add(component.id)) return
                val id = component.id
                if (id is ModuleComponentIdentifier) coordinates.add("${id.group}:${id.module}:${id.version}")
                for (dependency in component.dependencies) {
                    check(dependency is org.gradle.api.artifacts.result.ResolvedDependencyResult) {
                        "Could not resolve release notice inventory entry ${dependency.requested}"
                    }
                    visit(dependency.selected)
                }
            }
            visit(root)
            coordinates.toList()
        }
        val assets = layout.projectDirectory.dir("src/main/assets/licenses")
        val apks = variant.artifacts.get(SingleArtifact.APK)
        val verify = tasks.register("verifyReleaseNotices") {
            group = "verification"
            description = "Verify the reviewed runtime inventory and notice assets in the release APK."
            inputs.property("runtimeComponents", runtime)
            inputs.dir(assets)
            inputs.dir(apks)
            doLast {
                val reviewed = assets.file("components.txt").asFile.readLines().filter(String::isNotBlank)
                    .map { it.split('|') }
                val expected = reviewed.map { it[0] }.toSet()
                val resolved = runtime.get().toSet()
                check(expected == resolved) {
                    "Review release notices. New components: ${resolved - expected}; removed: ${expected - resolved}"
                }
                val required = reviewed.flatMap { it.subList(2, 4) }.toSet() + "components.txt"
                val releaseApks = apks.get().asFile.listFiles().orEmpty().filter { it.extension == "apk" }
                check(releaseApks.isNotEmpty()) { "No release APKs found" }
                for (apk in releaseApks) ZipFile(apk).use { zip ->
                    for (name in required) {
                        val entry = checkNotNull(zip.getEntry("assets/licenses/$name")) {
                            "${apk.name} is missing the license asset $name"
                        }
                        check(zip.getInputStream(entry).use { it.readBytes() }
                            .contentEquals(assets.file(name).asFile.readBytes())) {
                            "${apk.name} contains a stale license asset $name"
                        }
                    }
                }
            }
        }
        tasks.matching { it.name == "assembleRelease" }.configureEach { finalizedBy(verify) }
    }
}
