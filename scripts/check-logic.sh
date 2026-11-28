#!/usr/bin/env bash
# Offline logic self-check: runs every check in scripts/checks/*Check.java.
set -u

# Usage: scripts/check-logic.sh. Exit codes: 0 pass, 1 failure, 2 incomplete environment.
# The checks run against compiled classes, so a build of the cells is required first.
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT" || exit 2

# Gradle writes the classpath with File.pathSeparator, so the separator follows the host OS.
case "$(uname -s)" in
    MINGW*|MSYS*|CYGWIN*) CP_SEP=';' ;;
    *) CP_SEP=':' ;;
esac

# On MSYS a shell variable holds /d/..., but the JVM reads a ;-separated list as one string and
# resolves none of the POSIX entries. Paths built here go through cygpath before joining.
to_win() {
    if command -v cygpath >/dev/null 2>&1; then cygpath -w "$1"; else printf '%s' "$1"; fi
}

# Rule logic needs one cell; mixin targets are checked on both, since the second loader patches
# vanilla call sites. It is NeoForge except on 1.20.1, which names it FORGE_CELL.
FABRIC_CELL="${FABRIC_CELL:-1.21.1-fabric}"
SECOND_CELL="${FORGE_CELL:-${NEOFORGE_CELL:-1.21.1-neoforge}}"
. "$ROOT/scripts/lib/cell.sh"
FABRIC_ROOT="$(pvpocket_gradle_root "$FABRIC_CELL")"
FABRIC_BUILD="$FABRIC_ROOT/versions/$FABRIC_CELL/build"

# The probes compile against the cell's class files, and no javac reads a class file newer than
# itself, so use the newest JDK: 1.21.1 cells emit level 21, 26.1 cells emit level 25.
find_jdk() {
    local candidate version best="" best_version=0
    # Read line by line: the paths contain spaces, so word splitting a $(...) would cut them up.
    while IFS= read -r candidate; do
        [ -n "$candidate" ] && [ -x "$candidate/bin/javac" ] || continue
        version="$("$candidate/bin/javac" -version 2>&1 \
            | sed -n 's/^javac \([0-9][0-9]*\).*/\1/p')"
        if [ -n "$version" ] && [ "$version" -ge 21 ] && [ "$version" -gt "$best_version" ]; then
            best="$candidate/bin"
            best_version="$version"
        fi
    done < <(printf '%s\n' "/c/Program Files/Java"/jdk-* "${JAVA_HOME:-}" \
            /usr/lib/jvm/java-2*-openjdk-amd64 2>/dev/null)
    [ -n "$best" ] && echo "$best"
}
JDK="$(find_jdk)" || { echo "[logic] 找不到 JDK 21 或更新（设 JAVA_HOME 或装到默认路径）" >&2; exit 2; }

if [ ! -f "$FABRIC_BUILD/classes/java/main/com/leipishu/pvpocket/rules/RuleDefinition.class" ]; then
    echo "[logic] 先编译主源码…"
    "$FABRIC_ROOT/gradlew" -p "$FABRIC_ROOT" ":$FABRIC_CELL:compileJava" -q || exit 2
fi

# The classpath is written by the per-cell writeCompileClasspath task, so both loaders share one
# code path instead of reading a Loom cache file.
classpath_file() {
    local cell="$1"
    local root out
    root="$(pvpocket_gradle_root "$cell")"
    out="$root/versions/$cell/build/compile-classpath.txt"
    "$root/gradlew" -p "$root" ":$cell:writeCompileClasspath" -q >/dev/null 2>&1
    if [ ! -f "$out" ]; then
        echo "[logic] 拿不到 $cell 的编译类路径（先跑一次 ./gradlew :$cell:compileJava）" >&2
        return 1
    fi
    echo "$out"
}

FABRIC_CP_FILE="$(classpath_file "$FABRIC_CELL")" || exit 2
FABRIC_CP="$(tr -d '\r\n' < "$FABRIC_CP_FILE")"

# LoadoutContentCheck reads en_us.json out of a real game jar, picked from that classpath.
MC_CLIENT="$(tr "$CP_SEP" '\n' < "$FABRIC_CP_FILE" | grep -iE 'minecraft-clientOnly-.*\.jar$' \
    | grep -v sources | head -1)"

GEN="$(pvpocket_source_base "$FABRIC_CELL")"
SECOND_GEN="$(pvpocket_source_base "$SECOND_CELL")"
OUT="$FABRIC_BUILD/logic-check"
rm -rf "$OUT"
mkdir -p "$OUT"

# The compile step needs MC as well: ItemKind signatures mention net.minecraft.item.Item.
CP="$(to_win "$FABRIC_BUILD/classes/java/main")${CP_SEP}$(to_win "$OUT")${CP_SEP}$FABRIC_CP"
SOURCES=$(ls "$ROOT"/scripts/checks/*Check.java 2>/dev/null)
if [ -z "$SOURCES" ]; then
    echo "[logic] scripts/checks/ 下没有 *Check.java" >&2
    exit 2
fi
# -proc:none skips annotation processing; the language flags keep javac messages ASCII.
# shellcheck disable=SC2086
"$JDK/javac" -J-Duser.language=en -J-Duser.country=US -proc:none -encoding UTF-8 \
    -classpath "$CP" -d "$OUT" $SOURCES || exit 2

FAILED=0
# An array, not ${VAR:+--mcjar "$VAR"}: the latter expands literal quotes into the argument.
MCJAR_ARGS=()
if [ -n "$MC_CLIENT" ]; then
    MCJAR_ARGS=(--mcjar "$MC_CLIENT")
fi
for source in $SOURCES; do
    CLASS="$(basename "$source" .java)"
    # Pass the game jar and source roots to every check; a check that does not know them ignores
    # them. stdout.encoding is separate from file.encoding since JDK 19.
    "$JDK/java" -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 \
        -classpath "$CP" "$CLASS" "${MCJAR_ARGS[@]}" \
        --src "$GEN/main/java" --src "$GEN/client/java" \
        --src "$GEN/fabric/java" --src "$GEN/client-fabric/java" || FAILED=1
done

# The second loader's mixin targets: the same @At target does not have to hold on both loaders. A
# missing build is skipped rather than failed, so a single-loader machine stays green.
SECOND_LOADER="$(pvpocket_loader "$SECOND_CELL")"
SECOND_CLIENT_LOADER="$(pvpocket_client_loader "$SECOND_CELL")"
if SECOND_CP_FILE="$(classpath_file "$SECOND_CELL")"; then
    SECOND_CP="$(tr -d '\r\n' < "$SECOND_CP_FILE")"
    echo "[logic] $SECOND_LOADER 的 mixin 目标（$SECOND_CELL）"
    "$JDK/java" -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 \
        -classpath "$(to_win "$OUT")${CP_SEP}$SECOND_CP" MixinTargetCheck \
        --src "$SECOND_GEN/main/java" --src "$SECOND_GEN/client/java" \
        --src "$SECOND_GEN/$SECOND_LOADER/java" \
        --src "$SECOND_GEN/$SECOND_CLIENT_LOADER/java" || FAILED=1
else
    echo "[logic] 跳过 $SECOND_LOADER 的 mixin 核对（先编译 $SECOND_CELL）"
fi

# Comment conventions. Pure text, no JDK needed, so it also runs on a machine that cannot build.
PYTHON_BIN="$(command -v python || command -v python3 || true)"
if [ -n "$PYTHON_BIN" ]; then
    echo "[logic] comment conventions"
    "$PYTHON_BIN" scripts/check-comments.py || FAILED=1
else
    echo "[logic] skipped comment conventions (no python)"
fi

exit $FAILED
