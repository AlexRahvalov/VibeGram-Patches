extension {
    name = "extensions/extension.mpe"
}

android {
    namespace = "app.vibegram.extension"
}

dependencies {
    compileOnly(project(":telegram-api-stubs"))
}
