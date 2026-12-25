plugins {
    `java-library`
}

dependencies {
    compileOnly(libs.android.api.signature)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}
