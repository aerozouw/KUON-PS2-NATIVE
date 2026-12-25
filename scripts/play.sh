#!/bin/bash
# EXPERIMENTAL: gameplay's speed on PC, set as on the phone. play.sh NAME UNTIL SECONDS [more options]
cd "$(dirname "$0")/.."; N=$1; U=$2; T=$3; shift 3
PS2HOST_GPU_COUNT=1 PS2HOST_GPU_DEFER_PASSES=1 PS2HOST_TEXTURE_BUDGET_MB=256 bash scripts/runtest.sh $T --virtual-time --fast-disc --gpu --until-frame $U --frames-every 100 --frames-from 7100 --frames-limit 12 --press start@900 --press start@1150 --press start@1300 --press cross@1600 --press cross@1750 --press cross@1900 --press cross@2150 --press cross@2300 --press cross@2450 --press start@6300 --press cross@6600 "$@" > games/kuon/build/play-$N.txt 2>&1
cp games/kuon/build/port/report.txt games/kuon/build/play-$N.report.txt
