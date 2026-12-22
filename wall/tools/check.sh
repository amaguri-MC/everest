#!/bin/bash
# 使い方: check.sh <core のクラスと gw_data のある所> <出力先> WallCheck | WallView <絵の出力先> 名前:種類:s ... | Dump <s>...
# WallBuilder / WallSigns は Minecraft が要るので外す
D=$(cd "$(dirname "$0")/.." && pwd); CP=$1:/opt/apache-maven-3.9.11/lib/gson-2.13.1.jar; O=$2; shift 2
mkdir -p "$O" && javac -encoding UTF-8 -d "$O" -cp "$CP" $(ls "$D"/src/main/java/amaguri/greatwall/wall/*.java | grep -vE "WallBuilder|WallSigns") "$D"/tools/*.java &&
java -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 -Xmx5g -cp "$O:$CP" "$@"
