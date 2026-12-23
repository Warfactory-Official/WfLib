#!/bin/sh
# Hardware.java -> GemRender, Boxy (sibling checkouts). --check: exit 1 on drift.
set -eu
cd "$(dirname "$0")/../.."
src=WF-Ballistics/src/main/java/com/wf/wflib/core/api/Hardware.java
rc=0
for t in GemRender:com.wf.gemrender Boxy:com.golem.boxy; do
    pkg=${t#*:}
    dst=${t%%:*}/src/main/java/$(echo "$pkg" | tr . /)/Hardware.java
    if [ "${1:-}" = --check ]; then
        sed "1s/.*/package $pkg;/" "$src" | cmp - "$dst" || rc=1
    else
        sed "1s/.*/package $pkg;/" "$src" > "$dst"
    fi
done
exit $rc
