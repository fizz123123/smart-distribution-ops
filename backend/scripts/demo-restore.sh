#!/usr/bin/env bash
#用快照還原 demo 資料：資料庫與 PDF 都回到匯出時的狀態（D-103）
#用法：先停掉後端，再執行 backend/scripts/demo-restore.sh
set -euo pipefail

cd "$(dirname "$0")/.."
SNAPSHOT_DIR=demo-snapshot

if [[ ! -f "$SNAPSHOT_DIR/smart_distribution.sql" || ! -f "$SNAPSHOT_DIR/documents.tgz" ]]; then
  echo "找不到快照，請先執行 scripts/demo-snapshot.sh" >&2
  exit 1
fi

docker compose up -d --wait mysql

#先刪掉資料庫再匯入：自動編號會回到匯出時的值，單號才不會跑掉
docker compose exec -T mysql sh -c \
  'exec mysql -uroot -p"$MYSQL_ROOT_PASSWORD" -e "DROP DATABASE IF EXISTS smart_distribution"'
docker compose exec -T mysql sh -c 'exec mysql -uroot -p"$MYSQL_ROOT_PASSWORD"' \
  < "$SNAPSHOT_DIR/smart_distribution.sql"

rm -rf storage/documents
tar -xzf "$SNAPSHOT_DIR/documents.tgz"

echo "已還原 demo 資料，可以啟動後端"
