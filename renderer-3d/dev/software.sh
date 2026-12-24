#!/bin/bash
# Runs a command on a virtual screen with software rendering, for machines without a GPU (needs xvfb and Mesa's llvmpipe), e.g.
#   SIZE=1000x650 renderer-3d/dev/software.sh ./gradlew :renderer-3d:gameHarness "-Pharness.args=--data-dir=... --out=..."
# Frame times say nothing about real hardware. Several can run at once, but slow each other down.
set -u
export LIBGL_ALWAYS_SOFTWARE=1
exec xvfb-run -a -s "-screen 0 ${SIZE:-1600x900}x24 +extension GLX" "$@"
