import org.gradle.jvm.tasks.Jar

group = "app.vibegram"

patches {
    about {
        name = "VibeGram Patches"
        description = "A small set of independently developed patches."
        source = "https://github.com/AlexRahvalov/VibeGram-Patches"
        author = "Alex Rahvalov"
        contact = "GitHub: AlexRahvalov"
        license = "Not specified"
        website = "https://github.com/AlexRahvalov/VibeGram-Patches"
    }
}

// Use a non-release CI suffix without assigning or changing the project version.
tasks.named<Jar>("jar") {
    archiveVersion.set("ci")
}
