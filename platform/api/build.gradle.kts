plugins {
    `java-library`
}

java.toolchain.languageVersion.set(JavaLanguageVersion.of(17))
base.archivesName.set("mcbot-platform-api")

repositories { mavenCentral() }

dependencies {
    api(project(":common"))
    compileOnly("org.projectlombok:lombok:1.18.42")
    annotationProcessor("org.projectlombok:lombok:1.18.42")
    testImplementation("junit:junit:4.13.2")
}
