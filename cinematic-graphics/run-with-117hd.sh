#!/bin/sh
# Runs the released RuneLite client with Cinematic Graphics and a 117 HD build that announces its frames.
set -e
cd "$(dirname "$0")"

commit=13d6ef4ac5a64f2b6877e1d954d33f00d1ed1d13
patch=$PWD/117hd-scene-rendered.patch

if [ ! -d .117hd/.git ]; then
	git init -q .117hd
	git -C .117hd remote add origin https://github.com/117HD/RLHD.git
fi
if [ "$(git -C .117hd rev-parse -q --verify HEAD)" != "$commit" ]; then
	git -C .117hd fetch -q --depth 1 origin "$commit"
fi
git -C .117hd checkout -q -f "$commit"
git -C .117hd apply "$patch"

../gradlew -p .117hd jar
hdJar=$(ls "$PWD"/.117hd/build/libs/*.jar)
exec ../gradlew -p . "${1:-run}" -PhdJar="$hdJar"
