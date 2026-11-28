#!/usr/bin/env bash
# Maps a cell name to the Gradle root and source base that build it.

pvpocket_gradle_root() {
    # Two roots: the top one builds ten cells, legacy/1.20.1 builds the 1.20.1 pair on Gradle 8.
    case "$1" in
        1.20.1-*) printf '%s' "$ROOT/legacy/1.20.1" ;;
        *) printf '%s' "$ROOT" ;;
    esac
}

pvpocket_source_base() {
    # Modern cells compile a generated tree; 1.20.1 compiles its own tree in place.
    case "$1" in
        1.20.1-*) printf '%s' "$ROOT/legacy/1.20.1/src" ;;
        *) printf '%s' "$ROOT/versions/$1/gen-src" ;;
    esac
}

pvpocket_loader() {
    printf '%s' "${1##*-}"
}

pvpocket_client_loader() {
    printf 'client-%s' "${1##*-}"
}

pvpocket_gradlew() {
    # Asset downloads ignore the proxy that Maven honours and fail with "Failed to download", so
    # the scripts run Gradle with the proxy variables cleared. Dependencies are already cached.
    local root="$1"
    shift
    env -u http_proxy -u https_proxy -u HTTP_PROXY -u HTTPS_PROXY -u all_proxy -u ALL_PROXY \
        "$root/gradlew" -p "$root" "$@"
}
