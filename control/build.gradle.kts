plugins {
    `java-library`
}

java.toolchain.languageVersion.set(JavaLanguageVersion.of(17))
base.archivesName.set("mcbot-control")

repositories { mavenCentral() }

dependencies {
    api(project(":common"))
    api(project(":platform:ui"))
    implementation(project(":ui"))
    compileOnly("org.projectlombok:lombok:1.18.42")
    annotationProcessor("org.projectlombok:lombok:1.18.42")
    testImplementation("junit:junit:4.13.2")
}
