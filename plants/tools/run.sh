#!/bin/sh
# 確認用の絵を作る: plants/tools/run.sh [出力フォルダ]
set -e
cd "$(dirname "$0")/../.."
OUT=${1:-/home/claude/agent/tasks/W4/img}
CP=/tmp/core:/opt/apache-maven-3.9.11/lib/gson-2.13.1.jar
mkdir -p /tmp/W4/dump "$OUT"
javac -encoding utf-8 -cp $CP -d /tmp/W4 $(ls wall/src/main/java/amaguri/greatwall/wall/*.java | grep -v "WallBuilder\|WallSigns") plants/src/main/java/amaguri/greatwall/plants/PlantPlan.java plants/tools/PlantCheck.java plants/tools/PlantDump.java
java -cp /tmp/W4:$CP PlantDump /tmp/W4/dump
for n in jinshanling badaling laoniuwan shandan; do python3 -I plants/tools/render.py /tmp/W4/dump/$n.txt "$OUT/$n.png" 6; done
python3 -I plants/tools/render.py /tmp/W4/dump/trees.txt "$OUT/trees.png" 9
