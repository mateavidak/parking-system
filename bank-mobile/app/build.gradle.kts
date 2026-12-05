plugins {
    id("com.android.application") version "9.2.1"
}

android {
    namespace = "rs.ac.uns.ftn.sep.bankmobile"
    compileSdk {
        version = release(36) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "rs.ac.uns.ftn.sep.bankmobile"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }
}

dependencies {
    implementation("androidx.activity:activity:1.13.0")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
}

abstract class GenerateDebugBankTrust : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val caFiles: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun generate() {
        val output = outputDirectory.get().asFile
        val ca = caFiles.files.singleOrNull()?.takeIf { it.isFile }
        val certificate = output.resolve("raw/local_bank_ca.crt")
        if (ca != null) {
            certificate.parentFile.mkdirs()
            ca.copyTo(certificate, overwrite = true)
        } else {
            certificate.delete()
        }

        val anchors = if (ca != null) """<certificates src="@raw/local_bank_ca"/>""" else ""
        val config = output.resolve("xml/network_security_config.xml")
        config.parentFile.mkdirs()
        config.writeText("""
            <network-security-config>
                <base-config cleartextTrafficPermitted="false"/>
                <domain-config cleartextTrafficPermitted="false">
                    <domain>localhost</domain>
                    <trust-anchors>
                        <certificates src="system"/>
                        $anchors
                    </trust-anchors>
                </domain-config>
            </network-security-config>
        """.trimIndent())
    }
}

androidComponents {
    onVariants(selector().withBuildType("debug")) { variant ->
        val trust = tasks.register<GenerateDebugBankTrust>("generateDebugBankTrust") {
            caFiles.from(rootProject.layout.projectDirectory.file("../infra/certs/out/ca.crt"))
            outputDirectory.set(layout.buildDirectory.dir("generated/res/debugBankTrust"))
        }
        variant.sources.res?.addGeneratedSourceDirectory(trust, GenerateDebugBankTrust::outputDirectory)
    }
}
