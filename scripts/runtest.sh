#!/bin/bash
# EXPERIMENTAL: one run with an empty memory card, saved frames and a summary. runtest.sh SECONDS [options]
cd "$(dirname "$0")/.."; T=$1; shift; F=games/kuon/build/port/frames; R=games/kuon/build/port/report.txt
rm -f $F/frame*
timeout $((T+25)) python -u kuon_port.py --game games/kuon run -- --timeout $T --memcard "$(cygpath -w $PWD/games/kuon/build/memcard)" --peek 0x00A33660 --frames "$(cygpath -w $PWD/$F)" "$@" > games/kuon/build/run.log 2>&1
grep -A9 "^stopped" $R | cut -c1-200; grep -A1 "memory at" $R; grep "^GS\|^time" $R | cut -c1-250
grep "lacks\|no host impl\|answered with zeros\|not impl" $R | cut -c1-130 | sort | uniq -c | sort -rn | head -30
md5sum $F/frame*.bmp 2>/dev/null | awk '{print $1}' | uniq -c | awk '{printf "%s:%s ",$1,substr($2,1,6)}'; echo
