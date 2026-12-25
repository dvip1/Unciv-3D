#!/bin/sh

JAR=/usr/share/NoCiv/NoCiv.jar

usage() {
    echo "NoCiv [--help | -h | --data-dir PATH | --log [FILE]]

Run the NoCiv game.

With '--help' or '-h', show this help info and exit.

With '--data-dir PATH', keep saves, settings and mods in PATH instead
of the default of '${XDG_DATA_HOME:-$HOME/.local/share}/NoCiv'.

With '--log', enable debug logging. Output goes to the terminal by
default, or to FILE if given.
"
}

fail() {
    echo "Error: $1" >&2
    usage >&2
    exit 1
}

DATA_DIR=""
LOG_FILE=""
ENABLE_LOG=false

while [ "$#" -gt 0 ]; do
    case "$1" in
        --help|-h)
            usage
            exit 0
            ;;
        --data-dir)
            [ -n "$2" ] || fail "'--data-dir' needs a path"
            DATA_DIR="$2"
            shift 2
            ;;
        --log)
            ENABLE_LOG=true
            shift
            case "$1" in
                --*|"") ;;
                *) LOG_FILE="$1"; shift ;;
            esac
            ;;
        *)
            fail "Unknown argument: $1"
            ;;
    esac
done

set -- -jar "$JAR"
if [ -n "$DATA_DIR" ]; then
    mkdir -p "$DATA_DIR" || fail "Could not create '$DATA_DIR'"
    set -- "$@" "--data-dir=$DATA_DIR"
fi
if [ "$ENABLE_LOG" = true ]; then set -- -ea "$@"; fi
if [ -n "$LOG_FILE" ]; then exec java "$@" > "$LOG_FILE" 2>&1; fi
exec java "$@"
