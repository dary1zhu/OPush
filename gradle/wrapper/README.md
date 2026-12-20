# Wrapper provenance

Gradle 8.10.2 scripts and wrapper JAR were obtained unchanged from the
[official Gradle v8.10.2 repository](https://github.com/gradle/gradle/tree/v8.10.2),
under its Apache 2.0 license. This is open-source build tooling, not an OEM blob.

Wrapper JAR SHA-256:
`2db75c40782f5e8ba1fc278a5574bab070adccb2d21ca5a6e5ed840888448046`.

The distribution checksum is pinned in gradle-wrapper.properties and was
verified by a successful download/build. scripts/check-source-contract.py checks
the committed JAR hash; Gradle setup CI also validates wrapper tooling.
