#!/bin/bash
# EXPERIMENTAL: the first room, driven by script. play3.sh NAME UNTIL SECONDS [more options]
bash "$(dirname "$0")/play.sh" "$@" --press start@7250 --press cross@7350 --frame-times 100
