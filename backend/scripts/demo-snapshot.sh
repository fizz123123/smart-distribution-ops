#!/usr/bin/env bash
#匯出 demo 資料的快照：資料庫與 PDF（D-103）
#用法：在 repo 任何位置執行 backend/scripts/demo-snapshot.sh；後端可以開著
set -euo pipefail

cd "$(dirname "$0")/.."
SNAPSHOT_DIR=demo-snapshot
mkdir -p "$SNAPSHOT_DIR"

#密碼用容器裡的環境變數，不用另外輸入
docker compose up -d --wait mysql
docker compose exec -T mysql sh -c \
  'exec mysqldump -uroot -p"$MYSQL_ROOT_PASSWORD" --single-transaction --databases smart_distribution' \
  > "$SNAPSHOT_DIR/smart_distribution.sql"

#PO、DO 的 PDF 存在本機資料夾，不在資料庫裡，要一起備份
tar -czf "$SNAPSHOT_DIR/documents.tgz" storage/documents

echo "快照已匯出到 backend/$SNAPSHOT_DIR/"
