#!/usr/bin/env python3
"""Check every mixin target in legacy/1.20.1/src against the mapped 1.20.1 classpath.

A mixin names its targets in strings: `@Inject(method = "dropAllDeathLoot")` and
`@At(target = "Lnet/...;playSound(...)V")`. Neither is checked by javac, so a method that
disappeared or changed arity compiles clean and fails when the class loads. This script resolves
both against the real classes and prints what does not match.

It reads the Fabric cell's compile classpath (versions/1.20.1-fabric/build/compile-classpath.txt,
written by the writeCompileClasspath task), so the answer is what that cell actually links against.

Usage:
    python scripts/port/check-legacy-mixins.py            # whole legacy tree
    python scripts/port/check-legacy-mixins.py --verbose  # also list what resolved

Exit code: 0 all resolved, 1 something did not, 2 bad invocation.
"""
import argparse
import os
import re
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.abspath(os.path.join(HERE, "..", ".."))

ANNOTATIONS = ("Inject", "Redirect", "ModifyExpressionValue", "ModifyVariable", "ModifyArg",
               "ModifyArgs", "WrapOperation", "WrapWithCondition")

IMPORT = re.compile(r"^import\s+(?:static\s+)?([\w.]+);", re.MULTILINE)
MIXIN = re.compile(r"@Mixin\s*\(([^)]*)\)", re.DOTALL)
CLASS_REF = re.compile(r"([\w.]+)\.class")
METHOD_ATTR = re.compile(r'\bmethod\s*=\s*(\{[^}]*\}|"[^"]*")')
TARGET_ATTR = re.compile(r'\btarget\s*=\s*"([^"]+)"')
ACCESSOR = re.compile(r'@(Accessor|Invoker)\s*\(\s*"([^"]+)"')
MEMBER_REF = re.compile(r"L([\w/$]+);([\w$<>]+)(\([^)]*\)\S+)")

# The handler declared right after an @Inject block. Its parameters mirror the target method's,
# plus an optional CallbackInfo, so comparing arity catches a target that lost an argument.
HANDLER_AFTER = re.compile(
    r"@Inject\s*\((?:[^()]|\([^()]*\))*\)\s*(?:@[\w.]+(?:\([^()]*\))?\s*)*"
    r"(?:private|protected|public)\s+[\w.<>\[\]]+\s+[\w$]+\s*\(([^)]*)\)", re.DOTALL)
INJECT_BLOCK = re.compile(r"@Inject\s*\(((?:[^()]|\([^()]*\))*)\)", re.DOTALL)

_JAVAP_CACHE = {}

EXTENDS = re.compile(r"^.*\bextends\s+([\w.$]+).*$", re.MULTILINE)


def join_concatenations(text):
    """Collapse `"a" + "b"` into `"ab"` so a descriptor split across lines is one literal."""
    pattern = re.compile(r'"((?:[^"\\]|\\.)*)"\s*\+\s*"((?:[^"\\]|\\.)*)"')
    while True:
        text, count = pattern.subn(r'"\1\2"', text)
        if count == 0:
            return text


def javap_once(classpaths, args):
    """Run javap against the first classpath that can resolve the class."""
    for classpath in classpaths:
        try:
            out = subprocess.run(["javap", "-cp", classpath] + args,
                                 capture_output=True, text=True, encoding="utf-8",
                                 errors="replace", timeout=120).stdout
        except (OSError, subprocess.SubprocessError):
            continue
        if "Error:" not in out and out.strip():
            return out
    return ""


def superclass_of(classpaths, internal_name):
    out = javap_once(classpaths, [internal_name.replace("/", ".")])
    match = EXTENDS.search(out)
    return match.group(1).replace(".", "/") if match else None


def javap_members(classpaths, internal_name):
    """(methods, fields) of a class, as sets of (name, descriptor) and names.

    Inherited members are included: a mixin resolves `isSprinting` on a Player even though the
    declaration lives on Entity, so the walk follows superclasses.
    """
    if internal_name in _JAVAP_CACHE:
        return _JAVAP_CACHE[internal_name]
    out = javap_once(classpaths, ["-s", "-p", internal_name.replace("/", ".")])
    methods = set()
    fields = set()
    pending = None
    for line in out.splitlines():
        stripped = line.strip()
        if stripped.startswith("descriptor:"):
            descriptor = stripped.split(":", 1)[1].strip()
            if pending is not None:
                name, kind = pending
                if kind == "method":
                    methods.add((name, descriptor))
                else:
                    fields.add(name)
            pending = None
            continue
        if stripped.endswith(");") or stripped.endswith(")"):
            head = stripped[: stripped.rindex("(")]
            name = head.split()[-1].split(".")[-1]
            pending = (name, "method")
        elif stripped.endswith(";") and "(" not in stripped:
            head = stripped.rstrip(";")
            name = head.split()[-1].split(".")[-1]
            pending = (name, "field")
        else:
            pending = None
    parent = superclass_of(classpaths, internal_name)
    if parent and parent != "java/lang/Object" and parent not in _JAVAP_CACHE:
        inherited_methods, inherited_fields = javap_members(classpaths, parent)
        methods |= inherited_methods
        fields |= inherited_fields
    _JAVAP_CACHE[internal_name] = (methods, fields)
    return methods, fields


def imports_of(text):
    table = {}
    for line in IMPORT.findall(text):
        table[line.rsplit(".", 1)[-1]] = line
    return table


def resolve_class(simple, imports, package):
    if simple in imports:
        return imports[simple].replace(".", "/")
    if simple in ("MinecraftServer",):
        return "net/minecraft/server/MinecraftServer"
    # Same-package fallback: mixins often target a class imported by its simple name only.
    return simple.replace(".", "/")


def check_method(classpaths, owner, spec):
    """`name` or `name(desc)` against one class. Returns None when it resolves."""
    if "(" in spec:
        name, descriptor = spec.split("(", 1)
        descriptor = "(" + descriptor
        methods, _ = javap_members(classpaths, owner)
        if (name, descriptor) in methods:
            return None
        near = sorted({d for (n, d) in methods if n == name})
        if near:
            return "no %s%s, but the class has %s" % (name, descriptor,
                                                      ", ".join(name + d for d in near))
        return "no method named %s" % name
    methods, _ = javap_members(classpaths, owner)
    if any(n == spec for (n, _) in methods):
        return None
    return "no method named %s" % spec


def check_member(classpaths, owner, name, descriptor):
    methods, fields = javap_members(classpaths, owner)
    if descriptor:
        if (name, descriptor) in methods:
            return None
        near = sorted({d for (n, d) in methods if n == name})
        if near:
            return "no %s%s, but the class has %s" % (name, descriptor,
                                                      ", ".join(name + d for d in near))
        return "no member %s%s on %s" % (name, descriptor, owner)
    if name in fields or any(n == name for (n, _) in methods):
        return None
    return "no field or method named %s on %s" % (name, owner)


def descriptor_params(descriptor):
    """How many parameters a JVM method descriptor declares."""
    inner = descriptor[1:descriptor.rindex(")")]
    count = 0
    i = 0
    while i < len(inner):
        if inner[i] == "[":
            i += 1
            continue
        if inner[i] == "L":
            i = inner.index(";", i) + 1
        else:
            i += 1
        count += 1
    return count


def handler_arity(params):
    """Parameter count of a handler, without the trailing CallbackInfo."""
    params = params.strip()
    if not params:
        return 0
    parts = [p.strip() for p in params.split(",")]
    if parts and ("CallbackInfo" in parts[-1]):
        parts = parts[:-1]
    return len(parts)


def check_inject_arity(classpaths, owners, text, path, problems):
    """Every @Inject handler must match one overload's parameter count."""
    for block_match in INJECT_BLOCK.finditer(text):
        block = block_match.group(1)
        match = re.search(r'\bmethod\s*=\s*(\{[^}]*\}|"[^"]*")', block)
        if not match:
            continue
        handler = re.search(r'(?:private|protected|public)\s+[\w.<>\[\]]+\s+[\w$]+\s*\(([^)]*)\)',
                            text[block_match.end():])
        if not handler:
            continue
        arity = handler_arity(handler.group(1))
        for spec in re.findall(r'"([^"]+)"', match.group(1)):
            if "(" in spec:
                continue  # an explicit descriptor is already checked against the member table
            counts = set()
            for owner in owners:
                methods, _ = javap_members(classpaths, owner)
                counts |= {descriptor_params(d) for (n, d) in methods
                           if n == spec and d.startswith("(")}
            if not counts:
                continue  # a missing method is reported by the name check
            if arity not in counts:
                problems.append((path, "@Inject(\"%s\") 处理方法的参数个数是 %d，"
                                       "目标只有 %s 个参数的重载"
                                 % (spec, arity, "/".join(str(c) for c in sorted(counts)))))
                continue
            returns = set()
            for owner in owners:
                methods, _ = javap_members(classpaths, owner)
                returns |= {d[d.rindex(")") + 1:] for (n, d) in methods if n == spec}
            last_param = handler.group(1).rsplit(",", 1)[-1]
            wants_returnable = "CallbackInfoReturnable" in last_param
            if returns and "V" not in returns and not wants_returnable:
                problems.append((path, "@Inject(\"%s\") 目标返回 %s，处理方法要用 "
                                       "CallbackInfoReturnable" % (spec, "/".join(sorted(returns)))))
            if returns == {"V"} and wants_returnable:
                problems.append((path, "@Inject(\"%s\") 目标返回 void，处理方法不该用 "
                                       "CallbackInfoReturnable" % spec))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--src", default=os.path.join(REPO, "legacy", "1.20.1", "src"))
    parser.add_argument("--classpath", action="append", default=None,
                        help="compile-classpath.txt; repeat for both cells, since a loader-only "
                             "target (ForgeHooksClient, ClientHooks) exists in one and not the other")
    parser.add_argument("--verbose", action="store_true")
    args = parser.parse_args()

    default_cells = ("1.20.1-fabric", "1.20.1-forge")
    files = args.classpath or [os.path.join(REPO, "legacy", "1.20.1", "versions", cell, "build",
                                            "compile-classpath.txt") for cell in default_cells]
    parts = []
    for path in files:
        if not os.path.isfile(path):
            print("缺少编译类路径 %s：先跑该格的 writeCompileClasspath" % path)
            return 2
        with open(path, encoding="utf-8") as handle:
            text = handle.read().strip()
        if text:
            parts.append(text)
    if not parts:
        print("编译类路径是空的")
        return 2
    classpaths = parts

    problems = []
    checked = 0
    for root, _, names in os.walk(args.src):
        for name in names:
            if not name.endswith(".java"):
                continue
            path = os.path.join(root, name)
            with open(path, encoding="utf-8") as handle:
                text = handle.read()
            if "@Mixin(" not in text:
                continue
            text = join_concatenations(text)
            imports = imports_of(text)
            package = re.search(r"^package\s+([\w.]+);", text, re.MULTILINE)
            package = package.group(1).replace(".", "/") if package else ""
            mixins = MIXIN.findall(text)
            owners = []
            for block in mixins:
                for ref in CLASS_REF.findall(block):
                    owners.append(resolve_class(ref.split(".")[-1], imports, package))
            if not owners:
                continue
            owner = owners[0]

            for spec_block in METHOD_ATTR.findall(text):
                for spec in re.findall(r'"([^"]+)"', spec_block):
                    checked += 1
                    for target_owner in owners:
                        error = check_method(classpaths, target_owner, spec)
                        if error is None:
                            break
                    else:
                        problems.append((path, "method = \"%s\" on %s: %s"
                                         % (spec, owner, error)))

            for ref in TARGET_ATTR.findall(text):
                match = MEMBER_REF.search(ref)
                if not match:
                    continue
                checked += 1
                member_owner, member_name, descriptor = match.groups()
                error = check_member(classpaths, member_owner, member_name, descriptor)
                if error:
                    problems.append((path, "@At target %s: %s" % (ref, error)))

            check_inject_arity(classpaths, owners, text, path, problems)

            for kind, member in ACCESSOR.findall(text):
                checked += 1
                error = check_member(classpaths, owner, member, None)
                if error:
                    problems.append((path, "@%s(\"%s\"): %s" % (kind, member, error)))

            # An @Invoker declares the target's parameters, so arity has to match too.
            for match in re.finditer(r'@Invoker\s*\(\s*"([^"]+)"\s*\)', text):
                handler = re.search(r'[\w.<>\[\]]+\s+[\w$]+\s*\(([^)]*)\)',
                                    text[match.end():])
                if not handler:
                    continue
                checked += 1
                arity = handler_arity(handler.group(1))
                counts = set()
                for target_owner in owners:
                    methods, _ = javap_members(classpaths, target_owner)
                    counts |= {descriptor_params(d) for (n, d) in methods
                               if n == match.group(1) and d.startswith("(")}
                if counts and arity not in counts:
                    problems.append((path, "@Invoker(\"%s\") 参数个数是 %d，目标只有 %s 个"
                                     % (match.group(1), arity,
                                        "/".join(str(c) for c in sorted(counts)))))

    for path, message in problems:
        print("%s\n    %s" % (os.path.relpath(path, REPO), message))
    print("\n[legacy mixins] %d 个目标，%d 个对不上" % (checked, len(problems)))
    return 0 if not problems else 1


if __name__ == "__main__":
    sys.exit(main())
