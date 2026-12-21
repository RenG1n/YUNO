# Third-party dependencies

YUNO is distributed under GPL-3.0-only. This file records the major runtime
libraries used by the application; transitive dependencies are supplied by
Gradle and must remain covered by their respective licenses.

| Component | Version | Purpose | License |
|---|---:|---|---|
| NewPipe Extractor | v0.26.5 | YouTube metadata, search and stream extraction | GPL-3.0-or-later |
| Xray-core | v26.11.9 | Proxy protocols and VPN tunnel engine | MPL-2.0 |
| AndroidX Media3 | 1.5.1 | Audio/video playback (including HLS and DASH modules) | Apache-2.0 |
| Jetpack Compose | BOM 2024.12.01 | Native Android UI | Apache-2.0 |
| Coil | 2.7.0 | Thumbnail loading | Apache-2.0 |
| JUnit | 4.13.2 | JVM unit tests | EPL-1.0 |
| org.json | 20240303 | JVM test JSON implementation | JSON license / public domain-style notice |

NewPipe Extractor is an independent upstream project:
https://github.com/TeamNewPipe/NewPipeExtractor

Xray-core is integrated as a separate Go module and packaged into an Android
AAR by CI. Its MPL-2.0 license text is included at
LICENSES/XRAY-MPL-2.0.txt. Keep the upstream license and notices with
redistributions.

The NewPipe Extractor GPL license is compatible with this project's
GPL-3.0 licensing. The extractor is used as a library; YUNO does not copy its
source files into this repository.


JUnit and org.json are test-only dependencies; they are not packaged into the
Android application runtime.
