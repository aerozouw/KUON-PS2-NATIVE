#!/bin/bash
# EXPERIMENTAL: the gate scene on PC as the phone's build has it. gate.sh UNTIL FRAMES_FROM [more options]; environment passes through
cd "$(dirname "$0")/.."; U=$1; A=$2; shift 2
(powershell -NoProfile -ExecutionPolicy Bypass -File scripts/memwatch.ps1 games/kuon/build/mem-gate.txt games/kuon/build/run.log >/dev/null 2>&1 &)
KUON_IOP_MODULES=${KUON_IOP_MODULES:-0} PS2HOST_GPU_COUNT=1 PS2HOST_GPU_DEFER_PASSES=1 PS2HOST_TEXTURE_BUDGET_MB=256 bash scripts/runtest.sh 170 --virtual-time --fast-disc --gpu --until-frame $U --frames-every 20 --frames-from $A --frames-limit 40 --press start@900 --press start@1150 --press start@1300 --press cross@1600 --press cross@1750 --press cross@1900 --press cross@2150 --press cross@2300 --press cross@2450 "$@" > games/kuon/build/iop-gate.txt 2>&1
