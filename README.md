# JsMacros Python

Adds Python to JsMacros through GraalPy 24.0.1. Put the companion jar alongside JsMacros 2.5.x in your Fabric client's `mods` folder, then run a `.py` script from JsMacros.

Requires Java 25 or newer and Fabric Loader 0.19.3 or newer. JsMacros dev builds starting with 2.5.0 are accepted. This companion must use the same Graal version as JsMacros.

GraalPy and native LLVM are bundled as Fabric nested jars. JsMacros supplies the shared Graal SDK and JavaScript dependencies; Python is discovered by the existing Graal engine. There is no separate extension loader or Kotlin runtime dependency.

## Build

Use JDK 21:

```sh
./gradlew clean build
```

The jar is written to `build/libs/jsmacros-python-1.0.0.jar`. Checks open the packaged nested jars in an isolated classloader, discover Python and LLVM alongside JavaScript, and execute Python and JavaScript. They don't launch Minecraft.

## Licenses

This project's code is MIT. Bundled GraalVM Community components have their own licenses, including UPL and GPLv2 with the Classpath Exception. See `THIRD-PARTY-NOTICES.txt` and `licenses/`. The jar's `META-INF/bundled-dependencies.txt` lists the exact bundled artifacts and Fabric IDs.

The exact upstream profiler source jar is included under `META-INF/sources/`, outside the runtime classpath. Public binary distribution still needs to satisfy the GPL components' corresponding-source requirements, including any required build material. Do not assume the MIT license covers the bundled runtime.
