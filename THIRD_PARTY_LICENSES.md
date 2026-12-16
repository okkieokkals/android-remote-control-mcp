# Third-Party Licenses

Android Remote Control MCP is licensed under the GNU General Public License v3.0 or later (see
[LICENSE.md](LICENSE.md)). It uses the third-party components listed below; each of them remains under its own
license, available at the linked location. Components marked as downloaded at runtime are not part of the APK.
Versions are intentionally not listed: the exact versions of a given release are recorded in
`gradle/libs.versions.toml` (plus Gradle's dependency resolution).

Dependencies used only at build or test time (JUnit, MockK, Turbine, Testcontainers, ktlint, detekt, the Android
Gradle Plugin, ...) are not part of the app and are not listed.

## Android libraries (Gradle dependencies)

| Component | License | Source |
|---|---|---|
| AndroidX / Jetpack libraries (`androidx.*`, `org.jetbrains.androidx.*`) | Apache-2.0 | https://github.com/androidx/androidx |
| Protocol Buffers (bundled by `androidx.datastore:datastore-preferences-external-protobuf`) | BSD-3-Clause | https://github.com/protocolbuffers/protobuf |
| Compose Multiplatform (`org.jetbrains.compose.*`) | Apache-2.0 | https://github.com/JetBrains/compose-multiplatform |
| Kotlin standard library and kotlinx libraries (`org.jetbrains.kotlin`, `org.jetbrains.kotlinx`) | Apache-2.0 | https://github.com/JetBrains/kotlin and https://github.com/Kotlin |
| JetBrains Java annotations (`org.jetbrains:annotations`) | Apache-2.0 | https://github.com/JetBrains/java-annotations |
| Ktor | Apache-2.0 | https://github.com/ktorio/ktor |
| Netty | Apache-2.0 | https://github.com/netty/netty |
| OkHttp | Apache-2.0 | https://github.com/square/okhttp |
| Okio | Apache-2.0 | https://github.com/square/okio |
| Coil | Apache-2.0 | https://github.com/coil-kt/coil |
| Dagger and Hilt | Apache-2.0 | https://github.com/google/dagger |
| Material Components for Android | Apache-2.0 | https://github.com/material-components/material-components-android |
| Accompanist | Apache-2.0 | https://github.com/google/accompanist |
| Google Play services client libraries (`com.google.android.gms`, `gms` flavor only) | Android Software Development Kit License | https://developer.android.com/studio/terms |
| Guava (`guava`, `failureaccess`, `listenablefuture`) | Apache-2.0 | https://github.com/google/guava |
| J2ObjC annotations | Apache-2.0 | https://github.com/google/j2objc |
| Error Prone annotations | Apache-2.0 | https://github.com/google/error-prone |
| AutoValue annotations | Apache-2.0 | https://github.com/google/auto |
| JSR-305 annotations (`com.google.code.findbugs:jsr305`) | BSD-3-Clause (the POM declares Apache-2.0) | https://github.com/findbugsproject/findbugs |
| MCP Kotlin SDK | MIT | https://github.com/modelcontextprotocol/kotlin-sdk |
| Shizuku API (`dev.rikka.shizuku:api`, `provider`, `aidl`, `shared`) | MIT | https://github.com/RikkaApps/Shizuku-API |
| ProcessPhoenix (`com.jakewharton:process-phoenix`) | Apache-2.0 | https://github.com/JakeWharton/ProcessPhoenix |
| java-jwt | MIT | https://github.com/auth0/java-jwt |
| Jackson (`jackson-core`, `jackson-databind`, `jackson-annotations`) | Apache-2.0 | https://github.com/FasterXML/jackson |
| Bouncy Castle (`bcprov`, `bcpkix`, `bcutil`) | Bouncy Castle Licence (MIT-style) | https://www.bouncycastle.org/licence.html |
| Checker Framework qualifiers (`checker-qual`) | MIT | https://github.com/typetools/checker-framework |
| SLF4J (`slf4j-api`, `slf4j-android`) | MIT | https://www.slf4j.org/license.html |
| Jetty ALPN API (`alpn-api`) | Apache-2.0 OR EPL-1.0 | https://github.com/jetty-project/jetty-alpn |
| Typesafe Config (`com.typesafe:config`) | Apache-2.0 | https://github.com/lightbend/config |
| kotlin-logging | Apache-2.0 | https://github.com/oshai/kotlin-logging |
| JSR-330 (`javax.inject`) and Jakarta Inject API | Apache-2.0 | https://github.com/eclipse-ee4j/injection-api |
| JSpecify annotations | Apache-2.0 | https://github.com/jspecify/jspecify |
| osmdroid | Apache-2.0 | https://github.com/osmdroid/osmdroid |

## Data and models

| Component | License | Source |
|---|---|---|
| DB-IP IP to City Lite database (compiled into the app at build time) | CC BY 4.0 | https://db-ip.com |

## Artwork

| Component | License | Source |
|---|---|---|
| Android robot, modified in the ARC MCP logo and the app icon | CC BY 3.0 | https://developer.android.com/distribute/marketing-tools/brand-guidelines |

The Android robot is reproduced or modified from work created and shared by Google and used according to terms described in the Creative Commons 3.0 Attribution License.
