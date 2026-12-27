#!/bin/bash
# Double-click in Finder to build TowerCollector-dev.apk
cd "$(dirname "$0")"
bash ./build-apk.sh
echo
read -n 1 -s -r -p "Press any key to close..."
