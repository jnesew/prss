import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.result.UnresolvedDependencyResult

// Each project's task resolves its own configurations under Gradle's project lock.
val inventoryTasks = allprojects.map { target ->
    target.tasks.register("exportSecurityInventory") {
        group = "verification"
        notCompatibleWithConfigurationCache("Inspects all resolved project configurations")
        val destination = target.layout.buildDirectory.file("security/components.json")
        outputs.file(destination)
        outputs.upToDateWhen { false }
        doLast {
            val components = sortedMapOf<String, MutableSet<String>>()
            val scanned = mutableListOf<String>()
            listOf(
                    "buildscript" to target.buildscript.configurations,
                    "project" to target.configurations,
                )
                .forEach { (kind, configurations) ->
                    configurations
                        .filter { it.isCanBeResolved }
                        .forEach { configuration ->
                            val scope = "${target.path}:$kind:${configuration.name}"
                            scanned.add(scope)
                            val result = configuration.incoming.resolutionResult
                            val unresolved =
                                result.allDependencies.filterIsInstance<
                                    UnresolvedDependencyResult
                                >()
                            check(unresolved.isEmpty()) {
                                "Incomplete dependency inventory in $scope: $unresolved"
                            }
                            result.allComponents.forEach { component ->
                                val id = component.id
                                if (id is ModuleComponentIdentifier) {
                                    components
                                        .getOrPut("${id.group}:${id.module}:${id.version}") {
                                            sortedSetOf()
                                        }
                                        .add(scope)
                                }
                            }
                        }
                }
            destination.get().asFile.apply {
                parentFile.mkdirs()
                writeText(
                    JsonOutput.toJson(
                        mapOf(
                            "configurations" to scanned.sorted(),
                            "components" to
                                components.map { (coordinate, scopes) ->
                                    val (group, name, version) = coordinate.split(":")
                                    mapOf(
                                        "group" to group,
                                        "name" to name,
                                        "version" to version,
                                        "scopes" to scopes.toList(),
                                    )
                                },
                        )
                    ) + "\n"
                )
            }
        }
    }
}

tasks.register("securityInventory") {
    group = "verification"
    description = "Export the resolved Maven graph for the GitHub advisory audit"
    dependsOn(inventoryTasks)
    notCompatibleWithConfigurationCache("Aggregates per-project dependency inventories")
    doLast {
        val inventories =
            rootProject.allprojects.map {
                JsonSlurper()
                    .parse(it.layout.buildDirectory.file("security/components.json").get().asFile)
                    as Map<*, *>
            }
        val destination =
            rootProject.file(
                providers
                    .gradleProperty("securityInventoryOutput")
                    .getOrElse("build/security/inventory.json")
            )
        val components = inventories.flatMap { it["components"] as List<*> }
        val configurations = inventories.flatMap { it["configurations"] as List<*> }
        destination.parentFile.mkdirs()
        destination.writeText(
            JsonOutput.prettyPrint(
                JsonOutput.toJson(
                    mapOf(
                        "gradleVersion" to gradle.gradleVersion,
                        "gradleHome" to gradle.gradleHomeDir?.absolutePath,
                        "javaVersion" to System.getProperty("java.version"),
                        "configurations" to configurations,
                        "components" to components,
                    )
                )
            ) + "\n"
        )
        println(
            "Inventoried ${components.size} Maven entries across ${configurations.size} configurations"
        )
    }
}
