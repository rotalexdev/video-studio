# spike/cmp-render — fast-compose feasibility spike

Completed CMP spike: renders a real generated card chunk through the
`io.github.fast-compose:fast-compose` library on JVM and compiles the
Wasm target, proving the library can preview generated scenes before
any vendored JS engine is retired. It is **not** part of the product
and is excluded from the default Gradle build
(`settings.gradle.kts` only includes it when the `includeSpike`
project property is present).

Run it on demand:

```bash
# JVM render test (skips cleanly when the fast-compose binary is absent)
./gradlew -PincludeSpike=true :spike:cmp-render:jvmTest

# Full spike build (JVM + Wasm compile/link)
./gradlew -PincludeSpike=true :spike:cmp-render:build
```
