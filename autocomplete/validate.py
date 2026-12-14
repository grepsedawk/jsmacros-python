# SPDX-License-Identifier: MIT
import ast
from pathlib import Path
import sys


def effective_exports(trees, module):
    exports = {}
    for node in trees[module].body:
        if isinstance(node, ast.ImportFrom):
            for alias in node.names:
                if alias.name == "*":
                    exports.update(effective_exports(trees, node.module))
                else:
                    exports[alias.asname or alias.name] = (node.module, alias.name)
        elif isinstance(node, ast.Assign):
            for target in node.targets:
                if isinstance(target, ast.Name):
                    exports[target.id] = (module, target.id)
    return {name: binding for name, binding in exports.items() if not name.startswith("_")}


def validate(directory):
    package = directory / "JsMacrosAC"
    files = sorted(package.glob("*.py"))
    assert len(files) > 100, f"Only {len(files)} Python files generated"
    trees = {}
    for file in files:
        text = file.read_text(encoding="utf-8")
        compile(text, file.name, "exec")
        trees[file.stem] = ast.parse(text, filename=file.name)
        assert "/Users/" not in text and "/home/runner/" not in text, file.name
        for node in ast.walk(trees[file.stem]):
            if isinstance(node, ast.ImportFrom) and node.level == 1:
                assert node.module in {path.stem for path in files}, (file.name, node.module)
    for module, name, method in (
        ("FChat", "FChat", "log"),
        ("FPlayer", "FPlayer", "getPlayer"),
        ("FJsMacros", "FJsMacros", "on"),
        ("FJsMacros", "FJsMacros", "once"),
    ):
        cls = next(node for node in trees[module].body if isinstance(node, ast.ClassDef) and node.name == name)
        assert any(isinstance(node, ast.FunctionDef) and node.name == method for node in cls.body), (module, method)
    assert any(isinstance(node, ast.Assign) and any(isinstance(target, ast.Name) and target.id == "Chat" for target in node.targets) for node in trees["libraries"].body)
    exports = effective_exports(trees, "__init__")
    for node in trees["libraries"].body:
        if isinstance(node, ast.Assign):
            for target in node.targets:
                if isinstance(target, ast.Name):
                    assert exports.get(target.id) == ("libraries", target.id), f"Package export shadows libraries.{target.id}"
    assert "EventTick" in trees
    assert (directory / "README.md").is_file()
    assert (directory / "LICENSE").is_file()
    assert not (directory / "setup.py").exists()
    print(f"Validated {len(files)} autocomplete files")


if __name__ == "__main__":
    validate(Path(sys.argv[1]))
