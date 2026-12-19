# 系統架構

> 文件版本：v1.0  
> 建立日期：2026-10-05  
> 最後更新：2026-12-19  
> 文件定位：說明系統元件、部署方式、後端模組邊界、外部整合、安全責任與主要資料流，作為開發、部署及簡報架構圖的共同參考。

---

## 1. 架構目標與原則

- 前端、後端與資料儲存分開部署：CloudFront 提供前端 HTTPS，ALB 提供 API HTTPS。
- 後端採 Spring Boot 模組化單體，不拆分微服務。
- 程式碼先依業務領域分組，再於各領域內分為 Controller、DTO、Service、Entity 與 Repository。
- 核心交易使用同一個 MySQL 資料庫交易，避免為跨服務一致性增加額外複雜度。
- AI 只能接收後端限定的結構化資料或文字，不直接查詢資料庫，也不得繞過既有權限與業務服務。
- PDF、帳號密碼與 AI 金鑰不存入程式碼或 Git 版本庫。
- 展示環境以可部署、可操作及可追溯為優先，不導入不必要的分散式元件。

## 2. 技術與部署決策

| 範圍 | 採用方案 | 說明 |
| --- | --- | --- |
| 前端 | Vue 3、Vite | 建置後產生靜態 `dist` 檔案 |
| 前端部署 | 私有 S3＋CloudFront | S3 不公開，由 CloudFront Origin Access Control 讀取 |
| 後端 | Spring Boot、Spring Security、Spring AI | 提供 REST API、JWT 驗證、業務交易與 AI 整合 |
| 後端部署 | Elastic Beanstalk Java SE＋Application Load Balancer | 直接部署可執行 JAR；Load-balanced Environment 的執行個體數固定為 1 |
| 架構型態 | 模組化單體 | 單一部署單元、單一關聯式資料庫，程式內維持領域邊界 |
| 資料庫 | Amazon RDS for MySQL 8.4 | 使用 InnoDB、`utf8mb4`，資料時間以 UTC 保存 |
| 正式文件 | 獨立私有 S3 Bucket | 只保存正式 PO 與 DO PDF；資料庫保存物件位置及文件資訊 |
| AI | OpenAI API | LINE 訂單解析、營運摘要及營運助理；不部署本機模型 |
| LINE | LINE Messaging API | Webhook 進入相同 Spring Boot 應用程式 |
| 寄信 | Gmail SMTP | 寄送設定密碼、重設密碼與核准通知的 HTML 信件；帳號以環境變數、應用程式密碼以 Secrets Manager 提供 |
| 機密資訊 | AWS Secrets Manager | 保存資料庫帳密、JWT 簽章金鑰、OpenAI API Key、Gmail 應用程式密碼；Elastic Beanstalk 開機時注入環境變數（D-109） |
| 紀錄與監控 | Amazon CloudWatch | 收集應用程式 Log、部署狀態及環境健康資訊 |

本次架構不使用 ECS、EKS、Kafka、Redis、向量資料庫、Ollama 或微服務。未來若流量、團隊或獨立擴展需求出現，再依實際量測結果評估調整。

## 3. 系統元件總覽

```mermaid
flowchart LR
    USER[內部使用者<br/>瀏覽器]
    LINE_USER[具權限的業務<br/>LINE]

    CF[CloudFront<br/>前端 HTTPS]
    WEB[(私有 S3<br/>Vue 3 靜態檔案)]
    ALB[Application Load Balancer<br/>API HTTPS＋ACM]
    APP[Elastic Beanstalk<br/>Spring Boot 模組化單體]

    DB[(RDS MySQL 8.4<br/>交易與分析資料)]
    DOC[(私有 S3<br/>PO／DO PDF)]
    OPENAI[OpenAI API]
    LINE_API[LINE Messaging API]
    SECRET[Secrets Manager]
    LOG[CloudWatch]

    USER -->|HTTPS| CF
    CF -->|前端靜態資源| WEB
    USER -->|HTTPS API＋JWT| ALB
    ALB -->|VPC 內 HTTP| APP

    LINE_USER --> LINE_API
    LINE_API -->|HTTPS Webhook| ALB

    APP -->|JDBC / TLS| DB
    APP -->|AWS SDK| DOC
    APP -->|限定 DTO / HTTPS| OPENAI
    APP -->|回覆訊息 / HTTPS| LINE_API
    APP -->|讀取機密| SECRET
    APP -->|應用程式紀錄| LOG
```

> 圖中的 LINE 本次不交付（D-106）。

### 3.1 元件責任

| 元件 | 主要責任 | 不負責的事項 |
| --- | --- | --- |
| Vue 3 | 畫面呈現、輸入驗證、權限提示及呼叫 API | 不自行判定最終權限、狀態或交易結果 |
| CloudFront | 前端 HTTPS 入口與靜態內容快取 | 不代理 API，不執行業務規則 |
| Application Load Balancer | API 的 HTTPS 入口、ACM 憑證、健康檢查與轉送 | 不執行 JWT 授權或業務規則 |
| Spring Boot | 身分驗證、授權、交易規則、跨模組協調、PDF、分析及 AI 整合 | 不將業務決策交給前端或 AI |
| RDS MySQL | 保存主檔、交易、狀態、稽核及 AI 摘要來源資料 | 不保存 PDF 本體或 API 金鑰 |
| 文件 S3 | 保存正式 PO／DO PDF | 不保存可任意公開存取的文件 |
| OpenAI API | 將限定輸入轉為結構化解析結果或文字摘要 | 不直接讀取資料庫，不直接建立或核准交易 |
| LINE Messaging API | 接收業務輸入並傳遞系統回覆 | 不作為使用者授權依據 |

## 4. AWS 部署架構

```mermaid
flowchart TB
    INTERNET[Internet]

    subgraph AWS[AWS Account]
        CF[CloudFront Distribution<br/>前端]

        subgraph STORAGE[Storage]
            WEB[(S3 Web Bucket<br/>Private)]
            DOC[(S3 Document Bucket<br/>Private)]
        end

        subgraph VPC[VPC]
            subgraph PUBLIC[Public Application Network]
                ALB[Application Load Balancer<br/>HTTPS Listener＋ACM]
                EB[Elastic Beanstalk<br/>1 EC2 Application Instance<br/>Spring Boot JAR]
            end

            subgraph PRIVATE[Private Database Network]
                RDS[(RDS MySQL 8.4<br/>Public Access Disabled)]
            end
        end

        SM[Secrets Manager]
        CW[CloudWatch]
    end

    OPENAI[OpenAI API]
    LINE[LINE Messaging API]

    INTERNET -->|HTTPS| CF
    CF -->|前端靜態資源| WEB
    INTERNET -->|HTTPS API| ALB
    ALB -->|HTTP＋Security Group 限制| EB
    EB --> RDS
    EB --> DOC
    EB --> SM
    EB --> CW
    EB -->|Outbound HTTPS| OPENAI
    LINE -->|HTTPS Webhook| ALB
    EB -->|HTTPS Reply| LINE
```

> 圖中的 LINE 本次不交付（D-106）。

### 4.1 公開入口與網域

| 入口 | 目標 | 原則 |
| --- | --- | --- |
| `https://app.<domain>` 或 CloudFront 網域 | Vue Web S3 | 主要提供 `GET / HEAD`；含雜湊檔名的靜態資源可長時間快取 |
| `https://api.<domain>/api/v1` | ALB → Elastic Beanstalk | 允許 REST API 所需方法；ALB 使用 ACM 憑證；JWT 由 Spring Security 驗證 |

- Vue Router 使用 History Mode 時，CloudFront 只對前端路徑進行 `index.html` fallback。
- 前端建置時使用環境變數設定 `VITE_API_BASE_URL=https://api.<domain>/api/v1`，不將實際網域寫死在原始碼。
- 後端 CORS 只允許指定的正式前端來源與本機開發來源，不使用萬用字元。
- LINE webhook 使用 `https://api.<domain>/api/integrations/line/webhook`，不經過 CloudFront。

### 4.2 Elastic Beanstalk

- 使用 Java SE Platform 部署單一 Spring Boot executable JAR，不要求 Docker。
- 採 Load-balanced Environment，ALB 建立 HTTPS Listener 並使用 ACM 憑證。
- 展示環境的 Auto Scaling 最小與最大執行個體數均設為 1，不代表需要同時運行多台應用主機。
- 健康檢查打 `/actuator/health/liveness`：只看應用程式本身，Gmail 或資料庫短暫異常時不會被判定為不健康；actuator 只開放 health，不顯示細節。
- ALB 閒置逾時從預設 60 秒調為 120 秒（`aws:elbv2:loadbalancer` 的 `IdleTimeout`）：營運助理同步回答，一輪一般 5～15 秒（D-096）。執行個體上 nginx 的 `proxy_read_timeout` 也調為 130 秒，否則 nginx 會在 60 秒先回 504。
- 這些設定與 `Procfile`（JVM 記憶體上限 70%、時區台北）放在 `backend/deploy/eb/`，由 `backend/scripts/eb-bundle.sh` 和 JAR 壓成部署包；實際建置步驟見 [16-deployment-runbook.md](16-deployment-runbook.md)。
- ALB 到 EC2 先採 VPC 內 HTTP；EC2 的入站規則只允許 ALB Security Group 存取應用連接埠。
- 單一執行個體仍可能在部署、重啟或主機異常期間暫時無法服務；未來可將最小與最大數量提高以增加可用性。
- RDS 必須獨立建立，不與 Beanstalk 環境生命週期綁定。

### 4.3 S3 儲存責任

使用兩個不同 Bucket：

```text
smart-distribution-web
└── Vue 3 dist 靜態檔案

smart-distribution-documents
├── purchase-orders/{year}/{po-number}.pdf
└── delivery-orders/{year}/{do-number}.pdf
```

- Web Bucket 由 CloudFront OAC 唯讀存取，不開放直接公開讀取。
- Document Bucket 只允許後端 IAM Instance Profile 存取。
- MySQL 的 `document_file` 只保存文件類型、來源單據 ID、object key、檔案大小、SHA-256、建立時間及作廢資訊；每次下載都重算雜湊比對（D-061、D-065）。
- PDF 下載須先通過後端權限檢查，並在應用程式 log 記錄下載（D-067），再由後端從 S3 讀檔、比對雜湊後回傳；不導向 Presigned URL，前端不直接連 S3（D-105）。
- 作廢的 PDF 仍可下載，原始檔不變，下載檔名加上 `-voided`（D-061）。

**開發環境與部署環境**：文件透過 `DocumentStorage` 介面保存，由設定 `app.document.storage` 選擇實作。開發與測試用 `local`，存在本機目錄（設定 `app.document.local-dir`，預設為後端目錄下的 `storage/documents`，不提交版本控制）；部署環境用 `s3`，bucket 與 region 由環境變數 `APP_DOCUMENT_S3_BUCKET`、`APP_DOCUMENT_S3_REGION` 提供。兩者的 object key 相同，下載 API 的行為也相同（D-105）。

## 5. 後端模組化單體

### 5.1 模組邊界

| 模組 | 主要責任 |
| --- | --- |
| `identity` | 登入、使用者、角色、權限、JWT、密碼設定連結與寄信、閒置帳號停用排程 |
| `masterdata` | 客戶、供應商、公司料號、客戶料號、價格、單位與付款條件 |
| `approval` | 共用送審、核准與退回紀錄；各目標模組實作核准處理器，自行執行核准或退回後的效果 |
| `sales` | SO、價格快照、核准後供應狀態及餘量取消；採購數量透過 `PurchaseSupplyProvider`、出貨數量透過 `ShipmentQuantityProvider` 取得，不依賴 `purchasing`、`fulfillment`（D-066、D-075）；以 `SalesOrderSupplyService` 提供已核准 SO 明細的供應狀態給儀表板（D-082） |
| `purchasing` | PO、關聯 SO 需求、採購在途、驗收入庫、取消與短收結案 |
| `inventory` | 庫存餘額、異動、預留、調整及一致性檢查；收貨入庫與補足預留由 `purchasing` 呼叫庫存服務完成 |
| `fulfillment` | DO 通知、揀貨、三聯出貨單及出貨過帳；透過 `SalesOrderDeliveryService` 讀 SO，過帳時呼叫庫存服務扣庫存與使用預留，並呼叫應收服務建立應收草稿（D-077） |
| `receivable` | 客戶應收、外部發票資料、收款及核銷；不含供應商應付與付款。透過 `SalesOrderBillingService` 取得 SO 的付款條件與單價快照；過帳時需要的 DO 資料由 `fulfillment` 傳入並存成快照，不讀出貨模組（D-076、D-077） |
| `analytics` | 儀表板指標、風險規則、趨勢及來源下鑽；沒有自己的資料表，以唯讀 SQL 讀其他模組的表，尚待規劃與供應狀態透過 `SalesOrderSupplyService` 取得（D-082） |
| `ai` | AI 營運摘要：依權限決定區塊、把分析結果整理成 AI 輸入、在背景呼叫 OpenAI、檢查來源並保存紀錄（D-090～D-093）。AI 營運助理：以唯讀工具呼叫分析、客戶、料號與 SO 的查詢服務，同步回答並保存每一輪（D-095～D-098）。只呼叫其他模組的 service，不讀其他模組的表。`ai/common` 放 AI 功能共用的來源檢查、分析輸入格式、輸出格式與呼叫結果。LINE 解析尚未實作 |
| `integration.line` | LINE 綁定碼、帳號綁定、Webhook、簽章、event ID 防重與確認流程（本次不交付，D-106） |
| `document` | PO／DO PDF 產生、檔案儲存（開發環境為本機，部署為 S3）及文件狀態；以文件類型加來源 ID 對應單據，不認得各種單據 |
| `audit` | 重要操作、授權異動及資料前後值紀錄 |

模組名稱對應 [03-functional-modules.md](03-functional-modules.md) 的產品模組，但程式模組可以依共同交易責任適度合併；不要求每個產品模組都成為獨立部署服務。

### 5.2 Package 結構

採用「領域優先、領域內分層」：

```text
com.smartdistribution
├── identity
├── masterdata
├── approval
├── sales
│   ├── controller
│   ├── dto（request、response）
│   ├── entity
│   ├── repository
│   ├── service（介面、輔助類別、模組之間傳遞的 record）
│   │   └── impl
│   ├── mapper
│   └── handler（核准處理器）
├── purchasing          （同 sales 的分層）
├── inventory
├── document
├── audit
├── fulfillment         （同 sales 的分層，沒有 handler）
├── receivable          （同 sales 的分層，沒有 handler；應收與收款在同一個模組）
├── analytics           （依分析分子套件，見下方說明）
├── ai                  （依功能分子套件，見下方說明）
├── integration
│   └── line            （尚未實作）
└── shared
    ├── config
    ├── security
    ├── exception
    ├── persistence
    └── web（request：共用的 VersionRequest、ReasonRequest；response：PageResponse）
```

`analytics` 和 `masterdata` 一樣，由幾個彼此獨立的子功能組成，所以先依分析分成子套件，每個子套件內再依 controller、dto、mapper、repository、service 分層：

```text
analytics
├── common       各分析共用：期間、分析範圍、比較值、供應狀態、銷售明細的 SQL 片段
├── sales        接單與營收、來源明細
├── shortage     缺貨與採購、供應商表現
├── cooling      客戶交易降溫
├── receivable   應收與逾期
└── overview     營運總覽（只組合前四個分析的服務，沒有 repository）
```

`analytics` 的 repository 是 `@Repository` 類別，以 `NamedParameterJdbcTemplate` 寫唯讀 SQL；查詢結果是 `repository/projection` 裡的 record。類別名稱帶分析名稱的前綴（例如 `SalesAnalyticsRepository`），避免和 `sales` 模組的類別混淆。

`ai` 先分成三個 AI 功能共用的 `common` 與各功能的子套件，功能內再依 controller、dto、entity、repository、service 分層：

```text
ai
├── common     共用：config（ChatClient 共用設定）、source（來源集合與驗證）、output（結論、建議行動等輸出零件）、call（呼叫結果與失敗原因）
└── summary    營運摘要
    ├── input、output   後端和 AI 之間的格式；output 同時是 JSON Schema 的來源
    ├── mapper          分析結果 → AI 輸入；摘要紀錄 → API 回應
    └── worker          背景產生；Generator 是唯一直接呼叫 ChatClient 的類別
```

`input`、`output` 是後端和 AI 之間的格式，跟著提示詞調整；`dto` 是和前端之間的格式，改了要通知前端，所以兩者分開。

共用規則：

- Controller 只處理 HTTP 契約、基本格式驗證及呼叫 Service。
- Service 負責交易邊界、權限後的業務操作及跨模組協調。
- Repository 只由所屬模組的 Service 使用；其他模組不得直接修改其資料。唯一的例外是 `analytics`：它只讀不寫，以唯讀 SQL 讀其他模組的表做跨表加總，不 import 其他模組的 entity 或 repository（D-082）。
- Entity 保存狀態及必要一致性行為，但不直接呼叫外部 API。
- DTO 不直接作為 JPA Entity，也不將 Entity 原樣回傳前端。
- `shared` 只放真正跨模組的技術能力，不作為無法分類程式碼的集中區。

### 5.3 Service 套件的命名慣例

`service` 套件除了 Service 介面與實作，還有協助 Service 的輔助類別。輔助類別的後綴表示它的角色，看名字就知道用途：

| 後綴 | 意思 | 查資料庫 | 例子 |
| --- | --- | --- | --- |
| `Service` | 對外的業務操作入口；實作放在 `impl`，類別名稱加 `Impl` | 會 | `SalesOrderService`、`PurchaseOrderServiceImpl` |
| `Amounts` | 金額與數量的計算規則；只有 static 方法與常數，不是 Spring bean | 不會 | `SalesOrderAmounts`、`PurchaseOrderAmounts` |
| `Quantities` | 查詢並算出數量，例如已取消量、已規劃未下單、採購在途 | 會 | `SalesOrderQuantities`、`PurchaseOrderQuantities` |
| `MasterData` | 唯讀取用其他模組的主檔，不修改 | 會 | `SalesOrderMasterData`、`PurchaseOrderMasterData` |
| `Validator` | 檢查規則，不通過時丟出業務例外 | 會 | `PurchaseOrderLineValidator` |
| `Locks` | 依固定順序鎖定資料列，避免死結 | 會 | `InventoryBalanceLocks` |
| `Resolver` | 從多個來源算出一個結果 | 會 | `EffectivePermissionResolver` |
| `Issuer` | 產生並發出某個東西 | 會 | `PasswordTokenIssuer` |
| `Provider` | 由別的模組實作的介面，用來讓模組依賴只有一個方向 | 由實作決定 | `PurchaseSupplyProvider`（sales 定義、purchasing 實作） |
| `Rules` | 判斷規則與計算公式，例如可支撐天數、再訂購點、交易週期；只有 static 方法與常數，不是 Spring bean | 不會 | `ShortageRules`、`CoolingRules` |
| `PdfLayout` | 某種單據的 PDF 版面，呼叫 `document` 模組的 `PdfRenderer` 產生 | 會（查料號名稱） | `PurchaseOrderPdfLayout` |
| 沒有後綴的 record | 模組之間傳遞的資料，不是 API 的 DTO；只服務一個介面時寫成該介面的巢狀 record | 不會 | `InventoryService.ReservationLine`、`SalesOrderDemandService.SalesOrderLineDemand`、`ShipmentQuantityProvider.ShipmentQuantity` |

其他套件沿用 Spring 慣例：`Controller`、`Repository`、`Assembler`（需要查詢其他資料才能組出的回應）、`Mapper`（單純的欄位轉換；`analytics` 的 mapper 也負責把查詢結果組成分析回應）、`ApprovalHandler`（核准處理器）、`Projection`（查詢結果）、`Sql`（多個 repository 共用的唯讀 SQL 片段，例如 `SalesLineSql`）。新增輔助類別時，先從上表挑一個符合的後綴；都不符合時，再新增後綴並補進本表。

只帶版本號、或只帶「原因＋版本號」的 request，不再各模組各寫一份，統一使用 `shared/web/request` 的 `VersionRequest`、`ReasonRequest`。request 還有其他欄位時，才在模組的 `dto/request` 另建。

### 5.4 跨模組交易

以下流程必須由應用服務在單一 MySQL 交易中完成，任一步驟失敗時全部回復：

- SO 核准、庫存預留與供應狀態更新。
- PO 合格收貨、庫存增加、PO 進度更新與來源 SO 預留補足。
- DO 過帳、庫存扣減、預留使用、SO 履約更新與應收草稿建立。
- 收款確認、核銷明細建立與應收狀態更新。

核心模組之間以公開的同步 Service 方法協作，不導入應用事件、Kafka、Outbox 或分散式交易。會影響核心一致性的流程由外層應用 Service 控制同一個 MySQL 交易；非關鍵通知若未來出現明確需求，再另行評估事件機制。

## 6. 主要資料流

### 6.1 Web API

```mermaid
sequenceDiagram
    actor User as 使用者
    participant Vue as Vue 3
    participant ALB as Application Load Balancer
    participant API as Spring Boot
    participant DB as RDS MySQL

    User->>Vue: 操作畫面
    Vue->>ALB: HTTPS /api/v1/*＋JWT
    ALB->>API: VPC 內轉送 API 請求
    API->>API: 驗證 JWT、權限、狀態與輸入
    API->>DB: 執行交易或查詢
    DB-->>API: 結果
    API-->>Vue: DTO／最新狀態／版本
    Vue-->>User: 更新畫面
```

### 6.2 LINE AI 建立 SO 草稿

> 本次不交付，列為後續擴充（D-106）。

```mermaid
sequenceDiagram
    actor Sales as 業務
    participant LINE as LINE Platform
    participant API as Spring Boot
    participant AI as OpenAI API
    participant DB as RDS MySQL

    Sales->>LINE: 輸入一則完整需求
    LINE->>API: Webhook event
    API->>API: 驗證簽章、event ID、綁定與權限
    API->>AI: 限定提示與 Structured Output Schema
    AI-->>API: 結構化解析結果
    API->>DB: 比對客戶、料號、單位與價格
    API-->>LINE: 回傳解析預覽或缺漏提示
    Sales->>LINE: 確認建立
    LINE->>API: 一次性確認 token
    API->>DB: 呼叫與 Web 相同的 SO Service 建立草稿
    API-->>LINE: 回傳 SO 編號與結果
```

AI 只負責解析，不直接執行 SQL 或建立 SO。最終建立動作須由原發起者確認，並通過與 Web 相同的後端驗證與權限規則。

### 6.3 AI 營運摘要

```mermaid
sequenceDiagram
    participant FE as Vue
    participant API as Spring Boot
    participant AN as Analytics Service
    participant DB as RDS MySQL
    participant AI as OpenAI API

    FE->>API: POST /ai/operational-summaries
    API->>AN: 依產生者的權限呼叫各分析
    API->>DB: 存輸入快照，狀態 GENERATING
    API-->>FE: 202 Accepted
    API->>AI: 背景：系統提示詞＋輸入＋JSON Schema
    AI-->>API: Structured Output
    API->>DB: 檢查來源後存成 COMPLETED 或 FAILED
    loop 每 3 秒
        FE->>API: GET /ai/operational-summaries/{id}
    end
```

- 指標、金額、庫存、逾期與風險名單由後端規則計算；AI 的輸入來自和儀表板相同的分析服務，數字和畫面一致（D-092）。
- AI 不自行查詢資料庫，也不自行修改指標結果；摘要不使用 tool calling，營運助理見第 6.4 節。
- 傳送給 OpenAI 的內容採資料最小化，只包含完成摘要所需欄位。
- 呼叫 OpenAI 在背景執行，不佔用請求，也不開資料庫交易（D-090）。
- AI 輸出保留資料期間、產生時間、實際模型、提示詞版本、token 數及可回查的來源 ID；來源由後端驗證後組成（D-093）。

### 6.4 AI 營運助理

```mermaid
sequenceDiagram
    participant FE as Vue
    participant API as Spring Boot
    participant AI as OpenAI API
    participant SV as 分析與查詢 Service
    participant DB as RDS MySQL

    FE->>API: POST /ai/assistant/conversations/{id}/turns
    API->>DB: 讀前幾輪的問答與引用過的來源
    API->>AI: 系統提示詞＋前幾輪的問答＋問題＋工具說明
    loop 最多 5 次工具呼叫
        AI-->>API: 要呼叫某個工具
        API->>SV: 用提問者的權限查詢
        SV-->>API: 結果（沒有權限時回錯誤訊息給 AI）
        API->>AI: 工具結果
    end
    AI-->>API: Structured Output（回答、來源、建議追問）
    API->>DB: 檢查來源後存成 COMPLETED 或 FAILED
    API-->>FE: 201 這一輪
```

- 工具都是唯讀，呼叫既有的分析與查詢服務，權限由那些服務檢查；工具結果沿用摘要的中文格式（D-095）。
- 同步執行：工具在提問者的請求執行緒跑，不開資料庫交易；ALB 閒置逾時調為 120 秒（D-096）。
- 追問的前文直接從 `ai_assistant_turn` 組成：最近 10 輪成功的問題與回答，用 `ChatClient` 的 `messages()` 放在問題前面；不使用 Spring AI 的 ChatMemory，資料只有一份（D-102）。
- 來源只能是這一輪工具查到的，或前幾輪引用過的；不合法時整輪記為失敗，之後的前文不會放這一輪（D-098）。

## 7. 安全與權限架構

### 7.1 使用者與 API

- Web 使用 JWT Bearer Token；ALB 將 `Authorization` Header 轉送給 Spring Boot。
- Vue 的按鈕隱藏與停用只提供使用體驗，Spring Security 與業務 Service 仍須重新驗證權限。
- 正式與本機環境皆以 CORS 允許清單限制 Vue 來源。JWT 放在 Bearer Header，本次不以跨網域 Cookie 作為身分憑證。
- APP_ADMIN 不因管理帳號而取得交易、價格、成本或分析權限。
- 建立者與本輪送審者不得核准自己的資料，相關規則於後端及整合測試中強制執行。

### 7.2 AWS 資源

- RDS 關閉 Public Access，只允許 Beanstalk EC2 Security Group 連線 MySQL Port。
- ALB 對 Internet 只開放 HTTPS；Beanstalk EC2 應用連接埠只允許 ALB Security Group。
- Web S3 與 Document S3 均禁止公開存取。
- Beanstalk EC2 Instance Profile 只取得文件 bucket 的 `GetObject`、`PutObject`，`smartdist-ops/prod` 的 `GetSecretValue`，以及 EB 基本權限與 Session Manager；不開 SSH，也不能刪除文件。
- OpenAI、LINE、資料庫與 AWS 金鑰不得出現在原始碼、前端 Bundle、Git 或一般 Log。
- 正式 PDF 的下載必須先驗證系統使用者及文件查看權限。

### 7.3 AI 資料保護

- 不把整個資料庫、資料表 Schema 或任意 SQL 能力提供給 AI。
- LINE 解析只提供使用者輸入與必要比對結果；建立交易仍由後端控制。
- 營運摘要只提供已計算的限定輸入，不含員工姓名、聯絡資料與單價；包含的區塊依產生者的分析權限決定。
- 營運助理的 Tool Calling 只註冊 11 個唯讀工具：四個分析、四種來源明細、依名稱找客戶、依名稱找料號、SO 詳情；參數只有日期、客戶代碼、料號代碼、單號、關鍵字與是否只看逾期，由既有服務再次檢查權限（D-095、D-104）。
- 工具結果和摘要的輸入一樣不含員工姓名、聯絡資料與單價；明細只取前幾筆。工具出錯時，未預期的錯誤只給 AI 固定訊息，不交出內部訊息。

## 8. 建置與部署流程

### 8.1 先完成手動部署

先完成可重複的手動部署：前端建置後上傳 S3，後端測試與打包後上傳 Elastic Beanstalk，步驟見 [16-deployment-runbook.md](16-deployment-runbook.md)。

GitHub Actions（`.github/workflows/ci.yml`）已在 PR 與推送到 develop、main 時執行後端 `mvn verify`（Testcontainers MySQL、JaCoCo 門檻）與前端 lint、建置；部署仍是手動。之後要自動部署時，依下圖擴充。

### 8.2 後續部署自動化

```mermaid
flowchart LR
    REPO[GitHub Repository]

    subgraph FRONTEND[Frontend Pipeline]
        FNPM[npm ci / test / build]
        FS3[上傳 dist 至 Web S3]
        FCF[CloudFront Invalidation]
    end

    subgraph BACKEND[Backend Pipeline]
        BMVN[Maven test / package]
        BJAR[Spring Boot JAR]
        BEB[部署 Elastic Beanstalk]
    end

    REPO --> FNPM --> FS3 --> FCF
    REPO --> BMVN --> BJAR --> BEB
```

- Pull Request 先執行前後端測試與建置，不在未通過測試時部署。
- 前端發佈後只清除必要 CloudFront 路徑；含內容雜湊的資源可使用長快取。
- 後端部署包只包含執行所需 JAR 與 Beanstalk 設定，不包含任何實際密碼。
- GitHub Actions 屬部署自動化擴充；實作時須使用短期 AWS 憑證，並在啟用自動部署前確認環境與回復策略。

## 9. 架構限制與未來擴充

| 現況 | 限制 | 未來擴充方向 |
| --- | --- | --- |
| Beanstalk 單一應用執行個體 | 部署或主機異常時可能短暫中斷 | 調高 Auto Scaling 最小與最大數量，由既有 ALB 分流 |
| ALB 到 EC2 採 VPC 內 HTTP | 不是端到端 TLS | 若未來出現合規要求，在執行個體配置 HTTPS 並將 Target Group 改為 HTTPS |
| 單一 MySQL | 所有模組共享同一資料庫 | 先以模組邊界與權限隔離；有實際瓶頸後再評估拆分 |
| 所有「現在」都由注入的台北時區 `Clock` 取得（`shared/config/ClockConfig`）：業務日期、時間戳記、JWT 與 JPA Auditing；demo 建資料程式除外 | 測試以固定起點的時鐘執行（台北 2026-11-18 10:00，可用 `-Dtest.clock.start` 改），結果不受執行日影響；新程式直接呼叫 `Instant.now()` 時測試抓不到 | 用 PMD 或 ArchUnit 規則禁止直接呼叫無參數的 `now()` |
| `Instant` 欄位由 Hibernate 以 UTC 存進 `datetime` | SQL 直接用 `DATE()` 取日期會差 8 小時 | 分析的 SQL 取日期前一律先 `CONVERT_TZ(欄位, '+00:00', '+08:00')`（D-101） |
| 即時計算儀表板，不加快取（D-082） | 資料量大時查詢成本可能上升 | 依量測結果先增加索引，再考慮 View、排程彙總或快照 |
| OpenAI 外部 API | 受網路、供應商限流與費用影響；已設定單次 120 秒逾時、重試 1 次與輸出上限，每筆保存 token 數 | 依保存的 token 數做使用量監控；需要時接 Spring AI 的 Observability |
| AI 摘要的背景工作只在記憶體（`@Async`，D-090） | 重啟時產生中的摘要記為 `INTERRUPTED`；多台時，啟動收尾會誤判另一台正在產生的摘要 | 擴充成多台前，改成「超過一段時間仍在產生中才算中斷」，或改用工作佇列 |
| 營運助理同步回答，ALB 閒置逾時 120 秒（D-096） | OpenAI 單次 120 秒逾時再加重試，最壞情況前端會看到 504；那一輪仍會存檔 | 實際使用量變大或回答變慢時，改成背景產生加輪詢，比照摘要 |
| 不使用向量資料庫 | 不提供文件語意搜尋或 RAG | 只有出現明確知識檢索需求時才評估向量儲存 |

## 10. 部署定案

原待確認事項已於 2026-12-19 部署時定案：

1. **Region 與網域**：東京 `ap-northeast-1`；網域 `smartdist-ops.com` 在 Route 53 註冊，前端 `app.smartdist-ops.com`、API `api.smartdist-ops.com`。ACM 憑證兩張：CloudFront 用的建在 `us-east-1`，ALB 用的建在東京。
2. **規格與啟停**：EC2 `t3.small` 一台；RDS `db.t4g.micro`、gp3 20 GiB、Single-AZ、備份 1 天。1/4 展示結束後刪除環境（16 號文件第 14 節）。
3. **網路**：預設 VPC 的公有子網，以 Security Group 限制，不使用 NAT：RDS 只接受後端執行個體的安全群組，執行個體只接受 ALB。
4. **版本**：Java 21（EB 為 Corretto 21、CI 為 Temurin 21）、Spring Boot 4.1.1、Spring AI 2.0.x（D-094）、Node.js 22（`engines` 要求 20 以上）。

部署設定都以環境變數提供，不在程式碼中以硬編碼繞過環境差異。
