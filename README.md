openhds-tablet
==============

Android app for Health and Demographic Data collection and management.

This project has been converted from the old Eclipse ADT / Maven layout to a
standard Android Studio (Gradle) project.

Opening in Android Studio
-------------------------

1. Install a recent Android Studio (Ladybug 2024.2 or newer). It ships with JDK 17+, which the build needs.
2. File > Open, and pick this folder (the one with `settings.gradle`).
3. Let Gradle sync. Android Studio downloads the Android SDK platform 34 and all dependencies.
4. Run the `app` configuration on a device or emulator.

From the command line: `./gradlew assembleDebug` (the APK lands in `app/build/outputs/apk/debug/`).

Project layout
--------------

    settings.gradle, build.gradle, gradle.properties   Gradle project files
    gradlew, gradle/wrapper/                           Gradle wrapper (Gradle 8.9)
    app/build.gradle                                   App module: SDK levels and dependencies
    app/src/main/AndroidManifest.xml
    app/src/main/java/                                 Java sources (was src/main/java)
    app/src/main/res/                                  Resources (was res/)
    app/src/main/assets/                               Assets (was assets/)
    app/src/test/java/                                 Unit tests (was src/test/java)
    xforms/                                            ODK forms and printable PDFs (not part of the APK)

Dependencies
------------

The jars, native libraries and the `google-play-services_lib` Eclipse library project are replaced by Gradle dependencies:

| Eclipse / Maven                                   | Gradle                                                  |
|---------------------------------------------------|---------------------------------------------------------|
| android.support compatibility-v4                  | `androidx.fragment:fragment`                            |
| google-play-services_lib (Maps)                   | `com.google.android.gms:play-services-maps`             |
| sqlcipher 3.0.1 jar + `libs/armeabi/*.so`         | `net.zetetic:android-database-sqlcipher:3.5.9` (same API and database format, all ABIs) |
| jbcrypt 0.3m                                      | `org.mindrot:jbcrypt:0.3m`                              |
| Apache HTTP client (built into old SDKs)          | `useLibrary 'org.apache.http.legacy'`                   |
| junit 4.10                                        | `junit:junit:4.13.2` (tests only)                       |
