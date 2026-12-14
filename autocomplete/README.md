# JsMacrosAC

Autocomplete files for [JsMacros](https://grepsedawk.github.io/JSMacros/). Your editor can read these files to suggest methods and show their Java documentation. They don't run JsMacros, and importing them at runtime can break your scripts.

## Download

Open a successful [Build workflow run](https://github.com/grepsedawk/jsmacros-python/actions/workflows/build.yml) and download **jsmacros-python-stubs** from its Artifacts section. GitHub requires you to sign in to download Actions artifacts. Unzip it beside your scripts, so `JsMacrosAC/` is on your editor's Python search path. `README.md` and `LICENSE` are also at the archive root.

The separate **jsmacros-python** artifact contains the companion mod jar. You don't need to put the autocomplete files in your `mods` folder or install them with pip.

## Imports

Keep autocomplete imports inside `if TYPE_CHECKING:`. Your editor reads these imports, but they don't run when JsMacros executes the script:

```python
from typing import TYPE_CHECKING

if TYPE_CHECKING:
    from JsMacrosAC import *
```

To import only the libraries:

```python
from typing import TYPE_CHECKING

if TYPE_CHECKING:
    from JsMacrosAC.libraries import *
```

For an event script:

```python
from typing import TYPE_CHECKING

if TYPE_CHECKING:
    from JsMacrosAC import EventAirChange
    event = EventAirChange(0)
```

The `0` is only for your editor. JsMacros supplies `event` at runtime.

The modules are `libraries`, `helpers`, `events`, `mixins`, and `rest`. Libraries such as `Chat`, `Player`, and `JsMacros` are available from `libraries` or the package root. Overload support depends on your editor; check the method documentation if it only shows one signature.

## Build

Use a JsMacros source checkout, JDK 21 to launch its Gradle wrapper, a Java 25 toolchain, and Python 3. CI uses JsMacros commit `0cac34c72dcdcd35f94991d4576311920ed30e09` and its default Minecraft profile (26.4). To reproduce that source checkout alongside this companion:

```sh
git clone https://github.com/grepsedawk/JsMacros.git ../JsMacros
git -C ../JsMacros checkout 0cac34c72dcdcd35f94991d4576311920ed30e09
../JsMacros/gradlew -p ../JsMacros \
    --init-script "$PWD/autocomplete/python-stubs.init.gradle.kts" \
    validatePythonStubs --no-daemon
```

Run those commands from the companion repository. Output goes to its `build/python-stubs/`, with `JsMacrosAC/`, this README, and the MPL license. To use another checkout, change the wrapper and `-p` paths. Without `-PmcProfile`, generation uses that checkout's latest default profile.

The companion init script compiles its own doclet with JsMacros' shared `FileHandler` and doclet options. It doesn't load the old Python doclet from JsMacros' buildSrc jar, and still works after that old doclet and `docs/python` have been removed. Python validates every generated file without importing or executing the stubs, checks their relative imports, and checks representative library methods and events. CI generates twice and compares the output.

The old generator's `setup.py` used a timestamp in its package version and carried upstream publishing metadata. It is no longer emitted, and this workflow does not publish to PyPI.

## License

The doclet was copied from JsMacros and remains MPL-2.0, including changes to that code. See `licenses/MPL-2.0.txt` in the companion source. The init script and validator are MIT. Generated files describe JsMacros' MPL-covered API and documentation; the artifact includes that license as `LICENSE`.
