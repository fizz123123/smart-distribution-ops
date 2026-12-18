#!/usr/bin/env bash
#打包 Elastic Beanstalk 的部署檔：JAR、Procfile、.ebextensions、.platform 壓成一個 zip，上傳到 EB 主控台
#用法：先跑過 ./mvnw verify，再執行 backend/scripts/eb-bundle.sh；這裡跳過測試，只打包
#Procfile：JVM 記憶體上限依執行個體大小取 70%；時區用台北，和開發、測試時的環境相同
set -euo pipefail

cd "$(dirname "$0")/.."

./mvnw -q -DskipTests package

JAR=$(ls target/*.jar | head -1)
VERSION=$(git rev-parse --short HEAD)
#有還沒 commit 的修改時，在檔名標出來，避免部署的版本對不上 commit
if [[ -n "$(git status --porcelain)" ]]; then
  VERSION="$VERSION-dirty"
fi

BUNDLE_DIR=target/eb-bundle
OUTPUT=target/smart-distribution-api-$VERSION.zip

rm -rf "$BUNDLE_DIR" "$OUTPUT"
mkdir -p "$BUNDLE_DIR"
cp "$JAR" "$BUNDLE_DIR/app.jar"
cp -R deploy/eb/. "$BUNDLE_DIR/"
(cd "$BUNDLE_DIR" && zip -qr "../$(basename "$OUTPUT")" .)

echo "已產生 $OUTPUT"
