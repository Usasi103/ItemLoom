plugins { `java-library` }

dependencies {
    compileOnly("io.papermc.paper:paper-api:26.2.build.121-stable")
    implementation("net.momirealms:sparrow-yaml:1.0.22")
    implementation("com.zaxxer:HikariCP:7.0.2") { exclude(group = "org.slf4j", module = "slf4j-api") }
}
