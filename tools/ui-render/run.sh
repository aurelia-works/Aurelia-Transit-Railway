#!/bin/sh
# Usage: run.sh <ATR checkout> <git ref> <master|pr|v1> <out dir>
# Compiles that ref's ATR ui classes against the stubs, then the harness for that version, and writes screen.png and sheet.png.
set -e
here=$(cd "$(dirname "$0")" && pwd); repo=$1; ref=$2; kind=$3; out=$4; work=$(mktemp -d)
mkdir -p "$work/src/org/mtr/aurelia/client/ui" "$work/src/org/mtr/atr/compat" "$out"
for f in AureliaChrome AureliaTokens AureliaPalette AureliaFrameScreen AureliaPrimaryButton; do
	git -C "$repo" show "$ref:fabric/src/main/java/org/mtr/aurelia/client/ui/$f.java" > "$work/src/org/mtr/aurelia/client/ui/$f.java" 2>/dev/null || rm "$work/src/org/mtr/aurelia/client/ui/$f.java"
done
git -C "$repo" show "$ref:fabric/src/mc1.20.1/java/org/mtr/atr/compat/CompatBackgroundScreen.java" > "$work/src/org/mtr/atr/compat/CompatBackgroundScreen.java" 2>/dev/null || rm "$work/src/org/mtr/atr/compat/CompatBackgroundScreen.java"
javac -nowarn -d "$work/ui" $(find "$here/stubs" "$work/src" -name '*.java')
javac -nowarn -cp "$work/ui" -d "$work/h" "$here/h/Common.java" "$here/h/Layout.java" "$here/h/Sheet.java" "$here/h/$kind/Render.java"
java -Djava.awt.headless=true -cp "$work/ui:$work/h" Render "$out"
