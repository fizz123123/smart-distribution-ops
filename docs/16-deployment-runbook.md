# 部署手冊

> 文件版本：v1.0  
> 建立日期：2026-12-18  
> 最後更新：2026-12-19  
> 文件定位：把 [13-system-architecture.md](13-system-architecture.md) 的 AWS 部署架構寫成可以照著操作的步驟，涵蓋第一次建置、匯入 demo 資料、更新版本、更換展示週與收掉環境。

---

## 1. 環境一覽

| 項目 | 值 |
| --- | --- |
| Region | 東京 `ap-northeast-1`（CloudFront 的憑證例外，在 `us-east-1`） |
| 網域 | `smartdist-ops.com`（Route 53 註冊，Hosted zone 同名） |
| 前端網址 | `https://app.smartdist-ops.com` → CloudFront → S3 `smartdist-ops-web` |
| API 網址 | `https://api.smartdist-ops.com/api/v1` → ALB → Elastic Beanstalk |
| 後端 | EB 應用程式 `smartdist-ops`、環境 `smartdist-ops-prod`、Java SE（Corretto 21，Amazon Linux 2023）、`t3.small` 一台 |
| 資料庫 | RDS MySQL 8.4 `smart-distribution-db`、`db.t4g.micro`、資料庫 `smart_distribution` |
| 正式文件 | S3 `smartdist-ops-documents`（PO／DO PDF，D-105） |
| 機密 | Secrets Manager `smartdist-ops/prod`（JSON，EB 開機時注入環境變數） |
| 安全群組 | `smart-distribution-app-sg`（EB 執行個體）、`smart-distribution-rds-sg`（RDS） |

本文件用 `<ACCOUNT_ID>`、`<RDS_ENDPOINT>` 這類角括號表示建立後才知道的值，建好後回填到這一節。

## 2. 事前準備

- 本機安裝 AWS CLI v2（2.32 以上），用主控台的登入身分建立設定檔，Region 填 `ap-northeast-1`：

  ```bash
  aws login --profile smartdist   #會開瀏覽器登入；default 已經有存取金鑰時要指定新的設定檔名稱
  export AWS_PROFILE=smartdist    #只對目前這個終端機視窗有效
  aws sts get-caller-identity     #Account 是 165108034360 就成功
  ```

- 帳號已升級為付費方案（免費方案不能用 Route 53 註冊網域），並在 Billing → Budgets 設好每月預算提醒。整套環境每月約 US$65～75，提醒設 US$80。
- 本機能執行 `./mvnw verify` 與前端的 `npm run build`。
- 已用要展示的週數重建 demo 資料並匯出快照（`backend/demo-snapshot/`，見第 11 節）。

## 3. 網域與憑證

1. Route 53 註冊 `smartdist-ops.com`，點完 ICANN 的 Email 驗證信（15 天內沒點，網域會被暫停）。
2. ACM 申請兩張公開憑證，都選 DNS validation，建好後在憑證頁按 **Create records in Route 53**：
   - 東京：`api.smartdist-ops.com`，給 ALB 用。
   - `us-east-1`：`app.smartdist-ops.com`，CloudFront 只能用這個 Region 的憑證。
3. 兩張都變成 Issued 再往下做。

## 4. 安全群組

EC2 → Security Groups → Create security group，VPC 選 Default VPC：

| 名稱 | 入站規則 | 用途 |
| --- | --- | --- |
| `smart-distribution-app-sg` | 不加 | 掛在 EB 執行個體上，讓 RDS 可以指定「只有後端能連」；ALB 到執行個體的規則由 EB 自己建立的安全群組負責 |
| `smart-distribution-rds-sg` | MySQL/Aurora 3306，來源選 `smart-distribution-app-sg` | RDS 只接受後端連線 |

`smart-distribution-rds-sg` 也可以在建立 RDS 時順便建立，但它會自動加一條「只允許你目前 IP 連 3306」的規則。這條規則的來源是 IP，不能直接改成安全群組：要先刪掉，再新增一條來源為 `smart-distribution-app-sg` 的規則。

## 5. RDS

RDS → Create database（Standard create）：

| 設定 | 值 |
| --- | --- |
| Engine | MySQL 8.4 最新的小版本 |
| Template | Free tier；沒有就選 Dev/Test |
| 部署方式 | Single-AZ |
| DB instance identifier | `smart-distribution-db` |
| Master username | `smartops_admin` |
| Credentials management | Self managed，自訂強密碼 |
| Instance class | 選「爆量類別（包括 t 類別）」再選 `db.t4g.micro`（預設的 `db.m7g.large` 貴十幾倍） |
| Storage | gp3 20 GiB，關閉 storage autoscaling |
| Compute resource | Don't connect to an EC2 compute resource |
| VPC／Public access | Default VPC／No |
| VPC security group | 選既有的 `smart-distribution-rds-sg`，移除 default |
| Initial database name | `smart_distribution` |
| Backup retention | 1 day |
| Database Insights | 標準（免費） |
| Enhanced Monitoring | 不勾（另外計費） |
| 日誌匯出 | 全部不勾 |
| 自動次要版本升級 | 不勾，避免展示當天自動重開 |
| Deletion protection | 不勾 |

建立頁面最下方的預估月費應該約 US$21（執行個體加 20 GiB 儲存）。

- 密碼選 Self managed：交給 Secrets Manager 管理會每 7 天自動輪換，而 EB 只在開機時讀一次 secret，輪換後就連不上資料庫。
- 建好後記下 Endpoint，填回第 1 節的 `<RDS_ENDPOINT>`。

## 6. S3

兩個 bucket 都建在東京，保持 **Block all public access**，其他用預設值：

- `smartdist-ops-web`：前端靜態檔，只讓 CloudFront 透過 OAC 讀取（第 10 節）。
- `smartdist-ops-documents`：PO／DO PDF，只讓後端的執行個體角色讀寫。

## 7. Secrets Manager

Secrets Manager → Store a new secret → Other type of secret，名稱 `smartdist-ops/prod`，加入這些 key：

| Key | 值 |
| --- | --- |
| `SPRING_DATASOURCE_USERNAME` | `smartops_admin` |
| `SPRING_DATASOURCE_PASSWORD` | 第 5 節設定的 RDS 密碼 |
| `JWT_SECRET` | 本機執行 `openssl rand -base64 32` 產生，和本機開發用的不同 |
| `OPENAI_API_KEY` | OpenAI API Key |
| `MAIL_APP_PASSWORD` | Gmail 應用程式密碼 |

不開啟自動輪換。建好後記下 secret 的完整 ARN（結尾有 6 個隨機字元）。

## 8. IAM 執行個體角色

IAM → Roles → Create role，Trusted entity 選 AWS service → EC2，名稱 `smartdist-ops-ec2-role`：

1. 加入 AWS 管理的 policy：
   - `AWSElasticBeanstalkWebTier`：上傳 log 到 CloudWatch 等 EB 基本權限。
   - `AmazonSSMManagedInstanceCore`：用 Session Manager 連進執行個體匯入資料，不用開 SSH。
2. 再加一個 inline policy `smartdist-ops-app`：

```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Sid": "DocumentBucket",
      "Effect": "Allow",
      "Action": ["s3:GetObject", "s3:PutObject"],
      "Resource": "arn:aws:s3:::smartdist-ops-documents/*"
    },
    {
      "Sid": "ProdSecret",
      "Effect": "Allow",
      "Action": "secretsmanager:GetSecretValue",
      "Resource": "arn:aws:secretsmanager:ap-northeast-1:<ACCOUNT_ID>:secret:smartdist-ops/prod-*"
    }
  ]
}
```

## 9. Elastic Beanstalk

### 9.1 打包

在 `backend` 目錄：

```bash
./mvnw verify
scripts/eb-bundle.sh   #產生 target/smart-distribution-api-<commit>.zip
```

zip 裡有 `app.jar`、`Procfile`、`.ebextensions/`（ALB 閒置逾時 120 秒、健康檢查路徑、執行個體 1 台、CloudWatch Logs）與 `.platform/`（nginx 逾時 130 秒）。

### 9.2 建立環境

Elastic Beanstalk → Create application。新版主控台是一頁式表單，分成多個區塊，下表依區塊列出：

| 步驟 | 設定 |
| --- | --- |
| Environment tier | Web server environment |
| Application／Environment name | `smartdist-ops`／`smartdist-ops-prod` |
| Platform | Java，Corretto 21 running on 64bit Amazon Linux 2023，最新版本 |
| Application code | Upload your code，選 9.1 的 zip |
| Presets | Custom configuration |
| Service role | Create and use new service role |
| EC2 instance profile | `smartdist-ops-ec2-role` |
| VPC／執行個體子網路 | Default VPC／三個子網全選 |
| 執行個體公有 IP 位址 | 已啟用：沒有 NAT，沒有公有 IP 就連不到 OpenAI、Gmail、Secrets Manager 與 Session Manager |
| Database | 不加（RDS 獨立建立） |
| EC2 security groups | 只勾 `smart-distribution-app-sg`（不要勾 default 與 rds-sg） |
| Capacity | Load balanced，Min 1、Max 1，Instance type `t3.small` |
| Load balancer | Application load balancer、專用、Public；負載平衡器子網路三個全選；存取日誌不存 |
| Listeners | 新增 443 HTTPS，憑證選 `api.smartdist-ops.com`；停用 80 |
| 程序 default | 連接埠維持 80（ALB → nginx）；健康檢查路徑改成 `/actuator/health/liveness` |
| Health reporting | Enhanced，監控間隔 5 分鐘 |
| 部署政策 | 一次全部 |
| 受管平台更新 | 不勾，避免展示當天自動更新 |
| CloudWatch Logs | 啟用串流、保留 7 天、終止環境後保留 |

- 健康檢查路徑在 `.ebextensions` 也有設，但主控台的值優先，所以兩邊都要設；留預設的 `/` 會拿到 401，環境一直顯示異常。
- 找不到容量設定時，建好後到 組態 → 容量，把執行個體類型改成只有 `t3.small`（預設可能開出 1 GB 的 `t3.micro`）。
- 接聽程式 80 在建立時停不掉的話，建好後到 組態 → 執行個體流量和擴展 再停用。

**一般環境變數（Environment properties）：**

| 名稱 | 值 |
| --- | --- |
| `SPRING_PROFILES_ACTIVE` | `prod` |
| `SPRING_DATASOURCE_URL` | `jdbc:mysql://<RDS_ENDPOINT>:3306/smart_distribution` |
| `CORS_ALLOWED_ORIGINS` | `https://app.smartdist-ops.com` |
| `APP_FRONTEND_BASE_URL` | `https://app.smartdist-ops.com` |
| `APP_DOCUMENT_S3_BUCKET` | `smartdist-ops-documents` |
| `APP_DOCUMENT_S3_REGION` | `ap-northeast-1` |
| `MAIL_USERNAME` | 寄信用的 Gmail 帳號 |
| `SPRING_JPA_HIBERNATE_DDL_AUTO` | `update`（**只在第一次建立時加**，見下方說明） |

**機密環境變數：** 環境屬性的「來源」欄選 Secrets Manager，第 7 節的五個 key 各加一筆，名稱同 key，值是 `<secret 的完整 ARN>:<key>`，例如 `arn:aws:secretsmanager:ap-northeast-1:<ACCOUNT_ID>:secret:smartdist-ops/prod-AbCdEf:JWT_SECRET`。

**為什麼第一次要暫時用 `update`：** 正式環境平常用 `validate`，資料表不存在時應用程式會啟動失敗。但匯入資料要從 EB 的執行個體連進 RDS，所以第一次先用 `update` 讓應用程式建表並啟動，匯入快照後（第 11 節）再拿掉這個變數。

建立完成後，環境的 Health 應該是 Ok，`/actuator/health/liveness` 回 `{"status":"UP"}`。

## 10. 前端與 CloudFront

### 10.1 建置與上傳

在 `frontend` 目錄：

```bash
VITE_API_BASE_URL=https://api.smartdist-ops.com/api/v1 npm run build
#含雜湊檔名的資源長快取；index.html 不快取，新版上線才會立即生效
aws s3 sync dist/ s3://smartdist-ops-web/ --delete --exclude index.html \
  --cache-control "public,max-age=31536000,immutable"
aws s3 cp dist/index.html s3://smartdist-ops-web/index.html --cache-control "no-cache"
```

### 10.2 建立 distribution

CloudFront → 建立分發（精靈式）：

| 步驟 | 設定 |
| --- | --- |
| 選擇方案 | 按使用量付費（流量在免費額度內，實際約 US$0） |
| 入門 | 分發名稱 `smartdist-ops-web`、單一網站組態；Route 53 管理網域填 `app.smartdist-ops.com` |
| 指定原始伺服器 | Amazon S3，`smartdist-ops-web.s3.ap-northeast-1.amazonaws.com`（不是 website 端點）；勾選「允許私有 S3 儲存貯體存取 CloudFront」；原始伺服器與快取都用建議設定 |
| 啟用安全性 | 不啟用 WAF |
| 取得 TLS 憑證 | `app.smartdist-ops.com`（`us-east-1` 那張） |

建好後：

1. 一般 → 設定 → 編輯：預設根物件填 `index.html`，確認替代網域名稱與自訂 SSL 憑證都是 `app.smartdist-ops.com`。
2. 錯誤頁面新增兩筆：403 與 404 都改回 `/index.html`、狀態碼 200、TTL 0。前端用 History Mode，重新整理深層頁面時 S3 找不到該路徑，要交給 `index.html` 處理。
3. S3 → `smartdist-ops-web` → 許可 → 儲存貯體政策：確認精靈已經加上 `cloudfront.amazonaws.com` 的讀取權限。

## 11. DNS 與匯入資料

### 11.1 DNS

Route 53 → Hosted zone `smartdist-ops.com` → Create record，兩筆都是 A 紀錄、開啟 Alias：

- `app`：Alias to CloudFront distribution，選 10.2 建立的 distribution。CloudFront 精靈不會自動建立這筆，要手動加。
- `api`：Alias to Application and Classic Load Balancer，Region 東京，選 EB 環境的 ALB。

### 11.2 匯入 demo 資料

快照由本機以 `DEMO_SHIFT_WEEKS=<週數>` 重建後匯出（D-103）。在 repo 根目錄：

```bash
#SQL 先暫放到文件 bucket，執行個體角色讀得到
aws s3 cp backend/demo-snapshot/smart_distribution.sql \
  s3://smartdist-ops-documents/_import/smart_distribution.sql

#PDF 用相同的 key 上傳；--delete 讓 bucket 和快照完全一致
mkdir -p /tmp/demo-docs && tar -xzf backend/demo-snapshot/documents.tgz -C /tmp/demo-docs
aws s3 sync /tmp/demo-docs/storage/documents s3://smartdist-ops-documents/ --delete --exclude "_import/*"
```

EC2 → Instances → 選 EB 的執行個體 → Connect → Session Manager，在執行個體上：

```bash
sudo dnf install -y mariadb105
aws s3 cp s3://smartdist-ops-documents/_import/smart_distribution.sql /tmp/
#快照每張表都先 DROP 再建立，自動編號會回到匯出時的值
mysql -h <RDS_ENDPOINT> -u smartops_admin -p < /tmp/smart_distribution.sql
rm /tmp/smart_distribution.sql
```

回到**本機**刪掉暫放的 SQL（執行個體角色刻意沒有刪除權限，在執行個體上刪會被拒絕）：

```bash
aws s3 rm s3://smartdist-ops-documents/_import/smart_distribution.sql
```

最後到 EB 環境的 Configuration → Updates, monitoring, and logging，**刪掉 `SPRING_JPA_HIBERNATE_DDL_AUTO`** 並套用。環境重啟後改用 `validate`，Health 回到 Ok 才算完成。

## 12. 上線驗收

每次上線或換資料後都從頭走一次：

- [ ] `https://api.smartdist-ops.com/actuator/health/liveness` 回 200；EB 環境 Health 為 Ok
- [ ] `https://api.smartdist-ops.com/swagger-ui.html` 回 404
- [ ] 每個展示角色都能登入，瀏覽器主控台沒有 CORS 錯誤
- [ ] 儀表板數字和本機重建後看到的一致
- [ ] 在深層頁面（例如 SO 詳情）重新整理不會出現錯誤頁
- [ ] 建立並送審一張 SO，核准者收到通知信
- [ ] 產生並下載 PO、DO 的 PDF；作廢後下載的檔名有 `-voided`
- [ ] 忘記密碼信裡的連結指向 `https://app.smartdist-ops.com`
- [ ] 產生一份 AI 營運摘要，約 20 秒完成
- [ ] 營運助理問一題，沒有出現 504
- [ ] CloudWatch Logs 的應用程式 log 有 traceId，沒有 ERROR

## 13. 日常操作

### 13.1 更新後端

1. 本機 `./mvnw verify` 通過後執行 `scripts/eb-bundle.sh`。
2. EB 環境 → Upload and deploy，選新的 zip，版本標籤用 zip 檔名裡的 commit 編號。
3. 執行個體只有一台，部署期間 API 會中斷約一分鐘：**展示當天與前一晚不部署**。

### 13.2 更新前端

重跑 10.1，再清除 `index.html` 的快取：

```bash
aws cloudfront create-invalidation --distribution-id <DISTRIBUTION_ID> --paths /index.html
```

### 13.3 更換展示週

1. 本機清空資料庫，以新的 `DEMO_SHIFT_WEEKS` 重建 demo 資料，自我檢查全部通過後執行 `backend/scripts/demo-snapshot.sh`。資料的最後一天會落在展示週的前一個週五，太早重建會出現未來的日期。
2. 重做 11.2 的上傳與匯入（`SPRING_JPA_HIBERNATE_DDL_AUTO` 不用再加，資料表已經存在）。
3. 匯入後到 EB 環境 → Actions → Restart app server，再走一次第 12 節。

| 展示日 | `DEMO_SHIFT_WEEKS` | 資料期間 | 展示週 | 最早重建日 |
| --- | --- | --- | --- | --- |
| 12/22 | 2 | 2026-06-15～12-18 | 12/21～12/28 | 12/18 |
| 1/4 | 4 | 2026-06-29～2027-01-01 | 1/4～1/11 | 1/2 |

### 13.4 本機打不開網址

`dig +short app.smartdist-ops.com` 查得到 IP，但瀏覽器或 `curl` 說找不到主機：記錄建立前查詢過，Mac 快取了「網域不存在」的結果（最長 15 分鐘）。清除快取：

```bash
sudo dscacheutil -flushcache
sudo killall -HUP mDNSResponder
```

Chrome 另外到 `chrome://net-internals/#dns` 按 Clear host cache，或改用無痕視窗。

### 13.5 查看 log

CloudWatch → Log groups → `/aws/elasticbeanstalk/smartdist-ops-prod/var/log/web.stdout.log`。用 traceId 搜尋，可以找到同一個請求的所有 log。

## 14. 收掉環境

展示結束後依序刪除，避免持續計費：

1. EB：Terminate environment，再刪除 application。
2. RDS：Delete，需要留存時先建立最終快照。
3. CloudFront：先 Disable，狀態變成 Deployed 後再 Delete。
4. S3：清空並刪除兩個 bucket。
5. Secrets Manager：Delete secret（最少等待 7 天才真正刪除）。
6. Route 53：刪除 `app`、`api` 兩筆紀錄；網域到期前不續約即可。Hosted zone 留著每月約 US$0.5，不需要時一起刪除。
7. ACM 憑證與 IAM 角色不計費，可以保留或刪除。
