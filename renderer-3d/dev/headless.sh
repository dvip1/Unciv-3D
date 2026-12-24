#!/bin/bash
# Runs a command in its own invisible desktop session, e.g.
#   SIZE=2560x1440 renderer-3d/dev/headless.sh ./gradlew :renderer-3d:gameHarness "-Pharness.args=--data-dir=... --out=..."
# Uses the real GPU, so concurrent runs wait for each other. Ends together with the command, and returns its exit code.
set -u
exec 9> "${XDG_RUNTIME_DIR:-/tmp}/unciv-headless.lock"
flock 9
status=$(mktemp)
trap 'rm -f "$status"' EXIT
export HEADLESS_STATUS=$status
dbus-run-session -- mutter --headless --wayland --wayland-display="headless-$$" --virtual-monitor "${SIZE:-1920x1080}" -- \
    bash -c '"$@"; echo $? > "$HEADLESS_STATUS"' run "$@" 9>&- 2> >(grep -vE "mutter|dbus-daemon|libmutter|GLib" >&2)
exit "$(cat "$status")"
